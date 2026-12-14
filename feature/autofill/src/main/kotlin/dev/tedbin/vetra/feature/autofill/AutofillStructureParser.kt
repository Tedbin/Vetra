package dev.tedbin.vetra.feature.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import dev.tedbin.vetra.core.session.toZeroizableCharArray

data class ParsedAutofillForm(
    val packageName: String?,
    val webDomain: String?,
    val webScheme: String? = null,
    val usernameIds: List<AutofillId>,
    val passwordIds: List<AutofillId>,
    val otpIds: List<AutofillId>,
) {
    val allTargetIds: List<AutofillId>
        get() = usernameIds + passwordIds + otpIds

    val hasFillableFields: Boolean
        get() = usernameIds.isNotEmpty() || passwordIds.isNotEmpty() || otpIds.isNotEmpty()

    val isHttpsWebDomain: Boolean
        get() = !webDomain.isNullOrBlank() && webScheme.equals("https", ignoreCase = true)
}

/**
 * Extracted credentials from an Autofill `onSaveRequest` AssistStructure.
 * Password is extracted directly into a mutable zeroizable [CharArray].
 */
data class ParsedSaveCredential(
    val packageName: String?,
    val webDomain: String?,
    val webScheme: String?,
    val username: String,
    val passwordChars: CharArray,
) {
    fun clearSecrets() {
        passwordChars.fill('\u0000')
    }
}

enum class AutofillFieldKind {
    USERNAME,
    PASSWORD,
    OTP,
    IGNORED,
}

object AutofillFieldClassifier {
    fun classifyHintsAndMetadata(
        autofillHints: Array<out String>?,
        hintText: String?,
        idEntry: String?,
        inputType: Int,
        htmlName: String?,
        htmlType: String?,
    ): AutofillFieldKind {
        val hints = autofillHints?.map { it.lowercase() }.orEmpty()
        if (hints.any { it.contains("2fa") || it.contains("otp") || it == "smsotpcode" || it == "2faappotpcode" }) {
            return AutofillFieldKind.OTP
        }
        if (hints.any { it == View.AUTOFILL_HINT_PASSWORD || it.contains("password") }) {
            return AutofillFieldKind.PASSWORD
        }
        if (hints.any {
                it == View.AUTOFILL_HINT_USERNAME ||
                    it == View.AUTOFILL_HINT_EMAIL_ADDRESS ||
                    it.contains("username") ||
                    it.contains("email")
            }
        ) {
            return AutofillFieldKind.USERNAME
        }

        if (htmlType.equals("password", ignoreCase = true)) return AutofillFieldKind.PASSWORD
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_TEXT && (
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                )
        ) {
            return AutofillFieldKind.PASSWORD
        }

        val combined = listOfNotNull(hintText, idEntry, htmlName)
            .joinToString(" ")
            .lowercase()
        if (combined.contains("totp") || combined.contains("hotp") || combined.contains("otp") || combined.contains("verification code") || combined.contains("验证码") || combined.contains("动态码")) {
            return AutofillFieldKind.OTP
        }
        if (combined.contains("password") || combined.contains("passwd") || combined.contains("密码")) {
            return AutofillFieldKind.PASSWORD
        }
        if (combined.contains("username") || combined.contains("email") || combined.contains("login") ||
            combined.contains("账号") || combined.contains("用户名")
        ) {
            return AutofillFieldKind.USERNAME
        }
        return AutofillFieldKind.IGNORED
    }
}

