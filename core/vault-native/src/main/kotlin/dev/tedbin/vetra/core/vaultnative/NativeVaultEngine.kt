package dev.tedbin.vetra.core.vaultnative

import dev.tedbin.vetra.core.model.Argon2BenchmarkReport
import dev.tedbin.vetra.core.model.AttachmentMeta
import dev.tedbin.vetra.core.model.CsvImportFormat
import dev.tedbin.vetra.core.model.CsvImportReport
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.CustomIconMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.HistoryEntryDetail
import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.MergeReport
import dev.tedbin.vetra.core.model.MigratedOtpAccount
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.PasskeyAssertionResult
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.model.PasskeyRegistrationResult
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import dev.tedbin.vetra.core.model.SteamSessionTokens
import dev.tedbin.vetra.core.model.SteamTokenPatch
import dev.tedbin.vetra.core.model.VaultErrorCode
import dev.tedbin.vetra.core.model.VaultException
import dev.tedbin.vetra.core.model.VaultHealthReport
import dev.tedbin.vetra.core.vaultapi.VaultCancelToken
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.zacsweers.metro.Inject
import uniffi.vetra_core.CancelToken as NativeCancelToken
import uniffi.vetra_core.CsvImportFormat as NativeCsvImportFormat
import uniffi.vetra_core.EntryDraft as NativeEntryDraft
import uniffi.vetra_core.EntryKind as NativeEntryKind
import uniffi.vetra_core.EntrySummary as NativeEntrySummary
import uniffi.vetra_core.KdfPreset as NativeKdfPreset
import uniffi.vetra_core.PasskeyMatch as NativePasskeyMatch
import uniffi.vetra_core.SecretFieldKey as NativeSecretFieldKey
import uniffi.vetra_core.VaultHandle as NativeVaultHandle
import uniffi.vetra_core.VetraException as NativeVetraException
import uniffi.vetra_core.createEmptyKdbxToPath as nativeCreateEmptyKdbx
import uniffi.vetra_core.inspectKdbxHeader as nativeInspectHeader
import uniffi.vetra_core.openKdbxFromPath as nativeOpenKdbx
import uniffi.vetra_core.openKdbxWithCompositeKeyFromPath as nativeOpenWithCompositeKey
import uniffi.vetra_core.parseOtpauthMigrationUri as nativeParseOtpauthMigrationUri
import uniffi.vetra_core.benchmarkArgon2idOneSecond as nativeBenchmarkArgon2idOneSecond
import uniffi.vetra_core.generateXmlV2Keyx as nativeGenerateXmlV2Keyx
import uniffi.vetra_core.verifyKdbxPasswordFromPath as nativeVerifyPassword

@Inject
class NativeVaultEngine : VaultEngine {

    override fun newCancelToken(): VaultCancelToken = NativeVaultCancelToken(NativeCancelToken())

    override fun benchmarkArgon2idOneSecond(
        memoryBytes: Long,
        parallelism: Int,
        targetMs: Long,
    ): Argon2BenchmarkReport = mapErrors {
        val r = nativeBenchmarkArgon2idOneSecond(
            memoryBytes = memoryBytes.coerceAtLeast(16L * 1024L * 1024L).toULong(),
            parallelism = parallelism.coerceAtLeast(1).toUInt(),
            targetMs = targetMs.coerceAtLeast(250L).toULong(),
        )
        Argon2BenchmarkReport(
            memoryBytes = r.memoryBytes.toLong(),
            parallelism = r.parallelism.toInt(),
            measuredMsPerIteration = r.measuredMsPerIteration.toLong(),
            recommendedIterations = r.recommendedIterations.toLong(),
            estimatedUnlockMs = r.estimatedUnlockMs.toLong(),
        )
    }

    override fun generateXmlV2Keyx(): ByteArray = mapErrors { nativeGenerateXmlV2Keyx() }

    override fun inspectKdbxHeader(ciphertextKdbxPath: String): KdbxHeaderInfo = mapErrors {
        val info = nativeInspectHeader(ciphertextKdbxPath)
        KdbxHeaderInfo(
            formatMajor = info.formatMajor.toInt(),
            formatMinor = info.formatMinor.toInt(),
            kdfMemoryBytes = info.kdfMemoryBytes.toLong(),
            kdfIterations = info.kdfIterations.toLong(),
            kdfParallelism = info.kdfParallelism.toInt(),
        )
    }

