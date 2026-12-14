package dev.tedbin.vetra.feature.passkey

import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Arrays
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class CxfTransferSummary(
    val importedPasskeys: Int,
    val importedPasswords: Int,
    val skippedDuplicates: Int,
)

/**
 * FIDO CXF/CXP (Credential Exchange Format / Protocol) in-memory encrypted export & import manager.
 *
 * Security invariants:
 * - Zero plaintext files ever written to disk; all JSON serialization & AES-256-GCM encryption
 *   occur strictly in memory.
 * - Wire-compatible with `vetra-core::cxf_exchange` (`HKDF-SHA256` + `AES-256-GCM`, AAD `fido-cxf-v1`).
 * - Passphrase UTF-8 bytes, derived HKDF keys, and plaintext JSON byte arrays are zeroized in `finally`.
 */
object CxfCredentialExchangeManager {
    private const val ENVELOPE_VERSION = 1
    private val HKDF_INFO = "Vetra-FIDO-CXF-CXP-v1-AES256GCM".toByteArray(Charsets.UTF_8)
    private val CXF_AAD = "fido-cxf-v1".toByteArray(Charsets.UTF_8)
    private val b64UrlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val b64UrlDecoder = Base64.getUrlDecoder()

    fun exportVaultToEncryptedCxfBytes(
        handle: VaultHandle,
        passphraseChars: CharArray,
        exporterRpId: String = "vetra.tedbin.dev",
    ): ByteArray {
        require(passphraseChars.isNotEmpty()) { "CXF export passphrase must not be empty" }
        val entries = handle.listEntries(includeRecycleBin = false)
        val itemsJson = StringBuilder()
        var itemCount = 0

        for (summary in entries) {
            val detail = handle.getEntryDetail(summary.uuid)
            val creds = mutableListOf<String>()

            val credId = plainField(detail, "KPEX_PASSKEY_CREDENTIAL_ID")
                ?: revealCustomOrNull(handle, summary.uuid, "KPEX_PASSKEY_CREDENTIAL_ID")
            val rpId = plainField(detail, "KPEX_PASSKEY_RELYING_PARTY")
            val pem = revealCustomOrNull(handle, summary.uuid, "KPEX_PASSKEY_PRIVATE_KEY_PEM")
            if (!credId.isNullOrBlank() && !rpId.isNullOrBlank() && !pem.isNullOrBlank()) {
                val userHandle = revealCustomOrNull(handle, summary.uuid, "KPEX_PASSKEY_USER_HANDLE")
                    ?: plainField(detail, "KPEX_PASSKEY_USER_HANDLE").orEmpty()
                val pkUser = plainField(detail, "KPEX_PASSKEY_USERNAME") ?: detail.username
                val pkDisplay = plainField(detail, "KPEX_PASSKEY_USER_DISPLAY_NAME") ?: pkUser
                val be = plainField(detail, "KPEX_PASSKEY_FLAG_BE")?.let { it != "0" && !it.equals("false", true) } ?: true
                val bs = plainField(detail, "KPEX_PASSKEY_FLAG_BS")?.let { it != "0" && !it.equals("false", true) } ?: true
                val hmac = revealCustomOrNull(handle, summary.uuid, PasskeyPrfSupport.KPEX_PASSKEY_HMAC_KEY)
                    ?: revealCustomOrNull(handle, summary.uuid, PasskeyPrfSupport.KPEX_PASSKEY_PRF_SECRET_KEY)
                creds.add(
                    buildString {
                        append("{\"type\":\"passkey\",")
                        append("\"credentialId\":\"").append(esc(SoftwarePasskeyExecutor.normalizeUnpaddedBase64Url(credId))).append("\",")
                        append("\"rpId\":\"").append(esc(rpId.trim())).append("\",")
                        append("\"userName\":\"").append(esc(pkUser)).append("\",")
                        append("\"userDisplayName\":\"").append(esc(pkDisplay)).append("\",")
                        append("\"userHandleB64url\":\"").append(esc(userHandle)).append("\",")
                        append("\"privateKeyPem\":\"").append(esc(pem)).append("\",")
                        append("\"backupEligible\":").append(be).append(',')
                        append("\"backupState\":").append(bs)
                        if (!hmac.isNullOrBlank()) {
                            append(",\"hmacSecretB64url\":\"").append(esc(hmac.trim())).append('"')
                        }
                        append('}')
                    },
                )
            }

            val password = revealSecretOrNull(handle, summary.uuid, SecretFieldKey.Password).orEmpty()
            val totpUri = revealSecretOrNull(handle, summary.uuid, SecretFieldKey.TotpUri)
            if (password.isNotEmpty() || (detail.username.isNotEmpty() && creds.isEmpty())) {
                creds.add(
                    buildString {
                        append("{\"type\":\"basic-auth\",")
                        append("\"username\":\"").append(esc(detail.username)).append("\",")
                        append("\"password\":\"").append(esc(password)).append('"')
                        if (!totpUri.isNullOrBlank()) {
                            append(",\"totpUri\":\"").append(esc(totpUri)).append('"')
                        }
                        append('}')
                    },
                )
            }

            if (creds.isEmpty()) continue
            if (itemCount > 0) itemsJson.append(',')
            itemCount += 1
            itemsJson.append("{\"id\":\"").append(esc(summary.uuid)).append("\",")
            itemsJson.append("\"title\":\"").append(esc(summary.title)).append("\",")
            itemsJson.append("\"credentials\":[").append(creds.joinToString(",")).append("],")
            val urlsJson = summary.urls.filter { it.isNotBlank() }.joinToString(",") { "\"${esc(it)}\"" }
            itemsJson.append("\"scopeUrls\":[").append(urlsJson).append("]")
            if (detail.notes.isNotEmpty()) {
                itemsJson.append(",\"notes\":\"").append(esc(detail.notes)).append('"')
            }
            itemsJson.append('}')
        }

        val docJson = buildString {
            append("{\"version\":{\"major\":0,\"minor\":1},")
            append("\"exporterRpId\":\"").append(esc(exporterRpId)).append("\",")
            append("\"timestamp\":").append(System.currentTimeMillis() / 1000L).append(',')
            append("\"accounts\":[{\"id\":\"vetra-primary-vault\",\"userName\":\"\",\"items\":[")
            append(itemsJson)
            append("]}]}")
        }
        val plainBytes = docJson.toByteArray(Charsets.UTF_8)
        try {
            return encryptEnvelope(plainBytes, passphraseChars)
        } finally {
            Arrays.fill(plainBytes, 0.toByte())
        }
    }

