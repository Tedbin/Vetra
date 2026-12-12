package dev.tedbin.vetra.core.dalverifier

/**
 * Guard against public suffixes / shared multi-tenant hosting domains being used as
 * WebAuthn RP IDs or Autofill parent-domain wildcards.
 */
object PublicSuffixGuard {
    private val multiLabelPublicSuffixes: Set<String> = setOf(
        // Country-code second-level domains
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "net.uk",
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn", "ac.cn",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "co.jp", "ne.jp", "or.jp", "go.jp", "ac.jp", "ed.jp",
        "co.kr", "or.kr", "go.kr", "ac.kr",
        "com.br", "net.br", "org.br", "gov.br",
        "com.tw", "org.tw", "gov.tw", "edu.tw",
        "com.hk", "org.hk", "gov.hk", "edu.hk",
        "com.sg", "org.sg", "gov.sg", "edu.sg",
        "co.in", "org.in", "gov.in", "ac.in", "net.in",
        "co.nz", "org.nz", "govt.nz", "ac.nz",
        "co.za", "org.za", "gov.za", "ac.za",
        "com.mx", "org.mx", "gob.mx",
        "com.tr", "org.tr", "gov.tr",
        "com.ar", "org.ar", "gov.ar",
        "co.id", "or.id", "go.id", "ac.id",
        "co.th", "or.th", "go.th", "ac.th",
        "com.my", "org.my", "gov.my",
        "com.vn", "org.vn", "gov.vn",
        "com.ph", "org.ph", "gov.ph",
        "com.pl", "net.pl", "org.pl",
        "com.ua", "org.ua", "gov.ua",
        "co.il", "org.il", "gov.il",
        // Major multi-tenant hosting / PaaS public suffixes (PSL private section)
        "github.io", "gitlab.io", "bitbucket.io",
        "appspot.com", "web.app", "firebaseapp.com",
        "pages.dev", "workers.dev", "r2.dev",
        "vercel.app", "netlify.app", "herokuapp.com",
        "cloudfront.net", "amazonaws.com", "s3.amazonaws.com",
        "azurewebsites.net", "blob.core.windows.net",
        "fly.dev", "onrender.com", "railway.app", "glitch.me",
        "blogspot.com", "wordpress.com", "tumblr.com", "medium.com",
        "ngrok.io", "ngrok-free.app", "trycloudflare.com",
    )

    fun isPublicSuffix(normalizedHost: String): Boolean {
        val host = normalizedHost.trim().lowercase().trimEnd('.')
        if (host.isEmpty() || !host.contains('.')) return true
        return host in multiLabelPublicSuffixes
    }
}

/**
 * Explicit allowlist of trusted Android browsers permitted to pass privileged WebAuthn `origin`
 * and trusted Autofill `webDomain` assertions, pinned strictly to 64-hex SHA-256 signing certs.
 */
object TrustedBrowserRegistry {
    private val defaultAllowlist: Map<String, Set<String>> = mapOf(
        "com.android.chrome" to setOf(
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

    /**
     * Generates a Credential Manager `CallingAppInfo.getOrigin(privilegedAllowlistJson)` JSON
     * allowlist document from the active trusted browser registry.
     */
    fun buildPrivilegedBrowserAllowlistJson(
        extraAllowlist: Map<String, Set<String>> = emptyMap(),
    ): String {
        val merged = LinkedHashMap<String, Set<String>>(defaultAllowlist)
        extraAllowlist.forEach { (pkg, certs) -> merged[pkg] = certs }
        val appsJson = merged.entries.mapNotNull { (pkg, certs) ->
            val signaturesJson = certs
                .mapNotNull { DalVerifier.normalizeSha256Fingerprint(it) }
                .distinct()
                .map { fp -> fp.chunked(2).joinToString(":") }
                .joinToString(",") { fp ->
                    """{"build":"release","cert_fingerprint_sha256":"$fp"}"""
                }
            if (signaturesJson.isEmpty()) {
                null
            } else {
                """{"type":"android","info":{"package_name":"$pkg","signatures":[$signaturesJson]}}"""
            }
        }.joinToString(",")
        return """{"apps":[$appsJson]}"""
    }
}