    override fun parseOtpauthMigrationUri(uriUtf8: ByteArray): List<MigratedOtpAccount> {
        val copy = uriUtf8.copyOf()
        return try {
            mapErrors {
                nativeParseOtpauthMigrationUri(copy).map {
                    MigratedOtpAccount(
                        issuer = it.issuer,
                        accountName = it.accountName,
                        otpauthUriUtf8 = it.otpauthUriUtf8,
                    )
                }
            }
        } finally {
            copy.fill(0)
        }
    }

    override fun createEmptyKdbxToPath(
        outputCiphertextPath: String,
        vaultName: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
    ): VaultHandle {
        val passwordCopy = passwordUtf8.copyOf()
        val keyfileCopy = keyfileBytes?.copyOf()
        return try {
            mapErrors {
                val nativeToken = requireNativeToken(cancelToken)
                val handle = nativeCreateEmptyKdbx(
                    outputCiphertextPath = outputCiphertextPath,
                    vaultName = vaultName,
                    passwordUtf8 = passwordCopy,
                    keyfileBytes = keyfileCopy,
                    kdfPreset = kdfPreset.toNative(),
                    cancelToken = nativeToken,
                )
                NativeVaultHandleAdapter(handle)
            }
        } finally {
            passwordCopy.fill(0)
            keyfileCopy?.fill(0)
        }
    }

    override fun openKdbxFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
    ): VaultHandle {
        val passwordCopy = passwordUtf8.copyOf()
        val keyfileCopy = keyfileBytes?.copyOf()
        return try {
            mapErrors {
                val nativeToken = requireNativeToken(cancelToken)
                val isLegacyKdbx3 = runCatching {
                    nativeInspectHeader(ciphertextKdbxPath).formatMajor.toInt() == 3
                }.getOrDefault(false)
                val handle = nativeOpenKdbx(
                    ciphertextKdbxPath = ciphertextKdbxPath,
                    passwordUtf8 = passwordCopy,
                    keyfileBytes = keyfileCopy,
                    cancelToken = nativeToken,
                )
                NativeVaultHandleAdapter(handle, isLegacyKdbx3)
            }
        } finally {
            passwordCopy.fill(0)
            keyfileCopy?.fill(0)
        }
    }

    override fun openKdbxWithCompositeKeyFromPath(
        ciphertextKdbxPath: String,
        rawCompositeKey: ByteArray,
        cancelToken: VaultCancelToken,
    ): VaultHandle {
        val keyCopy = rawCompositeKey.copyOf()
        return try {
            mapErrors {
                val nativeToken = requireNativeToken(cancelToken)
                val isLegacyKdbx3 = runCatching {
                    nativeInspectHeader(ciphertextKdbxPath).formatMajor.toInt() == 3
                }.getOrDefault(false)
                val handle = nativeOpenWithCompositeKey(
                    ciphertextKdbxPath = ciphertextKdbxPath,
                    rawCompositeKey = keyCopy,
                    cancelToken = nativeToken,
                )
                NativeVaultHandleAdapter(handle, isLegacyKdbx3)
            }
        } finally {
            keyCopy.fill(0)
        }
    }

    override fun verifyKdbxPasswordFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
    ): Boolean {
        val passwordCopy = passwordUtf8.copyOf()
        val keyfileCopy = keyfileBytes?.copyOf()
        return try {
            mapErrors {
                val nativeToken = requireNativeToken(cancelToken)
                nativeVerifyPassword(
                    ciphertextKdbxPath = ciphertextKdbxPath,
                    passwordUtf8 = passwordCopy,
                    keyfileBytes = keyfileCopy,
                    cancelToken = nativeToken,
                )
            }
        } finally {
            passwordCopy.fill(0)
            keyfileCopy?.fill(0)
        }
    }
}

private fun requireNativeToken(token: VaultCancelToken): NativeCancelToken {
    require(token is NativeVaultCancelToken) {
        "VaultCancelToken must be created by NativeVaultEngine.newCancelToken()"
    }
    return token.native
}

private class NativeVaultCancelToken(
    val native: NativeCancelToken,
) : VaultCancelToken {
    override fun cancel() = native.cancel()
    override fun isCancelled(): Boolean = native.isCancelled()
    override fun close() = native.close()
}