    fun importEncryptedCxfBytesIntoVault(
        handle: VaultHandle,
        encryptedBytes: ByteArray,
        passphraseChars: CharArray,
    ): CxfTransferSummary {
        require(!handle.isReadOnlyLegacyKdbx3()) { "Read-only KDBX 3.1 vault cannot import CXF" }
        require(passphraseChars.isNotEmpty()) { "CXF import passphrase must not be empty" }
        val plainBytes = decryptEnvelope(encryptedBytes, passphraseChars)
        try {
            val docStr = String(plainBytes, Charsets.UTF_8)
            val root = StrictWebAuthnJsonParser.parseObject(docStr)
                ?: error("Malformed CXF document JSON")
            val accounts = root["accounts"] as? List<*> ?: error("CXF document missing accounts")
            val rootGroupUuid = handle.listGroups().firstOrNull()?.uuid ?: error("Vault has no root group")

            val existingPasskeyIds = handle.listAllPasskeys()
                .map { SoftwarePasskeyExecutor.normalizeUnpaddedBase64Url(it.credentialIdB64Url) }
                .toMutableSet()
            val existingLogins = handle.listEntries(includeRecycleBin = false)
                .map { summary ->
                    val uname = runCatching { handle.getEntryDetail(summary.uuid).username }.getOrDefault("")
                    Triple(summary.title.lowercase(), uname.lowercase(), summary.urls.firstOrNull().orEmpty().lowercase())
                }
                .toMutableSet()

            var importedPasskeys = 0
            var importedPasswords = 0
            var skippedDuplicates = 0

            for (accObj in accounts) {
                val items = (accObj as? Map<*, *>)?.get("items") as? List<*> ?: continue
                for (itemObj in items) {
                    val item = itemObj as? Map<*, *> ?: continue
                    val title = (item["title"] as? String).orEmpty()
                    val notes = (item["notes"] as? String).orEmpty()
                    val urls = (item["scopeUrls"] as? List<*>)?.mapNotNull { it as? String }?.filter { it.isNotBlank() }.orEmpty()
                    val creds = item["credentials"] as? List<*> ?: continue

                    val pk = creds.mapNotNull { it as? Map<*, *> }.firstOrNull { it["type"] == "passkey" }
                    val bc = creds.mapNotNull { it as? Map<*, *> }.firstOrNull { it["type"] == "basic-auth" }
                    if (pk == null && bc == null) continue

                    val plainFields = LinkedHashMap<String, String>()
                    val protectedFields = LinkedHashMap<String, ByteArray>()
                    var kind = EntryKind.Login
                    var username = ""
                    var passwordBytes: ByteArray? = null
                    var totpBytes: ByteArray? = null

                    if (pk != null) {
                        val rawCid = (pk["credentialId"] as? String).orEmpty()
                        val normCid = SoftwarePasskeyExecutor.normalizeUnpaddedBase64Url(rawCid)
                        if (normCid.isEmpty() || !existingPasskeyIds.add(normCid)) {
                            skippedDuplicates += 1
                            continue
                        }
                        val rpId = (pk["rpId"] as? String).orEmpty()
                        val pkUser = (pk["userName"] as? String).orEmpty()
                        val pkDisplay = (pk["userDisplayName"] as? String).orEmpty().ifBlank { pkUser }
                        val userHandle = (pk["userHandleB64url"] as? String).orEmpty()
                        val pem = (pk["privateKeyPem"] as? String).orEmpty()
                        val be = (pk["backupEligible"] as? Boolean) ?: true
                        val bs = (pk["backupState"] as? Boolean) ?: true
                        val hmac = (pk["hmacSecretB64url"] as? String)?.trim().orEmpty()

                        kind = EntryKind.Passkey
                        username = pkUser
                        protectedFields["KPEX_PASSKEY_CREDENTIAL_ID"] = normCid.toByteArray(Charsets.UTF_8)
                        protectedFields["KPEX_PASSKEY_PRIVATE_KEY_PEM"] = pem.toByteArray(Charsets.UTF_8)
                        protectedFields["KPEX_PASSKEY_USER_HANDLE"] = userHandle.toByteArray(Charsets.UTF_8)
                        plainFields["KPEX_PASSKEY_RELYING_PARTY"] = rpId
                        plainFields["KPEX_PASSKEY_USERNAME"] = pkUser
                        plainFields["KPEX_PASSKEY_USER_DISPLAY_NAME"] = pkDisplay
                        plainFields["KPEX_PASSKEY_ORIGIN"] = if (rpId.isNotBlank()) "https://$rpId" else ""
                        plainFields["KPEX_PASSKEY_FLAG_BE"] = if (be) "1" else "0"
                        plainFields["KPEX_PASSKEY_FLAG_BS"] = if (bs) "1" else "0"
                        plainFields["Passkey"] = ""
                        if (hmac.isNotEmpty()) {
                            protectedFields[PasskeyPrfSupport.KPEX_PASSKEY_HMAC_KEY] = hmac.toByteArray(Charsets.UTF_8)
                            plainFields[PasskeyPrfSupport.KPEX_PASSKEY_PRF_ENABLED_KEY] = "1"
                        }
                        importedPasskeys += 1
                    }

                    if (bc != null) {
                        val bcUser = (bc["username"] as? String).orEmpty()
                        val bcPass = (bc["password"] as? String).orEmpty()
                        val bcTotp = (bc["totpUri"] as? String)?.trim().orEmpty()
                        if (pk == null) {
                            val key = Triple(title.lowercase(), bcUser.lowercase(), urls.firstOrNull().orEmpty().lowercase())
                            if (!existingLogins.add(key)) {
                                skippedDuplicates += 1
                                continue
                            }
                        }
                        username = bcUser.ifBlank { username }
                        if (bcPass.isNotEmpty()) passwordBytes = bcPass.toByteArray(Charsets.UTF_8)
                        if (bcTotp.isNotEmpty()) totpBytes = bcTotp.toByteArray(Charsets.UTF_8)
                        importedPasswords += 1
                    }

                    try {
                        handle.createEntry(
                            EntryDraft(
                                groupUuid = rootGroupUuid,
                                kind = kind,
                                title = title.ifBlank { plainFields["KPEX_PASSKEY_RELYING_PARTY"].orEmpty() },
                                username = username,
                                passwordUtf8 = passwordBytes,
                                totpUriUtf8 = totpBytes,
                                urls = urls,
                                tags = emptyList(),
                                notes = notes,
                                isFavorite = false,
                                iconKey = null,
                                plainCustomFields = plainFields,
                                protectedCustomFieldsUtf8 = protectedFields,
                                preserveUnlistedProtectedFields = false,
                            ),
                        )
                    } finally {
                        passwordBytes?.let { Arrays.fill(it, 0.toByte()) }
                        totpBytes?.let { Arrays.fill(it, 0.toByte()) }
                        protectedFields.values.forEach { Arrays.fill(it, 0.toByte()) }
                    }
                }
            }

            return CxfTransferSummary(
                importedPasskeys = importedPasskeys,
                importedPasswords = importedPasswords,
                skippedDuplicates = skippedDuplicates,
            )
        } finally {
            Arrays.fill(plainBytes, 0.toByte())
        }
    }

