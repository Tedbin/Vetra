package dev.tedbin.vetra.core.vaultapi

import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import dev.tedbin.vetra.core.model.KdfPreset

interface VaultCancelToken : AutoCloseable {
    fun cancel()
    fun isCancelled(): Boolean
    override fun close() = Unit
}

interface VaultHandle : AutoCloseable {
    fun isLocked(): Boolean
    fun isReadOnlyLegacyKdbx3(): Boolean
    fun lock()
    fun dirtyRevision(): Long
    fun listGroups(): List<GroupSummary>
    fun listEntries(
        groupUuid: String? = null,
        kindFilter: EntryKind? = null,
        query: String? = null,
    ): List<EntrySummary>
    fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken)
    fun verifyEncodedKdbxFile(candidateCiphertextPath: String, cancelToken: VaultCancelToken)
    override fun close() = Unit
}

interface VaultEngine {
    fun newCancelToken(): VaultCancelToken

    fun inspectKdbxHeader(ciphertextKdbxPath: String): KdbxHeaderInfo

    fun createEmptyKdbxToPath(
        outputCiphertextPath: String,
        vaultName: String,
        passwordUtf8: ByteArray,
        keyfileBytes: ByteArray? = null,
        kdfPreset: KdfPreset = KdfPreset.Argon2idBalanced,
        cancelToken: VaultCancelToken = newCancelToken(),
    ): VaultHandle

    fun openKdbxFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        keyfileBytes: ByteArray? = null,
        cancelToken: VaultCancelToken = newCancelToken(),
    ): VaultHandle
}
