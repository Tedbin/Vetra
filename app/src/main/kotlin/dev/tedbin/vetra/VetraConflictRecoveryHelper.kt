package dev.tedbin.vetra

import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.storagesaf.SafSyncRuntime
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.settings.ConflictFieldCategory
import dev.tedbin.vetra.feature.settings.ConflictMergeEngine
import dev.tedbin.vetra.feature.settings.EntryConflictItem
import dev.tedbin.vetra.feature.settings.EntryFieldSnapshot
import dev.tedbin.vetra.feature.settings.EntryVersionSnapshot
import dev.tedbin.vetra.feature.settings.ResolvedEntryConflict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays

/**
 * Pure extraction and field-level merge helpers for M5-T2 conflict recovery.
 */
object VetraConflictRecoveryHelper {
    private val STANDARD_KEYS = setOf("Title", "UserName", "Password", "URL", "Notes", "Tags", "otp")

    fun extractEntryVersionSnapshot(handle: VaultHandle, entryUuid: String): EntryVersionSnapshot {
        val detail = handle.getEntryDetail(entryUuid)
        val fields = linkedMapOf<String, EntryFieldSnapshot>()
        fields["Title"] = EntryFieldSnapshot("Title", detail.summary.title, ConflictFieldCategory.TITLE, false)
        fields["UserName"] = EntryFieldSnapshot("UserName", detail.username, ConflictFieldCategory.USERNAME, false)
        val pw = readSecretUtf8OrNull(handle, entryUuid, SecretFieldKey.Password)
        if (pw != null) {
            fields["Password"] = EntryFieldSnapshot("Password", pw, ConflictFieldCategory.PASSWORD, true)
        }
        val urlsJoined = detail.summary.urls.joinToString("\n")
        if (urlsJoined.isNotEmpty()) {
            fields["URL"] = EntryFieldSnapshot("URL", urlsJoined, ConflictFieldCategory.URL, false)
        }
        if (detail.notes.isNotEmpty()) {
            fields["Notes"] = EntryFieldSnapshot("Notes", detail.notes, ConflictFieldCategory.NOTES, false)
        }
        val tagsJoined = detail.summary.tags.joinToString(",")
        if (tagsJoined.isNotEmpty()) {
            fields["Tags"] = EntryFieldSnapshot("Tags", tagsJoined, ConflictFieldCategory.TAGS, false)
        }
        if (detail.summary.hasTotp) {
            val otp = readSecretUtf8OrNull(handle, entryUuid, SecretFieldKey.TotpUri)
            if (otp != null) {
                fields["otp"] = EntryFieldSnapshot("otp", otp, ConflictFieldCategory.OTP, true)
            }
        }
        for (cf in detail.customFields) {
            val value = if (cf.isProtected) {
                readSecretUtf8OrNull(handle, entryUuid, SecretFieldKey.CustomProtected, cf.key).orEmpty()
            } else {
                cf.plainValue.orEmpty()
            }
            val category = if (cf.isProtected) {
                ConflictFieldCategory.PROTECTED_CUSTOM_FIELD
            } else {
                ConflictMergeEngine.inferCategory(cf.key)
            }
            val sensitive = ConflictMergeEngine.isSensitiveField(cf.key, category, cf.isProtected)
            fields[cf.key] = EntryFieldSnapshot(cf.key, value, category, sensitive)
        }
        return EntryVersionSnapshot(
            entryUuid = entryUuid,
            displayTitle = detail.summary.title.ifBlank { entryUuid },
            fields = fields,
            lastModifiedEpochSec = detail.summary.updatedAtEpochSec,
        )
    }

    fun extractMeaningfulConflicts(
        localHandle: VaultHandle,
        externalHandle: VaultHandle,
    ): List<EntryConflictItem> {
        val localEntries = localHandle.listEntries(includeRecycleBin = false)
        val externalUuids = externalHandle.listEntries(includeRecycleBin = false).map { it.uuid }.toSet()
        val commonUuids = localEntries.map { it.uuid }.filter { it in externalUuids }
        if (commonUuids.isEmpty()) return emptyList()
        val localSnaps = commonUuids.map { extractEntryVersionSnapshot(localHandle, it) }
        val externalSnaps = commonUuids.map { extractEntryVersionSnapshot(externalHandle, it) }
        return ConflictMergeEngine.analyzeConflicts(localSnaps, externalSnaps)
    }

