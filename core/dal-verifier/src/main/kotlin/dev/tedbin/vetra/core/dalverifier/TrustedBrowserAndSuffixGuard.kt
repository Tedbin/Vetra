package dev.tedbin.vetra.core.dalverifier

/**
 * Public-suffix / multi-label eTLD & PaaS hosting guard shared by Autofill and Passkey
 * to prevent cross-tenant RP ID registration or cross-site credential autofill.
 */
object PublicSuffixGuard {
    private val multiLabelPublicSuffixes: Set<String> = setOf(
        // Multi-label ccTLDs
        "co.uk", "org.uk", "ac.uk", "gov.uk", "net.uk",
        "com.cn", "net.cn", "org.cn", "gov.cn", "edu.cn",
        "com.hk", "org.hk", "edu.hk", "gov.hk",
        "com.tw", "org.tw", "edu.tw", "gov.tw",
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
        "co.kr", "or.kr", "go.kr", "ac.kr",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "com.br", "org.br", "net.br", "gov.br",
        "com.sg", "org.sg", "edu.sg", "gov.sg",
        "co.in", "net.in", "org.in", "gov.in", "ac.in",
        "co.nz", "net.nz", "org.nz", "govt.nz",
        "com.mx", "org.mx", "gob.mx",
        "co.za", "org.za", "gov.za",
        // Major multi-tenant PaaS / hosting public suffixes
        "github.io", "gitlab.io", "pages.dev", "workers.dev",
        "web.app", "firebaseapp.com", "appspot.com", "run.app",
        "herokuapp.com", "netlify.app", "vercel.app", "fly.dev",
        "azurewebsites.net", "cloudfront.net", "amazonaws.com",
        "s3.amazonaws.com", "blogspot.com", "wordpress.com",
        "tumblr.com", "myshopify.com", "ngrok.io", "ngrok-free.app",
    )

    fun isPublicSuffix(normalizedHost: String): Boolean {
        val host = normalizedHost.trim().lowercase().trimEnd('.')
        if (host.isEmpty() || !host.contains('.')) return true
        return host in multiLabelPublicSuffixes
    }

    /**
     * Returns true iff [normalizedHost] is a registrable domain (at least eTLD+1)
     * and not itself a public suffix or multi-tenant hosting suffix.
     */
    fun isRegistrableDomain(normalizedHost: String): Boolean {
        val host = normalizedHost.trim().lowercase().trimEnd('.')
        if (host.isEmpty() || !host.contains('.')) return false
        if (host in multiLabelPublicSuffixes) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        if (labels.size == 2 && host in multiLabelPublicSuffixes) return false
        return true
    }
}

/**
 * Strict SHA-256 signing certificate allowlist for privileged browsers shared across
 * Autofill (`webDomain` trust) and Credential Manager Passkeys (`CallingAppInfo.getOrigin`).
 *
 * All fingerprints are verified official Android release signing certificate SHA-256 digests
 * (aligned with the Android Credential Manager / Chromium privileged browser allowlist).
 */
object TrustedBrowserRegistry {
    private val defaultAllowlist: Map<String, Set<String>> = mapOf(
        // Google Chrome (Stable)
        "com.android.chrome" to setOf(
            "F0FD6C5B410F25CB25C3B53346C8972FAE30F8EE7411DF910480AD6B2D60DB83",
        ),
        // Google Chrome Beta
        "com.chrome.beta" to setOf(
            "1975B2F17177BC89A5DFF31F9E64A6CAE281A53DC1D1D59B1D147FE1C82AFA00",
        ),
        // Google Chrome Dev
        "com.chrome.dev" to setOf(
            "1975B2F17177BC89A5DFF31F9E64A6CAE281A53DC1D1D59B1D147FE1C82AFA00",
        ),
        // Google Chrome Canary
        "com.chrome.canary" to setOf(
            "1975B2F17177BC89A5DFF31F9E64A6CAE281A53DC1D1D59B1D147FE1C82AFA00",
        ),
        // Microsoft Edge
        "com.microsoft.emmx" to setOf(
            "A457D2C0123A775405B72F8C152B87F16236C1A236A530B2E526A852A2C6B0F0",
            "041F213191A2259150221C1D243C6445921614D4A7916E22D9B3380E9F15457D",
        ),
        // Mozilla Firefox (Stable, Beta, Nightly)
        "org.mozilla.firefox" to setOf(
            "A78B62A5165B4494B2FEAD9E76A280D22D937FEE6251AECE599446B2EA319B04",
        ),
        "org.mozilla.firefox_beta" to setOf(
            "A78B62A5165B4494B2FEAD9E76A280D22D937FEE6251AECE599446B2EA319B04",
        ),
        "org.mozilla.fenix" to setOf(
            "5004779088E7F988D5BC5CC5F8798FEB64F87689BA53284529DCE01325C6866A",
        ),
        // Brave Browser
        "com.brave.browser" to setOf(
            "9C2DB70513515FDDFBC5855F5615612937A8091B629D90B8C90E8A64A0E287C6",
        ),
        // Samsung Internet
        "com.sec.android.app.sbrowser" to setOf(
            "34DF0E7A9F1CF1892E45C056B4973CD81CCF148A4050D11AEA4AC5A65F900A42",
        ),
        // Opera Browser
        "com.opera.browser" to setOf(
            "26890877A74267E6E6B536D0A4091536F8C94483585D4F1160354738025E117D",
        ),
        // Vivaldi Browser
        "com.vivaldi.browser" to setOf(
            "93A140596A98475285F917623354C5620A43967E4582461445050241A1D51E7F",
        ),
        // DuckDuckGo Privacy Browser
        "com.duckduckgo.mobile.android" to setOf(
            "BB7BB31C573C46A1DA7FC5C528A6ACF432108456FEEC50810C7F33694EB3D2D4",
        ),
        // Vanadium (GrapheneOS)
        "app.vanadium.browser" to setOf(
            "21332D9754275D49B63B2340C1732B3455628258529D9852002857C31444C041",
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
