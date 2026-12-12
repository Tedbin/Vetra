package dev.tedbin.vetra.feature.passkey

import dev.tedbin.vetra.core.dalverifier.DalVerificationResult
import dev.tedbin.vetra.core.dalverifier.DalVerifier
import dev.tedbin.vetra.core.dalverifier.PublicSuffixGuard
import dev.tedbin.vetra.core.dalverifier.TrustedBrowserRegistry as SharedTrustedBrowserRegistry
import java.net.URI
import java.util.Base64

data class TrustedBrowserEntry(
    val packageName: String,
    val sha256CertFingerprints: Set<String>,
)

/**
 * Delegates to the shared SHA-256-pinned [SharedTrustedBrowserRegistry] in `:core:dal-verifier`.
 */
object TrustedBrowserRegistry {
    fun isTrustedBrowser(
        packageName: String,
        signingCertSha256: String,
        extraAllowlist: Map<String, Set<String>> = emptyMap(),
    ): Boolean = SharedTrustedBrowserRegistry.isTrustedBrowser(
        packageName = packageName,
        signingCertSha256 = signingCertSha256,
        extraAllowlist = extraAllowlist,
    )

    fun buildPrivilegedBrowserAllowlistJson(
        extraAllowlist: Map<String, Set<String>> = emptyMap(),
    ): String = SharedTrustedBrowserRegistry.buildPrivilegedBrowserAllowlistJson(extraAllowlist)
}

object PasskeyRpIdNormalizer {
    fun normalizeRpId(rawRpId: String): String? {
        val host = rawRpId.trim().lowercase().trimEnd('.')
        if (host.isEmpty() || host.length > 253) return null
        if (!host.contains('.')) return null
        // Reject IPv4 literals
        if (host.all { it.isDigit() || it == '.' }) return null
        val labels = host.split('.')
        if (labels.any { label ->
                label.isEmpty() ||
                    label.length > 63 ||
                    label.startsWith('-') ||
                    label.endsWith('-') ||
                    !label.all { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '-' }
            }
        ) {
            return null
        }
        if (PublicSuffixGuard.isPublicSuffix(host)) return null
        return host
    }

    fun canonicalizeOriginForRpId(origin: String, rpId: String): String? {
        val normalizedRpId = normalizeRpId(rpId) ?: return null
        val uri = runCatching { URI(origin.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.rawUserInfo != null) return null
        if (!uri.rawPath.isNullOrEmpty() || uri.rawQuery != null || uri.rawFragment != null) return null
        val originHost = uri.host?.lowercase()?.trimEnd('.') ?: return null
        if (PublicSuffixGuard.isPublicSuffix(originHost)) return null
        val hostAllowed = originHost == normalizedRpId || originHost.endsWith(".$normalizedRpId")
        if (!hostAllowed) return null
        return if (uri.port != -1 && uri.port != 443) {
            "https://$originHost:${uri.port}"
        } else {
            "https://$originHost"
        }
    }

    fun isOriginAllowedForRpId(origin: String, rpId: String): Boolean =
        canonicalizeOriginForRpId(origin, rpId) != null
}

sealed interface ResolvedPasskeyOrigin {
    data class Valid(val origin: String, val normalizedRpId: String) : ResolvedPasskeyOrigin
    data class Rejected(val reason: String) : ResolvedPasskeyOrigin
}

/**
 * Resolves and verifies WebAuthn origin & RP ID for Android Credential Provider requests:
 * - Trusted browsers: validates privileged HTTPS `callingOrigin` against `rpId` and canonicalizes it.
 * - Native Android apps: verifies `/.well-known/assetlinks.json` via [DalVerifier] and produces
 *   `android:apk-key-hash:<base64url(sha256)>`.
 */
class PasskeyOriginResolver(
    private val dalVerifier: DalVerifier,
    private val extraBrowserAllowlist: Map<String, Set<String>> = emptyMap(),
) {
    suspend fun resolve(
        rpId: String,
        callingPackageName: String,
        signingCertSha256Bytes: ByteArray,
        privilegedOrigin: String?,
    ): ResolvedPasskeyOrigin {
        val normalizedRpId = PasskeyRpIdNormalizer.normalizeRpId(rpId)
            ?: return ResolvedPasskeyOrigin.Rejected("Invalid or public-suffix RP ID")
        if (signingCertSha256Bytes.size != 32) {
            return ResolvedPasskeyOrigin.Rejected("Invalid signing certificate SHA-256 digest")
        }
        val certHex = signingCertSha256Bytes.joinToString("") { "%02X".format(it) }

        if (!privilegedOrigin.isNullOrBlank()) {
            if (!TrustedBrowserRegistry.isTrustedBrowser(callingPackageName, certHex, extraBrowserAllowlist)) {
                return ResolvedPasskeyOrigin.Rejected("Untrusted browser cannot supply privileged origin")
            }
            val canonicalOrigin = PasskeyRpIdNormalizer.canonicalizeOriginForRpId(privilegedOrigin, normalizedRpId)
                ?: return ResolvedPasskeyOrigin.Rejected("Origin does not match RP ID $normalizedRpId")
            return ResolvedPasskeyOrigin.Valid(
                origin = canonicalOrigin,
                normalizedRpId = normalizedRpId,
            )
        }

        return when (val dal = dalVerifier.verifyAndroidApp(normalizedRpId, callingPackageName, certHex)) {
            DalVerificationResult.Verified -> {
                val b64Hash = Base64.getUrlEncoder().withoutPadding().encodeToString(signingCertSha256Bytes)
                ResolvedPasskeyOrigin.Valid(
                    origin = "android:apk-key-hash:$b64Hash",
                    normalizedRpId = normalizedRpId,
                )
            }
            is DalVerificationResult.Rejected -> ResolvedPasskeyOrigin.Rejected(dal.reason)
            is DalVerificationResult.NetworkError -> ResolvedPasskeyOrigin.Rejected("DAL verification failed: ${dal.reason}")
        }
    }
}