    internal fun encryptEnvelope(plaintext: ByteArray, passphraseChars: CharArray): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val passBytes = charArrayToUtf8(passphraseChars)
        var key: ByteArray? = null
        try {
            key = hkdfSha25632(passBytes, salt, HKDF_INFO)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(CXF_AAD)
            val ciphertext = cipher.doFinal(plaintext)
            val envJson = buildString {
                append("{\"version\":").append(ENVELOPE_VERSION).append(',')
                append("\"kdf\":\"HKDF-SHA256\",\"cipher\":\"AES-256-GCM\",")
                append("\"saltB64url\":\"").append(b64UrlEncoder.encodeToString(salt)).append("\",")
                append("\"nonceB64url\":\"").append(b64UrlEncoder.encodeToString(nonce)).append("\",")
                append("\"ciphertextB64url\":\"").append(b64UrlEncoder.encodeToString(ciphertext)).append("\"}")
            }
            return envJson.toByteArray(Charsets.UTF_8)
        } finally {
            Arrays.fill(passBytes, 0.toByte())
            if (key != null) Arrays.fill(key, 0.toByte())
        }
    }

    internal fun decryptEnvelope(envelopeBytes: ByteArray, passphraseChars: CharArray): ByteArray {
        val env = StrictWebAuthnJsonParser.parseObject(String(envelopeBytes, Charsets.UTF_8))
            ?: error("Invalid CXF envelope JSON")
        val version = (env["version"] as? Number)?.toInt() ?: -1
        require(version == ENVELOPE_VERSION) { "Unsupported CXF envelope version: $version" }
        val cipherName = (env["cipher"] as? String).orEmpty()
        require(cipherName.equals("AES-256-GCM", ignoreCase = true)) { "Unsupported CXF cipher: $cipherName" }
        val salt = b64UrlDecoder.decode((env["saltB64url"] as? String).orEmpty().trimEnd('='))
        val nonce = b64UrlDecoder.decode((env["nonceB64url"] as? String).orEmpty().trimEnd('='))
        val ciphertext = b64UrlDecoder.decode((env["ciphertextB64url"] as? String).orEmpty().trimEnd('='))
        require(salt.size >= 16 && nonce.size == 12) { "Invalid CXF salt or nonce length" }

        val passBytes = charArrayToUtf8(passphraseChars)
        var key: ByteArray? = null
        try {
            key = hkdfSha25632(passBytes, salt, HKDF_INFO)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(CXF_AAD)
            return cipher.doFinal(ciphertext)
        } finally {
            Arrays.fill(passBytes, 0.toByte())
            if (key != null) Arrays.fill(key, 0.toByte())
        }
    }

    private fun hkdfSha25632(ikm: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        val extract = Mac.getInstance("HmacSHA256")
        extract.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = extract.doFinal(ikm)
        try {
            val expand = Mac.getInstance("HmacSHA256")
            expand.init(SecretKeySpec(prk, "HmacSHA256"))
            expand.update(info)
            expand.update(0x01.toByte())
            return expand.doFinal()
        } finally {
            Arrays.fill(prk, 0.toByte())
        }
    }

    private fun plainField(detail: EntryDetail, key: String): String? =
        detail.customFields.firstOrNull { !it.isProtected && it.key == key }?.plainValue

    private fun revealCustomOrNull(handle: VaultHandle, uuid: String, field: String): String? = runCatching {
        val raw = handle.revealSecretUtf8(uuid, SecretFieldKey.CustomProtected, customFieldName = field)
        try {
            String(raw, Charsets.UTF_8).takeIf { it.isNotEmpty() }
        } finally {
            Arrays.fill(raw, 0.toByte())
        }
    }.getOrNull()

    private fun revealSecretOrNull(handle: VaultHandle, uuid: String, key: SecretFieldKey): String? = runCatching {
        val raw = handle.revealSecretUtf8(uuid, key)
        try {
            String(raw, Charsets.UTF_8).takeIf { it.isNotEmpty() }
        } finally {
            Arrays.fill(raw, 0.toByte())
        }
    }.getOrNull()

    private fun charArrayToUtf8(chars: CharArray): ByteArray {
        val bb = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        val out = ByteArray(bb.remaining())
        bb.get(out)
        if (bb.hasArray()) Arrays.fill(bb.array(), 0.toByte())
        return out
    }

    private fun esc(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }
}