    fun buildMergedEntryDraft(
        existing: EntryDetail,
        resolved: ResolvedEntryConflict,
        fallbackPasswordUtf8: ByteArray? = null,
        fallbackTotpUtf8: ByteArray? = null,
    ): EntryDraft {
        val merged = resolved.mergedFields
        val title = merged["Title"]?.value ?: existing.summary.title
        val username = merged["UserName"]?.value ?: existing.username
        val notes = merged["Notes"]?.value ?: existing.notes
        val urls = merged["URL"]?.value
            ?.lines()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        val tags = merged["Tags"]?.value
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        val passwordBytes = merged["Password"]?.value?.toByteArray(StandardCharsets.UTF_8) ?: fallbackPasswordUtf8
        val totpBytes = merged["otp"]?.value?.toByteArray(StandardCharsets.UTF_8) ?: fallbackTotpUtf8

        val plainCustom = linkedMapOf<String, String>()
        val protectedCustom = linkedMapOf<String, ByteArray>()
        for ((key, snap) in merged) {
            if (key in STANDARD_KEYS) continue
            if (snap.isSensitive || snap.category == ConflictFieldCategory.PROTECTED_CUSTOM_FIELD) {
                protectedCustom[key] = snap.value.toByteArray(StandardCharsets.UTF_8)
            } else {
                plainCustom[key] = snap.value
            }
        }
        return EntryDraft(
            groupUuid = existing.summary.groupUuid,
            kind = existing.summary.kind,
            title = title,
            username = username,
            passwordUtf8 = passwordBytes,
            totpUriUtf8 = totpBytes,
            urls = urls,
            tags = tags,
            notes = notes,
            isFavorite = existing.summary.isFavorite,
            iconKey = existing.summary.iconKey,
            plainCustomFields = plainCustom,
            protectedCustomFieldsUtf8 = protectedCustom,
            preserveUnlistedProtectedFields = false,
            expires = existing.summary.expires,
            expiryTimeEpochSec = existing.summary.expiryTimeEpochSec,
        )
    }

    private fun readSecretUtf8OrNull(
        handle: VaultHandle,
        entryUuid: String,
        fieldKey: SecretFieldKey,
        customFieldName: String? = null,
    ): String? {
        val bytes = runCatching { handle.revealSecretUtf8(entryUuid, fieldKey, customFieldName) }.getOrNull()
            ?: return null
        return try {
            if (bytes.isEmpty()) null else String(bytes, StandardCharsets.UTF_8)
        } finally {
            Arrays.fill(bytes, 0.toByte())
        }
    }
}

internal suspend fun VetraVaultController.loadConflictItemsForRecoveryImpl(): List<EntryConflictItem> =
    withContext(Dispatchers.IO) {
        val handle = sessionController.session.value?.vaultHandle ?: return@withContext emptyList()
        if (handle.isLocked()) return@withContext emptyList()
        val prefs = prefsStore.read()
        val boundSaf = prefs.boundSafUri ?: return@withContext emptyList()
        val localFile = activeVaultFile(prefs.activeVaultId)
        val remoteTmp = File(localFile.parentFile, "${localFile.name}.conflict_inspect.tmp")
        var rawKey: ByteArray? = null
        var remoteHandle: VaultHandle? = null
        try {
            SafSyncRuntime.withSafSyncLock {
                syncCoordinator.safGateway.copyRemoteToLocal(boundSaf, remoteTmp.absolutePath)
            }
            rawKey = handle.exportRawCompositeKeyForKeystore()
            remoteHandle = vaultEngine.newCancelToken().use { token ->
                vaultEngine.openKdbxWithCompositeKeyFromPath(
                    ciphertextKdbxPath = remoteTmp.absolutePath,
                    rawCompositeKey = rawKey,
                    cancelToken = token,
                )
            }
            VetraConflictRecoveryHelper.extractMeaningfulConflicts(handle, remoteHandle)
        } catch (t: Throwable) {
            diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Conflict inspection failed: ${t.javaClass.simpleName}")
            emptyList()
        } finally {
            if (rawKey != null) Arrays.fill(rawKey, 0.toByte())
            runCatching { remoteHandle?.lock() }
            runCatching { remoteHandle?.close() }
            remoteTmp.delete()
        }
    }