private class NativeVaultHandleAdapter(
    private val native: NativeVaultHandle,
    initialLegacyKdbx3: Boolean = false,
) : VaultHandle {
    @Volatile
    private var legacyKdbx3: Boolean = initialLegacyKdbx3

    override fun isLocked(): Boolean = native.isLocked()
    override fun isReadOnlyLegacyKdbx3(): Boolean = native.isReadOnlyLegacyKdbx3()
    override fun isLegacyKdbx3(): Boolean = legacyKdbx3 || native.isReadOnlyLegacyKdbx3()
    override fun lock() = native.lock()
    override fun dirtyRevision(): Long = native.dirtyRevision().toLong()
    override fun close() = native.close()

    override fun exportRawCompositeKeyForKeystore(): ByteArray = mapErrors {
        native.exportRawCompositeKeyForKeystore()
    }

    override fun upgradeLegacyKdbx3ToKdbx4Path(
        outputCiphertextPath: String,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    ) = mapErrors {
        native.upgradeLegacyKdbx3ToKdbx4Path(
            outputCiphertextPath = outputCiphertextPath,
            kdfPreset = kdfPreset.toNative(),
            cancelToken = requireNativeToken(cancelToken),
        )
    }

    override fun commitKdbx4UpgradeInMemory() = mapErrors {
        native.commitKdbx4UpgradeInMemory()
        legacyKdbx3 = false
    }

    override fun encodeRekeyedKdbxToPath(
        outputCiphertextPath: String,
        newPasswordUtf8: ByteArray,
        newKeyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    ) {
        val pwCopy = newPasswordUtf8.copyOf()
        val kfCopy = newKeyfileBytes?.copyOf()
        try {
            mapErrors {
                native.encodeRekeyedKdbxToPath(
                    outputCiphertextPath = outputCiphertextPath,
                    newPasswordUtf8 = pwCopy,
                    newKeyfileBytes = kfCopy,
                    kdfPreset = kdfPreset.toNative(),
                    cancelToken = requireNativeToken(cancelToken),
                )
            }
        } finally {
            pwCopy.fill(0)
            kfCopy?.fill(0)
        }
    }

    override fun commitRekeyInMemory() = mapErrors {
        native.commitRekeyInMemory()
        legacyKdbx3 = false
    }
    override fun rollbackRekeyInMemory() = native.rollbackRekeyInMemory()

    override fun listGroups(): List<GroupSummary> = mapErrors {
        native.listGroups().map { g ->
            GroupSummary(
                uuid = g.uuid,
                parentUuid = g.parentUuid,
                name = g.name,
                iconKey = g.iconKey,
                isRecycleBin = g.isRecycleBin,
                entryCount = g.entryCount.toInt(),
                enableSearching = g.enableSearching,
                enableAutoType = g.enableAutoType,
                excludeFromSecurityAudit = g.excludeFromSecurityAudit,
            )
        }
    }

    override fun createGroup(parentUuid: String?, name: String, iconKey: String?): String = mapErrors {
        native.createGroup(parentUuid, name, iconKey)
    }

    override fun updateGroup(groupUuid: String, name: String, iconKey: String?) = mapErrors {
        native.updateGroup(groupUuid, name, iconKey)
    }

    override fun updateGroupPolicy(
        groupUuid: String,
        enableSearching: Boolean,
        enableAutoType: Boolean,
        excludeFromSecurityAudit: Boolean,
    ) = mapErrors {
        native.updateGroupPolicy(groupUuid, enableSearching, enableAutoType, excludeFromSecurityAudit)
    }

    override fun moveGroup(groupUuid: String, newParentUuid: String) = mapErrors {
        native.moveGroup(groupUuid, newParentUuid)
    }

    override fun deleteGroup(groupUuid: String) = mapErrors {
        native.deleteGroup(groupUuid)
    }

    override fun listEntries(
        groupUuid: String?,
        kindFilter: EntryKind?,
        query: String?,
        includeRecycleBin: Boolean,
    ): List<EntrySummary> = mapErrors {
        native.listEntries(
            groupUuid = groupUuid,
            kindFilter = kindFilter?.toNative(),
            query = query,
            includeRecycleBin = includeRecycleBin,
        ).map(NativeEntrySummary::toDomain)
    }

    override fun matchAutofill(packageName: String?, webDomain: String?): List<EntrySummary> = mapErrors {
        native.matchAutofill(packageName, webDomain).map(NativeEntrySummary::toDomain)
    }

    override fun getEntryDetail(entryUuid: String): EntryDetail = mapErrors {
        val d = native.getEntryDetail(entryUuid)
        EntryDetail(
            summary = d.summary.toDomain(),
            username = d.username,
            notes = d.notes,
            customFields = d.customFields.map { CustomFieldMeta(it.key, it.plainValue, it.isProtected) },
            attachments = d.attachments.map { AttachmentMeta(it.name, it.sizeBytes.toLong(), it.sha256Hex) },
            historyTimestampsEpochSec = d.historyTimestampsEpochSec,
            createdAtEpochSec = d.createdAtEpochSec,
        )
    }

    override fun createEntry(draft: EntryDraft): String = withZeroizedDraft(draft) { nativeDraft ->
        mapErrors { native.createEntry(nativeDraft) }
    }

    override fun updateEntry(entryUuid: String, draft: EntryDraft) = withZeroizedDraft(draft) { nativeDraft ->
        mapErrors { native.updateEntry(entryUuid, nativeDraft) }
    }

    override fun setEntryFavorite(entryUuid: String, isFavorite: Boolean) = mapErrors {
        native.setEntryFavorite(entryUuid, isFavorite)
    }

    override fun moveEntry(entryUuid: String, targetGroupUuid: String) = mapErrors {
        native.moveEntry(entryUuid, targetGroupUuid)
    }

    override fun deleteEntry(entryUuid: String, permanent: Boolean) = mapErrors {
        native.deleteEntry(entryUuid, permanent)
    }

    override fun restoreEntry(entryUuid: String) = mapErrors { native.restoreEntry(entryUuid) }
    override fun emptyRecycleBin() = mapErrors { native.emptyRecycleBin() }

    override fun batchMoveEntries(entryUuids: List<String>, targetGroupUuid: String): Int = mapErrors {
        native.batchMoveEntries(entryUuids, targetGroupUuid).toInt()
    }

    override fun batchDeleteEntries(entryUuids: List<String>, permanent: Boolean): Int = mapErrors {
        native.batchDeleteEntries(entryUuids, permanent).toInt()
    }

    override fun batchAddTag(entryUuids: List<String>, tag: String): Int = mapErrors {
        native.batchAddTag(entryUuids, tag).toInt()
    }

    override fun listCustomIcons(): List<CustomIconMeta> = mapErrors {
        native.listCustomIcons().map {
            CustomIconMeta(uuid = it.uuid, name = it.name, sizeBytes = it.sizeBytes.toLong())
        }
    }

    override fun getCustomIconBytes(iconUuid: String): ByteArray = mapErrors {
        native.getCustomIconBytes(iconUuid)
    }

    override fun putCustomIcon(imageBytes: ByteArray, name: String?): String = mapErrors {
        native.putCustomIcon(imageBytes, name)
    }

    override fun readAttachmentToFd(entryUuid: String, name: String, targetRawFd: Int) = mapErrors {
        native.readAttachmentToFd(entryUuid, name, targetRawFd)
    }

    override fun putAttachmentFromFd(entryUuid: String, name: String, sourceRawFd: Int) = mapErrors {
        native.putAttachmentFromFd(entryUuid, name, sourceRawFd)
    }

    override fun deleteAttachment(entryUuid: String, name: String) = mapErrors {
        native.deleteAttachment(entryUuid, name)
    }

    override fun restoreHistoryVersion(entryUuid: String, timestampEpochSec: Long) = mapErrors {
        native.restoreHistoryVersion(entryUuid, timestampEpochSec)
    }

    override fun getHistoryEntryDetail(entryUuid: String, timestampEpochSec: Long): HistoryEntryDetail = mapErrors {
        val h = native.getHistoryEntryDetail(entryUuid, timestampEpochSec)
        HistoryEntryDetail(
            timestampEpochSec = h.timestampEpochSec,
            title = h.title,
            username = h.username,
            notes = h.notes,
            urls = h.urls,
            tags = h.tags,
            customFields = h.customFields.map { CustomFieldMeta(it.key, it.plainValue, it.isProtected) },
            hasPassword = h.hasPassword,
        )
    }

    override fun revealHistoryPasswordUtf8(entryUuid: String, timestampEpochSec: Long): ByteArray = mapErrors {
        native.revealHistoryPasswordUtf8(entryUuid, timestampEpochSec)
    }

    override fun auditVaultHealth(
        nowEpochSec: Long,
        oldDays: Int,
        expiringDays: Int,
    ): VaultHealthReport = mapErrors {
        val r = native.auditVaultHealth(nowEpochSec, oldDays.toUInt(), expiringDays.toUInt())
        VaultHealthReport(
            score = r.score.toInt(),
            totalLoginEntries = r.totalLoginEntries.toInt(),
            weakPasswordUuids = r.weakPasswordUuids,
            reusedPasswordGroups = r.reusedPasswordGroups,
            oldPasswordUuids = r.oldPasswordUuids,
            expiredUuids = r.expiredUuids,
            expiringSoonUuids = r.expiringSoonUuids,
            insecureHttpUuids = r.insecureHttpUuids,
            missing2faUuids = r.missing2faUuids,
            duplicateCandidateGroups = r.duplicateCandidateGroups,
        )
    }

    override fun importCsvEntries(
        csvUtf8: ByteArray,
        format: CsvImportFormat,
        targetGroupUuid: String?,
    ): CsvImportReport {
        val copy = csvUtf8.copyOf()
        return try {
            mapErrors {
                val r = native.importCsvEntries(copy, format.toNative(), targetGroupUuid)
                CsvImportReport(
                    importedCount = r.importedCount.toInt(),
                    skippedCount = r.skippedCount.toInt(),
                    createdUuids = r.createdUuids,
                )
            }
        } finally {
            copy.fill(0)
        }
    }

    override fun importBitwardenJson(jsonUtf8: ByteArray, targetGroupUuid: String?): CsvImportReport =
        importSensitiveBytes(jsonUtf8) { native.importBitwardenJson(it, targetGroupUuid) }

    override fun importOtpauthMigrationUri(uriUtf8: ByteArray, targetGroupUuid: String?): CsvImportReport =
        importSensitiveBytes(uriUtf8) { native.importOtpauthMigrationUri(it, targetGroupUuid) }

    override fun importStratumJson(jsonUtf8: ByteArray, targetGroupUuid: String?): CsvImportReport =
        importSensitiveBytes(jsonUtf8) { native.importStratumJson(it, targetGroupUuid) }

    private inline fun importSensitiveBytes(
        payload: ByteArray,
        block: (ByteArray) -> uniffi.vetra_core.CsvImportReport,
    ): CsvImportReport {
        val copy = payload.copyOf()
        return try {
            mapErrors {
                val r = block(copy)
                CsvImportReport(r.importedCount.toInt(), r.skippedCount.toInt(), r.createdUuids)
            }
        } finally {
            copy.fill(0)
        }
    }

    override fun mergeDuplicateEntries(primaryUuid: String, secondaryUuids: List<String>) = mapErrors {
        native.mergeDuplicateEntries(primaryUuid, secondaryUuids)
    }

    override fun revealSecretUtf8(
        entryUuid: String,
        fieldKey: SecretFieldKey,
        customFieldName: String?,
    ): ByteArray = mapErrors {
        native.revealSecretUtf8(entryUuid, fieldKey.toNative(), customFieldName)
    }

    override fun computeOtpBatch(
        entryUuids: List<String>,
        nowEpochSec: Long,
        steamTimeOffsetSec: Long,
    ): List<OtpCodeSnapshot> = mapErrors {
        native.computeOtpBatch(entryUuids, nowEpochSec, steamTimeOffsetSec).map {
            OtpCodeSnapshot(
                entryUuid = it.entryUuid,
                code = it.code,
                periodSec = it.periodSec.toInt(),
                remainingSec = it.remainingSec.toInt(),
            )
        }
    }

    override fun findPasskeys(rpId: String, allowCredentialIdsB64Url: List<String>): List<PasskeyMatch> = mapErrors {
        native.findPasskeys(rpId, allowCredentialIdsB64Url).map(NativePasskeyMatch::toDomain)
    }

    override fun listAllPasskeys(): List<PasskeyMatch> = mapErrors {
        native.listAllPasskeys().map(NativePasskeyMatch::toDomain)
    }

    override fun createPasskeyEntry(
        rpId: String,
        userName: String,
        userDisplayName: String,
        userHandle: ByteArray,
        clientDataHash: ByteArray,
        userVerified: Boolean,
        bindToEntryUuid: String?,
    ): PasskeyRegistrationResult = mapErrors {
        val r = native.createPasskeyEntry(
            rpId = rpId,
            userName = userName,
            userDisplayName = userDisplayName,
            userHandle = userHandle,
            clientDataHash = clientDataHash,
            userVerified = userVerified,
            bindToEntryUuid = bindToEntryUuid,
        )
        PasskeyRegistrationResult(
            entryUuid = r.entryUuid,
            credentialIdB64Url = r.credentialIdB64url,
            attestationObject = r.attestationObject,
            authenticatorData = r.authenticatorData,
            cosePublicKey = r.cosePublicKey,
        )
    }

    override fun signPasskeyAssertion(
        entryUuid: String,
        clientDataHash: ByteArray,
        userVerified: Boolean,
    ): PasskeyAssertionResult = mapErrors {
        val a = native.signPasskeyAssertion(entryUuid, clientDataHash, userVerified)
        PasskeyAssertionResult(
            authenticatorData = a.authenticatorData,
            signature = a.signature,
            userHandle = a.userHandle,
        )
    }

    override fun deletePasskey(entryUuid: String) = mapErrors { native.deletePasskey(entryUuid) }

    override fun syncPasskeyAcceptedIds(
        rpId: String,
        userHandle: ByteArray,
        acceptedCredentialIdsB64Url: List<String>,
    ): Int = mapErrors {
        native.syncPasskeyAcceptedIds(rpId, userHandle, acceptedCredentialIdsB64Url).toInt()
    }

    override fun listSteamAccounts(): List<SteamGuardMetadata> = mapErrors {
        native.listSteamAccounts().map {
            SteamGuardMetadata(
                entryUuid = it.entryUuid,
                steamId = it.steamId,
                accountName = it.accountName,
                deviceId = it.deviceId,
                hasIdentitySecret = it.hasIdentitySecret,
                hasRefreshToken = it.hasRefreshToken,
            )
        }
    }

    override fun importSteamMafile(
        payloadUtf8: ByteArray,
        passphraseUtf8: ByteArray?,
        sdaManifestJsonUtf8: ByteArray?,
        remark: String?,
    ): String {
        val payloadCopy = payloadUtf8.copyOf()
        val passCopy = passphraseUtf8?.copyOf()
        val manifestCopy = sdaManifestJsonUtf8?.copyOf()
        return try {
            mapErrors {
                native.importSteamMafile(payloadCopy, passCopy, manifestCopy, remark)
            }
        } finally {
            payloadCopy.fill(0)
            passCopy?.fill(0)
            manifestCopy?.fill(0)
        }
    }

    override fun exportSteamMafile(entryUuid: String): ByteArray = mapErrors {
        native.exportSteamMafile(entryUuid)
    }

    override fun computeSteamConfirmationHash(
        entryUuid: String,
        tag: String,
        alignedSteamTimeSec: Long,
    ): String = mapErrors {
        native.computeSteamConfirmationHash(entryUuid, tag, alignedSteamTimeSec)
    }

    override fun signSteamLoginApproval(entryUuid: String, challengePayload: ByteArray): ByteArray = mapErrors {
        native.signSteamLoginApproval(entryUuid, challengePayload)
    }

    override fun readSteamSessionTokens(entryUuid: String): SteamSessionTokens = mapErrors {
        val t = native.readSteamSessionTokens(entryUuid)
        SteamSessionTokens(
            accessTokenUtf8 = t.accessTokenUtf8,
            refreshTokenUtf8 = t.refreshTokenUtf8,
        )
    }

    override fun updateSteamSessionTokens(
        entryUuid: String,
        accessToken: SteamTokenPatch,
        refreshToken: SteamTokenPatch,
    ) {
        val atCopy = (accessToken as? SteamTokenPatch.Set)?.valueUtf8?.copyOf()
        val rtCopy = (refreshToken as? SteamTokenPatch.Set)?.valueUtf8?.copyOf()
        val nativeAt = when (accessToken) {
            SteamTokenPatch.Keep -> uniffi.vetra_core.SteamTokenPatch.Keep
            is SteamTokenPatch.Set -> uniffi.vetra_core.SteamTokenPatch.Set(atCopy!!)
            SteamTokenPatch.Clear -> uniffi.vetra_core.SteamTokenPatch.Clear
        }
        val nativeRt = when (refreshToken) {
            SteamTokenPatch.Keep -> uniffi.vetra_core.SteamTokenPatch.Keep
            is SteamTokenPatch.Set -> uniffi.vetra_core.SteamTokenPatch.Set(rtCopy!!)
            SteamTokenPatch.Clear -> uniffi.vetra_core.SteamTokenPatch.Clear
        }
        try {
            mapErrors { native.updateSteamSessionTokens(entryUuid, nativeAt, nativeRt) }
        } finally {
            atCopy?.fill(0)
            rtCopy?.fill(0)
        }
    }

    override fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken) = mapErrors {
        native.encodeKdbxToPath(outputCiphertextPath, requireNativeToken(cancelToken))
    }

    override fun verifyEncodedKdbxFile(candidateCiphertextPath: String, cancelToken: VaultCancelToken) = mapErrors {
        native.verifyEncodedKdbxFile(candidateCiphertextPath, requireNativeToken(cancelToken))
    }

    override fun mergeKdbxFromPath(
        remoteCiphertextPath: String,
        cancelToken: VaultCancelToken,
    ): MergeReport = mapErrors {
        val r = native.mergeKdbxFromPath(remoteCiphertextPath, requireNativeToken(cancelToken))
        MergeReport(
            addedEntries = r.addedEntries.toInt(),
            updatedEntries = r.updatedEntries.toInt(),
            deletedEntries = r.deletedEntries.toInt(),
            conflictedEntriesPreservedInHistory = r.conflictedEntriesPreservedInHistory.toInt(),
        )
    }
}

