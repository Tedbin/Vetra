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
