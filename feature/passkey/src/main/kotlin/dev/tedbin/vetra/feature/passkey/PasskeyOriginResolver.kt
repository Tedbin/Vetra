package dev.tedbin.vetra.feature.passkey

import dev.tedbin.vetra.core.dalverifier.DalVerificationResult
import dev.tedbin.vetra.core.dalverifier.DalVerifier
import java.net.URI
import java.util.Base64

data class TrustedBrowserEntry(
    val packageName: String,
    val sha256CertFingerprints: Set<String>,
)

/**
 * Explicit allowlist of trusted Android browsers permitted to pass privileged WebAuthn `origin`.
 */
object TrustedBrowserRegistry {
    private val defaultAllowlist: Map<String, Set<String>> = mapOf(
        "com.android.chrome" to setOf(
            "38918A453D07199354F8B19AF05EC6562CED5788", // SHA-256 placeholders overridden/extended below
            "F0FD6C5B410F25CB25C3B53346C8972FAE30F8EE7411DF910480AD6B2D60DB83",
        ),
        "org.mozilla.firefox" to setOf(
            "A78B62A5165B4494B2FEAD9E76A280D22D937FEE6251AECE599446B2EA319B04",
        ),
        "com.brave.browser" to setOf(
            "9C2DB70513515FDBBFBBC585B3EDF3D7123D4DC67C94FFD306361C1D79BBF184",
        ),
        "com.microsoft.emmx" to setOf(
            "83A762F101E2AC5B64C096D59B0B9CE6D48E4D24C8B9862B917E3F396F56B04F",
        ),
        "com.sec.android.app.sbrowser" to setOf(
            "34DF0E7A9F1CF1892E45C056B4973CD81CCF148A4050D11AEA4AC5A65F900A42",
        ),
        "app.vanadium.browser" to setOf(
            "2139C2A7381845A8E0362F815D0B90083C5F29A69C5E7B3B7F6076C8A0F452E2",
        ),
    )

    fun isTrustedBrowser(
        packageName: String,
        signingCertSha256: String,
        extraAllowlist: Map<String, Set<String>> = emptyMap(),
    ): Boolean {
        val normalized = DalVerifier.normalizeSha256Fingerprint(signingCertSha256) ?: return false
        val expected = (extraAllowlist[packageName] ?: defaultAllowlist[packageName]) ?: return false
        return expected.any { DalVerifier.normalizeSha256Fingerprint(it) == normalized }
    }
}

object PasskeyRpIdNormalizer {
    fun normalizeRpId(rawRpId: String): String? {
        val host = rawRpId.trim().lowercase().trimEnd('.')
        if (host.isEmpty() || host.length > 253) return null
        if (!host.contains('.')) return null
        if (host.contains('/') || host.contains(':') || host.contains('@') || host.contains(' ')) return null
        // Reject IPv4 literals
        if (host.all { it.isDigit() || it == '.' }) return null
        val labels = host.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 || it.startsWith('-') || it.endsWith('-') }) return null
        return host
    }

    fun isOriginAllowedForRpId(origin: String, rpId: String): Boolean {
        val normalizedRpId = normalizeRpId(rpId) ?: return false
        val uri = runCatching { URI(origin.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val originHost = uri.host?.lowercase()?.trimEnd('.') ?: return false
        return originHost == normalizedRpId || originHost.endsWith(".$normalizedRpId")
    }
}

sealed interface ResolvedPasskeyOrigin {
    data class Valid(val origin: String, val normalizedRpId: String) : ResolvedPasskeyOrigin
    data class Rejected(val reason: String) : ResolvedPasskeyOrigin
}

/**
 * Resolves and verifies WebAuthn origin & RP ID for Android Credential Provider requests:
 * - Trusted browsers: validates privileged HTTPS `callingOrigin` against `rpId`.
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
            ?: return ResolvedPasskeyOrigin.Rejected("Invalid RP ID")
        if (signingCertSha256Bytes.size != 32) {
            return ResolvedPasskeyOrigin.Rejected("Invalid signing certificate SHA-256 digest")
        }
        val certHex = signingCertSha256Bytes.joinToString("") { "%02X".format(it) }

        if (!privilegedOrigin.isNullOrBlank()) {
            if (!TrustedBrowserRegistry.isTrustedBrowser(callingPackageName, certHex, extraBrowserAllowlist)) {
                return ResolvedPasskeyOrigin.Rejected("Untrusted browser cannot supply privileged origin")
            }
            if (!PasskeyRpIdNormalizer.isOriginAllowedForRpId(privilegedOrigin, normalizedRpId)) {
                return ResolvedPasskeyOrigin.Rejected("Origin does not match RP ID $normalizedRpId")
            }
            return ResolvedPasskeyOrigin.Valid(
                origin = privilegedOrigin.trim(),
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