private inline fun <T> withZeroizedDraft(
    draft: EntryDraft,
    block: (NativeEntryDraft) -> T,
): T {
    val pwCopy = draft.passwordUtf8?.copyOf()
    val totpCopy = draft.totpUriUtf8?.copyOf()
    val protectedCopies = draft.protectedCustomFieldsUtf8.mapValues { (_, v) -> v.copyOf() }
    return try {
        val nativeDraft = NativeEntryDraft(
            groupUuid = draft.groupUuid,
            kind = draft.kind.toNative(),
            title = draft.title,
            username = draft.username,
            passwordUtf8 = pwCopy,
            totpUriUtf8 = totpCopy,
            urls = draft.urls,
            tags = draft.tags,
            notes = draft.notes,
            isFavorite = draft.isFavorite,
            iconKey = draft.iconKey,
            plainCustomFields = draft.plainCustomFields,
            protectedCustomFieldsUtf8 = protectedCopies,
            preserveUnlistedProtectedFields = draft.preserveUnlistedProtectedFields,
            expires = draft.expires,
            expiryTimeEpochSec = draft.expiryTimeEpochSec,
        )
        block(nativeDraft)
    } finally {
        pwCopy?.fill(0)
        totpCopy?.fill(0)
        protectedCopies.values.forEach { it.fill(0) }
    }
}