object AutofillStructureParser {
    fun parse(structure: AssistStructure): ParsedAutofillForm {
        val usernameIds = mutableListOf<AutofillId>()
        val passwordIds = mutableListOf<AutofillId>()
        val otpIds = mutableListOf<AutofillId>()
        var webDomain: String? = null
        var webScheme: String? = null
        val pkgName = structure.activityComponent?.packageName

        for (i in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode ?: continue
            traverseNode(
                node = root,
                onDomain = { domain, scheme ->
                    if (webDomain == null && domain.isNotBlank()) {
                        webDomain = domain
                        webScheme = scheme
                    }
                },
                usernameIds = usernameIds,
                passwordIds = passwordIds,
                otpIds = otpIds,
            )
        }
        return ParsedAutofillForm(
            packageName = pkgName,
            webDomain = webDomain,
            webScheme = webScheme,
            usernameIds = usernameIds,
            passwordIds = passwordIds,
            otpIds = otpIds,
        )
    }

    fun parseSaveValues(structure: AssistStructure): ParsedSaveCredential? {
        var webDomain: String? = null
        var webScheme: String? = null
        var username = ""
        var passwordChars: CharArray? = null
        val pkgName = structure.activityComponent?.packageName

        fun walk(node: AssistStructure.ViewNode) {
            val domain = node.webDomain
            if (webDomain == null && !domain.isNullOrBlank()) {
                webDomain = domain
                webScheme = node.webScheme
            }
            val attrs = node.htmlInfo?.attributes.orEmpty()
            val htmlName = attrs.firstOrNull { it.first.equals("name", ignoreCase = true) }?.second
            val htmlType = attrs.firstOrNull { it.first.equals("type", ignoreCase = true) }?.second
            val kind = AutofillFieldClassifier.classifyHintsAndMetadata(
                autofillHints = node.autofillHints,
                hintText = node.hint,
                idEntry = node.idEntry,
                inputType = node.inputType,
                htmlName = htmlName,
                htmlType = htmlType,
            )
            val textValue = node.autofillValue?.takeIf { it.isText }?.textValue ?: node.text
            if (textValue != null && textValue.isNotEmpty()) {
                when (kind) {
                    AutofillFieldKind.USERNAME -> if (username.isEmpty()) username = textValue.toString().trim()
                    AutofillFieldKind.PASSWORD -> if (passwordChars == null) {
                        passwordChars = textValue.toZeroizableCharArray()
                    }
                    else -> Unit
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChildAt(i) ?: continue
                walk(child)
            }
        }

        for (i in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode ?: continue
            walk(root)
        }
        val pw = passwordChars ?: return null
        if (pw.isEmpty()) return null
        return ParsedSaveCredential(
            packageName = pkgName,
            webDomain = webDomain,
            webScheme = webScheme,
            username = username,
            passwordChars = pw,
        )
    }

    private fun traverseNode(
        node: AssistStructure.ViewNode,
        onDomain: (String, String?) -> Unit,
        usernameIds: MutableList<AutofillId>,
        passwordIds: MutableList<AutofillId>,
        otpIds: MutableList<AutofillId>,
    ) {
        val domain = node.webDomain
        if (!domain.isNullOrBlank()) {
            onDomain(domain, node.webScheme)
        }
        val autofillId = node.autofillId
        if (autofillId != null && node.visibility == View.VISIBLE) {
            val attrs = node.htmlInfo?.attributes.orEmpty()
            val htmlName = attrs.firstOrNull { it.first.equals("name", ignoreCase = true) }?.second
            val htmlType = attrs.firstOrNull { it.first.equals("type", ignoreCase = true) }?.second
            when (
                AutofillFieldClassifier.classifyHintsAndMetadata(
                    autofillHints = node.autofillHints,
                    hintText = node.hint,
                    idEntry = node.idEntry,
                    inputType = node.inputType,
                    htmlName = htmlName,
                    htmlType = htmlType,
                )
            ) {
                AutofillFieldKind.USERNAME -> usernameIds.add(autofillId)
                AutofillFieldKind.PASSWORD -> passwordIds.add(autofillId)
                AutofillFieldKind.OTP -> otpIds.add(autofillId)
                AutofillFieldKind.IGNORED -> Unit
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChildAt(i) ?: continue
            traverseNode(child, onDomain, usernameIds, passwordIds, otpIds)
        }
    }
}
