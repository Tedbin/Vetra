package dev.tedbin.vetra.feature.vault

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.MergeReport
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
import dev.tedbin.vetra.core.session.UnlockedVaultGraph
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.vaultapi.VaultCancelToken
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VaultProbePresenterTest {

    @Test
    fun `molecule presenter runs full probe with error roundtrips on pure JVM without native so`() = runTest {
        val events = MutableSharedFlow<VaultProbeEvent>(extraBufferCapacity = 1)
        val fakeEngine = FakeJvmVaultEngine()
        val writeCoordinator = WriteCoordinator()
        val sessionController = VaultSessionController(
            unlockedGraphFactory = object : UnlockedVaultGraph.Factory {
                override fun create(vaultHandle: VaultHandle): UnlockedVaultGraph =
                    object : UnlockedVaultGraph {
                        override val vaultHandle: VaultHandle = vaultHandle
                    }
            },
            writeCoordinator = writeCoordinator,
        )
        val testDispatcher = StandardTestDispatcher(testScheduler)

        moleculeFlow(RecompositionMode.Immediate) {
            VaultProbePresenter(
                engine = fakeEngine,
                writeCoordinator = writeCoordinator,
                sessionController = sessionController,
                events = events,
                kdfDispatcher = testDispatcher,
            )
        }.test {
            val initial = awaitItem()
            assertEquals("Idle", initial.status)

            val tempDir = File(System.getProperty("java.io.tmpdir") ?: "/tmp")
            events.emit(VaultProbeEvent.RunProbe(tempDir))

            var latest = awaitItem()
            if (latest.status.startsWith("Running")) {
                latest = awaitItem()
            }

            assertEquals("M0 FFI Probe Passed", latest.status)
            assertEquals(1, latest.groupCount)
            assertEquals(4, latest.headerInfo?.formatMajor)
            assertTrue(latest.invalidCredentialsVerified)
            assertTrue(latest.lockedVerified)
            assertNull(sessionController.session.value)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `probe detaches UI session and locks handle if exception occurs after attach`() = runTest {
        val events = MutableSharedFlow<VaultProbeEvent>(extraBufferCapacity = 1)
        val fakeEngine = FakeJvmVaultEngine(failHeaderInspect = true)
        val writeCoordinator = WriteCoordinator()
        val sessionController = VaultSessionController(
            unlockedGraphFactory = object : UnlockedVaultGraph.Factory {
                override fun create(vaultHandle: VaultHandle): UnlockedVaultGraph =
                    object : UnlockedVaultGraph {
                        override val vaultHandle: VaultHandle = vaultHandle
                    }
            },
            writeCoordinator = writeCoordinator,
        )
        val testDispatcher = StandardTestDispatcher(testScheduler)

        moleculeFlow(RecompositionMode.Immediate) {
            VaultProbePresenter(
                engine = fakeEngine,
                writeCoordinator = writeCoordinator,
                sessionController = sessionController,
                events = events,
                kdfDispatcher = testDispatcher,
            )
        }.test {
            awaitItem() // Idle
            val tempDir = File(System.getProperty("java.io.tmpdir") ?: "/tmp")
            events.emit(VaultProbeEvent.RunProbe(tempDir))

            var latest = awaitItem()
            if (latest.status.startsWith("Running")) {
                latest = awaitItem()
            }

            assertEquals(VaultErrorCode.CorruptedKdbx, latest.errorCode)
            assertNull(sessionController.session.value)
            val created = requireNotNull(fakeEngine.lastCreatedHandle)
            assertTrue(created.isLocked())
            assertTrue(created.closed)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

private class FakeJvmVaultEngine(
    private val failHeaderInspect: Boolean = false,
) : VaultEngine {
    var lastCreatedHandle: FakeVaultHandle? = null

    override fun newCancelToken(): VaultCancelToken = object : VaultCancelToken {
        private var cancelled = false
        override fun cancel() {
            cancelled = true
        }
        override fun isCancelled(): Boolean = cancelled
    }

    override fun inspectKdbxHeader(ciphertextKdbxPath: String): KdbxHeaderInfo {
        if (failHeaderInspect) {
            throw VaultException(VaultErrorCode.CorruptedKdbx, "simulated failure")
        }
        return KdbxHeaderInfo(
            formatMajor = 4,
            formatMinor = 1,
            kdfMemoryBytes = 32L * 1024 * 1024,
            kdfIterations = 3,
            kdfParallelism = 2,
        )
    }

    override fun createEmptyKdbxToPath(
        outputCiphertextPath: String,
        vaultName: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
    ): VaultHandle = FakeVaultHandle(vaultName).also { lastCreatedHandle = it }

    override fun openKdbxFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
    ): VaultHandle {
        if (passwordUtf8.decodeToString().startsWith("wrong")) {
            throw VaultException(VaultErrorCode.InvalidCredentials)
        }
        return FakeVaultHandle("Reopened")
    }

    override fun openKdbxWithCompositeKeyFromPath(
        ciphertextKdbxPath: String,
        rawCompositeKey: ByteArray,
        cancelToken: VaultCancelToken,
    ): VaultHandle = FakeVaultHandle("BiometricReopened")

    override fun verifyKdbxPasswordFromPath(
        ciphertextKdbxPath: String,
        passwordUtf8: ByteArray,
        cancelToken: VaultCancelToken,
        keyfileBytes: ByteArray?,
    ): Boolean = !passwordUtf8.decodeToString().startsWith("wrong")
}

internal open class FakeVaultHandle(private val name: String) : VaultHandle {
    private var locked = false
    var closed = false

    override fun isLocked(): Boolean = locked
    override fun isReadOnlyLegacyKdbx3(): Boolean = false
    override fun lock() {
        locked = true
    }
    override fun dirtyRevision(): Long = 0L
    override fun close() {
        closed = true
    }
    override fun exportRawCompositeKeyForKeystore(): ByteArray = ByteArray(32)
    override fun upgradeLegacyKdbx3ToKdbx4Path(
        outputCiphertextPath: String,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    ) = Unit
    override fun commitKdbx4UpgradeInMemory() = Unit
    override fun encodeRekeyedKdbxToPath(
        outputCiphertextPath: String,
        newPasswordUtf8: ByteArray,
        newKeyfileBytes: ByteArray?,
        kdfPreset: KdfPreset,
        cancelToken: VaultCancelToken,
    ) = Unit
    override fun commitRekeyInMemory() = Unit
    override fun rollbackRekeyInMemory() = Unit

    override fun listGroups(): List<GroupSummary> {
        if (locked) throw VaultException(VaultErrorCode.VaultLocked)
        return listOf(
            GroupSummary(
                uuid = "00000000-0000-0000-0000-000000000001",
                parentUuid = null,
                name = name,
                iconKey = null,
                isRecycleBin = false,
                entryCount = 0,
            ),
        )
    }

    override fun createGroup(parentUuid: String?, name: String, iconKey: String?): String = "group-1"
    override fun deleteGroup(groupUuid: String) = Unit

    override fun listEntries(
        groupUuid: String?,
        kindFilter: EntryKind?,
        query: String?,
        includeRecycleBin: Boolean,
    ): List<EntrySummary> = emptyList()
    override fun matchAutofill(packageName: String?, webDomain: String?): List<EntrySummary> = emptyList()
    override fun getEntryDetail(entryUuid: String): EntryDetail =
        throw UnsupportedOperationException("Not used in fake")
    override fun createEntry(draft: EntryDraft): String = "entry-1"
    override fun updateEntry(entryUuid: String, draft: EntryDraft) = Unit
    override fun moveEntry(entryUuid: String, targetGroupUuid: String) = Unit
    override fun deleteEntry(entryUuid: String, permanent: Boolean) = Unit
    override fun restoreEntry(entryUuid: String) = Unit
    override fun emptyRecycleBin() = Unit
    override fun readAttachmentToFd(entryUuid: String, name: String, targetRawFd: Int) = Unit
    override fun putAttachmentFromFd(entryUuid: String, name: String, sourceRawFd: Int) = Unit
    override fun deleteAttachment(entryUuid: String, name: String) = Unit
    override fun restoreHistoryVersion(entryUuid: String, timestampEpochSec: Long) = Unit
    override fun revealSecretUtf8(
        entryUuid: String,
        fieldKey: SecretFieldKey,
        customFieldName: String?,
    ): ByteArray = ByteArray(0)
    override fun computeOtpBatch(
        entryUuids: List<String>,
        nowEpochSec: Long,
        steamTimeOffsetSec: Long,
    ): List<OtpCodeSnapshot> = emptyList()
    override fun findPasskeys(rpId: String, allowCredentialIdsB64Url: List<String>): List<PasskeyMatch> = emptyList()
    override fun createPasskeyEntry(
        rpId: String,
        userName: String,
        userDisplayName: String,
        userHandle: ByteArray,
        clientDataHash: ByteArray,
        userVerified: Boolean,
        bindToEntryUuid: String?,
    ): PasskeyRegistrationResult = throw UnsupportedOperationException("Not used in fake")
    override fun signPasskeyAssertion(
        entryUuid: String,
        clientDataHash: ByteArray,
        userVerified: Boolean,
    ): PasskeyAssertionResult = throw UnsupportedOperationException("Not used in fake")
    override fun deletePasskey(entryUuid: String) = Unit
    override fun syncPasskeyAcceptedIds(
        rpId: String,
        userHandle: ByteArray,
        acceptedCredentialIdsB64Url: List<String>,
    ): Int = 0
    override fun listSteamAccounts(): List<SteamGuardMetadata> = emptyList()
    override fun importSteamMafile(
        payloadUtf8: ByteArray,
        passphraseUtf8: ByteArray?,
        sdaManifestJsonUtf8: ByteArray?,
        remark: String?,
    ): String = "steam-1"
    override fun exportSteamMafile(entryUuid: String): ByteArray = ByteArray(0)
    override fun computeSteamConfirmationHash(
        entryUuid: String,
        tag: String,
        alignedSteamTimeSec: Long,
    ): String = ""
    override fun signSteamLoginApproval(entryUuid: String, challengePayload: ByteArray): ByteArray = ByteArray(0)
    override fun readSteamSessionTokens(entryUuid: String): SteamSessionTokens =
        SteamSessionTokens(null, null)
    override fun updateSteamSessionTokens(
        entryUuid: String,
        accessToken: SteamTokenPatch,
        refreshToken: SteamTokenPatch,
    ) = Unit

    override fun encodeKdbxToPath(outputCiphertextPath: String, cancelToken: VaultCancelToken) = Unit
    override fun verifyEncodedKdbxFile(candidateCiphertextPath: String, cancelToken: VaultCancelToken) = Unit
    override fun mergeKdbxFromPath(remoteCiphertextPath: String, cancelToken: VaultCancelToken): MergeReport =
        MergeReport(0, 0, 0, 0)
}