private inline fun <T> mapErrors(block: () -> T): T = try {
    block()
} catch (e: NativeVetraException) {
    val code = when (e) {
        is NativeVetraException.InvalidCredentials -> VaultErrorCode.InvalidCredentials
        is NativeVetraException.CorruptedKdbx -> VaultErrorCode.CorruptedKdbx
        is NativeVetraException.ReadOnlyLegacyFormat -> VaultErrorCode.ReadOnlyLegacyFormat
        is NativeVetraException.VaultLocked -> VaultErrorCode.VaultLocked
        is NativeVetraException.EntryNotFound -> VaultErrorCode.EntryNotFound
        is NativeVetraException.GroupNotFound -> VaultErrorCode.GroupNotFound
        is NativeVetraException.ConflictRevision -> VaultErrorCode.ConflictRevision
        is NativeVetraException.AttachmentTooLarge -> VaultErrorCode.AttachmentTooLarge
        is NativeVetraException.CryptoFailure -> VaultErrorCode.CryptoFailure
        is NativeVetraException.IoFailure -> VaultErrorCode.IoFailure
        is NativeVetraException.InvalidMaFile -> VaultErrorCode.InvalidMaFile
        is NativeVetraException.InvalidPasskeyPayload -> VaultErrorCode.InvalidPasskeyPayload
        is NativeVetraException.Cancelled -> VaultErrorCode.Cancelled
        is NativeVetraException.InternalFailure -> VaultErrorCode.InternalFailure
    }
    throw VaultException(code, e.message, e)
}