internal suspend fun VetraVaultController.applyMergedConflictResolutionsImpl(
    resolved: List<ResolvedEntryConflict>,
): Boolean = withContext(Dispatchers.IO) {
    if (resolved.isEmpty()) return@withContext false
    val handle = sessionController.session.value?.vaultHandle ?: return@withContext false
    if (handle.isLocked() || handle.isReadOnlyLegacyKdbx3()) return@withContext false
    val applied = runCatching {
        writeCoordinator.withLocalWriteLock {
            for (item in resolved) {
                val existing = handle.getEntryDetail(item.entryUuid)
                val draft = VetraConflictRecoveryHelper.buildMergedEntryDraft(existing, item)
                try {
                    handle.updateEntry(item.entryUuid, draft)
                } finally {
                    draft.passwordUtf8?.let { Arrays.fill(it, 0.toByte()) }
                    draft.totpUriUtf8?.let { Arrays.fill(it, 0.toByte()) }
                    draft.protectedCustomFieldsUtf8.values.forEach { Arrays.fill(it, 0.toByte()) }
                }
            }
        }
    }
    if (applied.isFailure) {
        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Applying merged conflict resolutions failed")
        return@withContext false
    }
    val prefs = prefsStore.read()
    val commitResult = if (!prefs.boundSafUri.isNullOrBlank()) {
        resolveSafConflict(SafConflictResolution.KEEP_LOCAL_OVERWRITE_REMOTE).map { Unit }
    } else {
        persistActiveVault()
    }
    commitResult.isSuccess
}

/**
 * Standard KeePass 2.x XML v2.0 `.keyx` generator & validator:
 * strictly 32 raw bytes (64 uppercase hex chars) protected by SHA-256 first-4-byte `<Data Hash>`.
 */
object XmlV2KeyxCodec {
    const val KEYFILE_V2_KEY_BYTES: Int = 32
    private val VERSION_REGEX = Regex("<Version>\\s*2\\.00?\\s*</Version>")
    private val DATA_REGEX = Regex("<Data\\s+Hash=\"([0-9A-Fa-f]{8})\">([\\s\\S]*?)</Data>")

    fun generateXmlV2KeyxBytes(random: SecureRandom = SecureRandom()): ByteArray {
        val raw = ByteArray(KEYFILE_V2_KEY_BYTES)
        return try {
            random.nextBytes(raw)
            formatXmlV2KeyxBytes(raw)
        } finally {
            Arrays.fill(raw, 0.toByte())
        }
    }

    fun formatXmlV2KeyxBytes(rawKey: ByteArray): ByteArray {
        require(rawKey.size == KEYFILE_V2_KEY_BYTES) {
            "XML v2 .keyx requires exactly $KEYFILE_V2_KEY_BYTES raw bytes"
        }
        val hashHex = sha256Prefix4Hex(rawKey)
        val hex = rawKey.joinToString("") { "%02X".format(it) }
        val line1 = "${hex.substring(0, 8)} ${hex.substring(8, 16)} ${hex.substring(16, 24)} ${hex.substring(24, 32)}"
        val line2 = "${hex.substring(32, 40)} ${hex.substring(40, 48)} ${hex.substring(48, 56)} ${hex.substring(56, 64)}"
        val xml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<KeyFile>\n")
            append("\t<Meta>\n")
            append("\t\t<Version>2.0</Version>\n")
            append("\t</Meta>\n")
            append("\t<Key>\n")
            append("\t\t<Data Hash=\"").append(hashHex).append("\">\n")
            append("\t\t\t").append(line1).append('\n')
            append("\t\t\t").append(line2).append('\n')
            append("\t\t</Data>\n")
            append("\t</Key>\n")
            append("</KeyFile>\n")
        }
        return xml.toByteArray(StandardCharsets.UTF_8)
    }

    fun verifyXmlV2KeyxBytes(xmlBytes: ByteArray): ByteArray {
        val xml = String(xmlBytes, StandardCharsets.UTF_8)
        require(VERSION_REGEX.containsMatchIn(xml)) { "Keyfile is not KeePass XML v2.00" }
        val match = DATA_REGEX.find(xml) ?: throw IllegalArgumentException("Missing <Data Hash=...> element")
        val declaredHash = match.groupValues[1].uppercase()
        val hexPayload = match.groupValues[2].filter { !it.isWhitespace() }
        require(hexPayload.length == KEYFILE_V2_KEY_BYTES * 2 && hexPayload.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            "XML v2 .keyx payload must be exactly 64 hex characters (32 bytes)"
        }
        val raw = ByteArray(KEYFILE_V2_KEY_BYTES) { i ->
            hexPayload.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val expectedHash = sha256Prefix4Hex(raw)
        if (!MessageDigest.isEqual(declaredHash.toByteArray(StandardCharsets.US_ASCII), expectedHash.toByteArray(StandardCharsets.US_ASCII))) {
            Arrays.fill(raw, 0.toByte())
            throw IllegalArgumentException("XML v2 .keyx <Data Hash> integrity check failed")
        }
        return raw
    }

    private fun sha256Prefix4Hex(rawKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawKey)
        return (0 until 4).joinToString("") { "%02X".format(digest[it]) }
    }
}
