package dev.tedbin.vetra.core.model

/**
 * Standard, human-readable KDBX `<String>` custom field contract for Vetra credential templates
 * and Keepass2Android-compatible URL / Android app mappings (zero proprietary binary blobs).
 */
object VaultTemplateContract {
    // Template discriminator for Login-backed specialized templates (SSH / Wi-Fi)
    const val TEMPLATE_TYPE_KEY = "TemplateType"
    const val TEMPLATE_SSH = "ssh"
    const val TEMPLATE_WIFI = "wifi"

    // Secure Note
    const val NOTE_FORMAT_KEY = "VETRA_NOTE_FORMAT"
    const val NOTE_FORMAT_MARKDOWN = "markdown"
    const val NOTE_FORMAT_PLAIN = "plain"

    // Bank Card (sensitive fields stored with KDBX Protected="True")
    const val CARD_NUMBER = "CardNumber"
    const val CARD_CVV = "CardCvv"
    const val CARD_PIN = "CardPin"
    const val CARD_HOLDER = "CardHolder"
    const val CARD_EXPIRY = "CardExpiry"
    const val CARD_BRAND = "CardBrand"
    const val CARD_BANK = "CardBank"
    const val CARD_BILLING_ADDRESS = "CardBillingAddress"

    // Identity Document (DocNumber stored with KDBX Protected="True")
    const val DOC_TYPE = "DocType"
    const val DOC_FULL_NAME = "DocFullName"
    const val DOC_NUMBER = "DocNumber"
    const val DOC_ISSUING_COUNTRY = "DocIssuingCountry"
    const val DOC_ISSUING_AUTHORITY = "DocIssuingAuthority"
    const val DOC_ISSUE_DATE = "DocIssueDate"
    const val DOC_EXPIRY_DATE = "DocExpiryDate"
    const val DOC_BIRTH_DATE = "DocBirthDate"

    // SSH Key (SshPrivateKey stored with KDBX Protected="True")
    const val SSH_HOST = "SshHost"
    const val SSH_PORT = "SshPort"
    const val SSH_PUBLIC_KEY = "SshPublicKey"
    const val SSH_PRIVATE_KEY = "SshPrivateKey"
    const val SSH_FINGERPRINT = "SshFingerprint"
    const val SSH_DEFAULT_PORT = "22"

    // Wi-Fi (WifiPassword stored with KDBX Protected="True")
    const val WIFI_SSID = "WifiSsid"
    const val WIFI_SECURITY = "WifiSecurity"
    const val WIFI_PASSWORD = "WifiPassword"
    const val WIFI_HIDDEN = "WifiHidden"
    val WIFI_SECURITY_MODES = listOf("WPA3", "WPA2", "WEP", "Open")

    // Multi-URL & Android App Mapping (KP2A_URL_* read/write; WebDomain read-only compat)
    const val KP2A_URL_PREFIX = "KP2A_URL_"
    const val ANDROID_APP_SCHEME = "androidapp://"
    const val LEGACY_WEB_DOMAIN_KEY = "WebDomain"

    val BANK_CARD_KEYS: Set<String> = setOf(
        CARD_NUMBER, CARD_HOLDER, CARD_EXPIRY, CARD_CVV, CARD_PIN, CARD_BRAND, CARD_BANK, CARD_BILLING_ADDRESS,
        "Card Number", "Card Holder", "Expiry Month", "Expiry Year", "Card Expiry",
        "Card CVV", "CVV", "PIN", "Bank Name", "Brand", "Billing Address",
    )

    val IDENTITY_DOC_KEYS: Set<String> = setOf(
        DOC_TYPE, DOC_FULL_NAME, DOC_NUMBER, DOC_ISSUING_COUNTRY,
        DOC_ISSUING_AUTHORITY, DOC_ISSUE_DATE, DOC_EXPIRY_DATE, DOC_BIRTH_DATE,
    )

    val SSH_KEYS: Set<String> = setOf(
        SSH_HOST, SSH_PORT, SSH_PUBLIC_KEY, SSH_PRIVATE_KEY, SSH_FINGERPRINT,
    )

    val WIFI_KEYS: Set<String> = setOf(
        WIFI_SSID, WIFI_SECURITY, WIFI_PASSWORD, WIFI_HIDDEN,
    )

    val SECURE_NOTE_KEYS: Set<String> = setOf(NOTE_FORMAT_KEY)

    fun kp2aUrlKey(index: Int): String {
        require(index >= 1) { "KP2A_URL index must be >= 1" }
        return "$KP2A_URL_PREFIX$index"
    }

    fun isKp2aUrlKey(key: String): Boolean {
        if (!key.startsWith(KP2A_URL_PREFIX)) return false
        val suffix = key.removePrefix(KP2A_URL_PREFIX)
        return suffix.isNotEmpty() && suffix.all { it.isDigit() }
    }

    fun formatAndroidAppUri(rawPackageOrUri: String): String {
        val trimmed = rawPackageOrUri.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith(ANDROID_APP_SCHEME, ignoreCase = true)) {
            ANDROID_APP_SCHEME + trimmed.substring(ANDROID_APP_SCHEME.length).trim()
        } else {
            ANDROID_APP_SCHEME + trimmed
        }
    }

    fun parseAndroidPackageName(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(ANDROID_APP_SCHEME, ignoreCase = true)) return null
        val pkg = trimmed.substring(ANDROID_APP_SCHEME.length).trim()
        return pkg.ifEmpty { null }
    }

    fun normalizeCardNumberDigits(raw: CharSequence): String {
        val sb = StringBuilder(raw.length)
        for (i in 0 until raw.length) {
            val ch = raw[i]
            if (ch in '0'..'9') sb.append(ch)
        }
        return sb.toString().take(19)
    }

    fun formatCardNumberGrouped(raw: CharSequence): String {
        val digits = normalizeCardNumberDigits(raw)
        if (digits.isEmpty()) return ""
        val sb = StringBuilder(digits.length + digits.length / 4)
        for (i in digits.indices) {
            if (i > 0 && i % 4 == 0) sb.append(' ')
            sb.append(digits[i])
        }
        return sb.toString()
    }
}