private fun NativeEntrySummary.toDomain(): EntrySummary = EntrySummary(
    uuid = uuid,
    groupUuid = groupUuid,
    kind = kind.toDomain(),
    title = title,
    subtitle = subtitle,
    urls = urls,
    tags = tags,
    isFavorite = isFavorite,
    hasTotp = hasTotp,
    hasPasskey = hasPasskey,
    hasAttachments = hasAttachments,
    iconKey = iconKey,
    updatedAtEpochSec = updatedAtEpochSec,
    expires = expires,
    expiryTimeEpochSec = expiryTimeEpochSec,
)

private fun NativePasskeyMatch.toDomain(): PasskeyMatch = PasskeyMatch(
    entryUuid = entryUuid,
    entryTitle = entryTitle,
    rpId = rpId,
    credentialIdB64Url = credentialIdB64url,
    userName = userName,
    userDisplayName = userDisplayName,
    userHandle = userHandle,
    createdAtEpochSec = createdAtEpochSec,
)

private fun KdfPreset.toNative(): NativeKdfPreset = when (this) {
    KdfPreset.Argon2idBalanced -> NativeKdfPreset.ARGON2ID_BALANCED
    KdfPreset.Argon2idHigh -> NativeKdfPreset.ARGON2ID_HIGH
    KdfPreset.Argon2dCompat -> NativeKdfPreset.ARGON2D_COMPAT
}

