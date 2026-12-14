package dev.tedbin.vetra.core.dalverifier

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest
import java.util.Base64

sealed interface ParsedAndroidFacetUri {
    val rawUri: String
    val packageName: String

    data class SignedFacet(
        override val rawUri: String,
        override val packageName: String,
        val expectedSha512Hex: String,
    ) : ParsedAndroidFacetUri

    data class PackageOnly(
        override val rawUri: String,
        override val packageName: String,
    ) : ParsedAndroidFacetUri
}

enum class AndroidFacetVerificationStatus {
    VERIFIED,
    SIGNATURE_MISMATCH,
    NOT_INSTALLED,
    UNSIGNED_PACKAGE_ONLY,
    INVALID_URI,
}

data class AndroidFacetVerificationResult(
    val rawUri: String,
    val packageName: String?,
    val expectedSha512Hex: String?,
    val actualSha512Hex: String?,
    val status: AndroidFacetVerificationStatus,
)

/**
 * Anti-phishing verifier for Android app facet URIs stored in KDBX entries:
 * - `android://<sha512>@<packageName>/` (KeePassDX / PasswdSafe / Monica signed facet)
 * - `androidapp://<packageName>` (Bitwarden / KeePassXC unsigned package reference)
 */
object AndroidFacetVerifier {
    private val packageNameRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun isAndroidFacetUri(rawUri: String): Boolean {
        val trimmed = rawUri.trim()
        return trimmed.startsWith("android://", ignoreCase = true) ||
            trimmed.startsWith("androidapp://", ignoreCase = true)
    }

    fun parseFacetUri(rawUri: String): ParsedAndroidFacetUri? {
        val trimmed = rawUri.trim()
        if (trimmed.startsWith("androidapp://", ignoreCase = true)) {
            val pkg = trimmed.substring("androidapp://".length).substringBefore('/').trim()
            if (!packageNameRegex.matches(pkg)) return null
            return ParsedAndroidFacetUri.PackageOnly(rawUri = trimmed, packageName = pkg)
        }
        if (trimmed.startsWith("android://", ignoreCase = true)) {
            val body = trimmed.substring("android://".length).trimEnd('/')
            val atIndex = body.lastIndexOf('@')
            if (atIndex <= 0 || atIndex >= body.lastIndex) return null
            val rawDigest = body.substring(0, atIndex)
            val pkg = body.substring(atIndex + 1).substringBefore('/').trim()
            if (!packageNameRegex.matches(pkg)) return null
            val normalizedSha512 = normalizeSha512(rawDigest) ?: return null
            return ParsedAndroidFacetUri.SignedFacet(
                rawUri = trimmed,
                packageName = pkg,
                expectedSha512Hex = normalizedSha512,
            )
        }
        return null
    }

    /**
     * Normalizes a SHA-512 certificate digest from either 128-char hex (with optional colons/spaces)
     * or Base64 / Base64URL encoding of 64 digest bytes into uppercase 128-hex.
     */
    fun normalizeSha512(raw: String): String? {
        val stripped = raw.trim()
        if (stripped.isEmpty()) return null
        val hexCandidate = stripped.replace(":", "").replace(" ", "").uppercase()
        if (hexCandidate.length == 128 && hexCandidate.all { it in '0'..'9' || it in 'A'..'F' }) {
            return hexCandidate
        }
        val b64Normalized = stripped.replace('+', '-').replace('/', '_').trimEnd('=')
        val decoded = runCatching { Base64.getUrlDecoder().decode(b64Normalized) }.getOrNull() ?: return null
        if (decoded.size != 64) return null
        return decoded.joinToString("") { "%02X".format(it) }
    }

    fun sha512Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-512").digest(bytes).joinToString("") { "%02X".format(it) }

    /**
     * Pure JVM verification entry point comparing a parsed facet URI against actual
     * signing certificate SHA-512 hex digests (`null` means package is not installed).
     */
    fun verifyAgainstActualDigests(
        rawUri: String,
        actualSha512HexDigests: Collection<String>?,
    ): AndroidFacetVerificationResult {
        val parsed = parseFacetUri(rawUri)
            ?: return AndroidFacetVerificationResult(
                rawUri = rawUri,
                packageName = null,
                expectedSha512Hex = null,
                actualSha512Hex = null,
                status = AndroidFacetVerificationStatus.INVALID_URI,
            )
        if (actualSha512HexDigests == null) {
            return AndroidFacetVerificationResult(
                rawUri = parsed.rawUri,
                packageName = parsed.packageName,
                expectedSha512Hex = (parsed as? ParsedAndroidFacetUri.SignedFacet)?.expectedSha512Hex,
                actualSha512Hex = null,
                status = AndroidFacetVerificationStatus.NOT_INSTALLED,
            )
        }
        val normalizedActual = actualSha512HexDigests.mapNotNull(::normalizeSha512)
        return when (parsed) {
            is ParsedAndroidFacetUri.PackageOnly -> AndroidFacetVerificationResult(
                rawUri = parsed.rawUri,
                packageName = parsed.packageName,
                expectedSha512Hex = null,
                actualSha512Hex = normalizedActual.firstOrNull(),
                status = AndroidFacetVerificationStatus.UNSIGNED_PACKAGE_ONLY,
            )
            is ParsedAndroidFacetUri.SignedFacet -> {
                val matched = normalizedActual.any { it == parsed.expectedSha512Hex }
                AndroidFacetVerificationResult(
                    rawUri = parsed.rawUri,
                    packageName = parsed.packageName,
                    expectedSha512Hex = parsed.expectedSha512Hex,
                    actualSha512Hex = normalizedActual.firstOrNull(),
                    status = if (matched) {
                        AndroidFacetVerificationStatus.VERIFIED
                    } else {
                        AndroidFacetVerificationStatus.SIGNATURE_MISMATCH
                    },
                )
            }
        }
    }

    /**
     * Verifies an `android://` or `androidapp://` URI against the installed package's
     * real signing certificate SHA-512 digests via [PackageManager].
     */
    fun verifyInstalledPackage(
        context: Context,
        rawUri: String,
    ): AndroidFacetVerificationResult {
        val parsed = parseFacetUri(rawUri)
            ?: return verifyAgainstActualDigests(rawUri, null)
        val actualDigests = runCatching {
            val pkgInfo = context.packageManager.getPackageInfo(
                parsed.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
            val signingInfo = pkgInfo.signingInfo ?: return@runCatching emptyList<String>()
            val signers = signingInfo.apkContentsSigners?.toList().orEmpty() +
                signingInfo.signingCertificateHistory?.toList().orEmpty()
            signers.map { sha512Hex(it.toByteArray()) }.distinct()
        }.getOrNull()
        return verifyAgainstActualDigests(rawUri, actualDigests)
    }
}