private fun EntryKind.toNative(): NativeEntryKind = when (this) {
    EntryKind.Login -> NativeEntryKind.LOGIN
    EntryKind.TotpOnly -> NativeEntryKind.TOTP_ONLY
    EntryKind.Passkey -> NativeEntryKind.PASSKEY
    EntryKind.SteamGuard -> NativeEntryKind.STEAM_GUARD
    EntryKind.BankCard -> NativeEntryKind.BANK_CARD
    EntryKind.IdentityDoc -> NativeEntryKind.IDENTITY_DOC
    EntryKind.SecureNote -> NativeEntryKind.SECURE_NOTE
}

private fun NativeEntryKind.toDomain(): EntryKind = when (this) {
    NativeEntryKind.LOGIN -> EntryKind.Login
    NativeEntryKind.TOTP_ONLY -> EntryKind.TotpOnly
    NativeEntryKind.PASSKEY -> EntryKind.Passkey
    NativeEntryKind.STEAM_GUARD -> EntryKind.SteamGuard
    NativeEntryKind.BANK_CARD -> EntryKind.BankCard
    NativeEntryKind.IDENTITY_DOC -> EntryKind.IdentityDoc
    NativeEntryKind.SECURE_NOTE -> EntryKind.SecureNote
}

private fun SecretFieldKey.toNative(): NativeSecretFieldKey = when (this) {
    SecretFieldKey.Password -> NativeSecretFieldKey.PASSWORD
    SecretFieldKey.TotpUri -> NativeSecretFieldKey.TOTP_URI
    SecretFieldKey.CardNumber -> NativeSecretFieldKey.CARD_NUMBER
    SecretFieldKey.CardCvv -> NativeSecretFieldKey.CARD_CVV
    SecretFieldKey.CustomProtected -> NativeSecretFieldKey.CUSTOM_PROTECTED
}

private fun CsvImportFormat.toNative(): NativeCsvImportFormat = when (this) {
    CsvImportFormat.Generic -> NativeCsvImportFormat.GENERIC
    CsvImportFormat.Chrome -> NativeCsvImportFormat.CHROME
    CsvImportFormat.Bitwarden -> NativeCsvImportFormat.BITWARDEN
    CsvImportFormat.OnePassword -> NativeCsvImportFormat.ONE_PASSWORD
    CsvImportFormat.KeePass -> NativeCsvImportFormat.KEE_PASS
}
