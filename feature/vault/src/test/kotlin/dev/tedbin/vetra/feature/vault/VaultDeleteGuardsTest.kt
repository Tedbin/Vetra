package dev.tedbin.vetra.feature.vault

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VaultDeleteGuardsTest {

    @Test
    fun batchDeleteRejectsMissingOrWrongPasswordAndZeroizesBuffer() = runTest {
        val handle = DeleteGuardFakeVaultHandle()
        val events = MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 8)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var verifiedCalls = 0

        moleculeFlow(RecompositionMode.Immediate) {
            VaultListPresenter(
                handle = handle,
                events = events,
                onVerifyMasterPassword = { pwBytes ->
                    verifiedCalls += 1
                    pwBytes.decodeToString() == "correct-pw"
                },
                enableTicker = false,
                ioDispatcher = dispatcher,
            )
        }.test {
            var state = awaitItem()
            while (state.entries.size < 2) state = awaitItem()
            assertTrue(state.requiresBatchDeletePassword)

            events.tryEmit(VaultListEvent.BatchDeleteEntries(listOf("e1", "e2"), permanent = false, masterPasswordChars = null))
            do { state = awaitItem() } while (state.batchDeleteAuthError == null)
            assertEquals(BatchDeleteAuthErrorReason.PASSWORD_REQUIRED, state.batchDeleteAuthError)
            assertEquals(0, verifiedCalls)
            assertEquals(2, handle.activeIds().size)

            val wrongChars = "wrong-pw".toCharArray()
            events.tryEmit(VaultListEvent.BatchDeleteEntries(listOf("e1", "e2"), permanent = false, masterPasswordChars = wrongChars))
            do { state = awaitItem() } while (state.batchDeleteAuthError != BatchDeleteAuthErrorReason.INVALID_PASSWORD)
            assertEquals(1, verifiedCalls)
            assertTrue(wrongChars.all { it == '\u0000' })
            assertEquals(2, handle.activeIds().size)

            val rightChars = "correct-pw".toCharArray()
            events.tryEmit(VaultListEvent.BatchDeleteEntries(listOf("e1", "e2"), permanent = false, masterPasswordChars = rightChars))
            do { state = awaitItem() } while (state.batchDeleteCompletedToken == 0)
            assertEquals(2, verifiedCalls)
            assertTrue(rightChars.all { it == '\u0000' })
            assertNull(state.batchDeleteAuthError)
            assertEquals(0, handle.activeIds().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun batchDeleteReportsPartialProgressWithoutClearingOnRefresh() = runTest {
        val handle = DeleteGuardFakeVaultHandle(failDeleteOnUuid = "e2")
        val events = MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 8)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)

        moleculeFlow(RecompositionMode.Immediate) {
            VaultListPresenter(
                handle = handle,
                events = events,
                onVerifyMasterPassword = { true },
                enableTicker = false,
                ioDispatcher = dispatcher,
            )
        }.test {
            var state = awaitItem()
            while (state.entries.size < 2) state = awaitItem()

            val pw = "pw".toCharArray()
            events.tryEmit(VaultListEvent.BatchDeleteEntries(listOf("e1", "e2"), permanent = true, masterPasswordChars = pw))
            do { state = awaitItem() } while (state.batchDeletePartialProgress == null)
            val progress = state.batchDeletePartialProgress!!
            assertEquals(1, progress.processed)
            assertEquals(2, progress.total)
            assertEquals(0, state.batchDeleteCompletedToken)
            assertTrue(pw.all { it == '\u0000' })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun swipeTrashSetsPendingUndoAndRestoreRecoversEntry() = runTest {
        val handle = DeleteGuardFakeVaultHandle()
        val events = MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 8)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)

        moleculeFlow(RecompositionMode.Immediate) {
            VaultListPresenter(
                handle = handle,
                events = events,
                enableTicker = false,
                ioDispatcher = dispatcher,
            )
        }.test {
            var state = awaitItem()
            while (state.entries.size < 2) state = awaitItem()

            events.tryEmit(VaultListEvent.SwipeTrashEntry("e1", "Alpha"))
            do { state = awaitItem() } while (state.pendingUndoTrash == null)
            assertEquals("e1", state.pendingUndoTrash?.entryUuid)
            assertEquals(1, handle.activeIds().size)

            events.tryEmit(VaultListEvent.RestoreEntry("e1"))
            do { state = awaitItem() } while (state.pendingUndoTrash != null || state.entries.size < 2)
            assertEquals(2, handle.activeIds().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun singlePermanentDeleteBypassesBatchPasswordVerifier() = runTest {
        val handle = DeleteGuardFakeVaultHandle()
        handle.deleteEntry("e1", permanent = false)
        val events = MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 8)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var verifierCalled = false

        moleculeFlow(RecompositionMode.Immediate) {
            VaultListPresenter(
                handle = handle,
                events = events,
                onVerifyMasterPassword = {
                    verifierCalled = true
                    false
                },
                enableTicker = false,
                ioDispatcher = dispatcher,
            )
        }.test {
            awaitItem()
            events.tryEmit(VaultListEvent.PermanentDeleteEntry("e1"))
            var state = awaitItem()
            while (handle.hasEntry("e1")) state = awaitItem()
            assertFalse(verifierCalled)
            assertFalse(handle.hasEntry("e1"))
            assertNull(state.batchDeleteAuthError)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun detailTrashWithUndoSupportsRestoreAndConfirmLeave() = runTest {
        val handle = DeleteGuardFakeVaultHandle()
        val events = MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 8)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)

        moleculeFlow(RecompositionMode.Immediate) {
            EntryDetailPresenter(
                entryUuid = "e1",
                handle = handle,
                events = events,
                enableTicker = false,
                ioDispatcher = dispatcher,
            )
        }.test {
            var state = awaitItem()
            while (state.detail == null) state = awaitItem()

            events.tryEmit(EntryDetailEvent.TrashWithUndo)
            do { state = awaitItem() } while (!state.pendingUndoTrash)
            assertFalse(state.isDeleted)
            assertTrue(handle.isTrashed("e1"))

            events.tryEmit(EntryDetailEvent.RestoreFromRecycleBin)
            do { state = awaitItem() } while (state.pendingUndoTrash)
            assertFalse(state.isDeleted)
            assertFalse(handle.isTrashed("e1"))

            events.tryEmit(EntryDetailEvent.TrashWithUndo)
            do { state = awaitItem() } while (!state.pendingUndoTrash)
            events.tryEmit(EntryDetailEvent.ConfirmTrashLeave)
            do { state = awaitItem() } while (!state.isDeleted)
            assertFalse(state.pendingUndoTrash)
            assertNotNull(state.detail)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

private class DeleteGuardFakeVaultHandle(
    private val failDeleteOnUuid: String? = null,
) : VaultHandle by FakeVaultHandle("delete-guard") {
    private val groups = listOf(
        GroupSummary(uuid = "root", parentUuid = null, name = "Root", iconKey = null, isRecycleBin = false, entryCount = 2),
        GroupSummary(uuid = "bin", parentUuid = "root", name = "Recycle Bin", iconKey = null, isRecycleBin = true, entryCount = 0),
    )
    private val entries = linkedMapOf(
        "e1" to EntrySummary("e1", "root", EntryKind.Login, "Alpha", "alice", listOf("https://a.test"), emptyList(), false, false, false, false, null, 1L),
        "e2" to EntrySummary("e2", "root", EntryKind.Login, "Beta", "bob", listOf("https://b.test"), emptyList(), false, false, false, false, null, 1L),
    )

    fun activeIds(): List<String> = entries.values.filter { it.groupUuid != "bin" }.map { it.uuid }
    fun hasEntry(uuid: String): Boolean = entries.containsKey(uuid)
    fun isTrashed(uuid: String): Boolean = entries[uuid]?.groupUuid == "bin"

    override fun listGroups(): List<GroupSummary> = groups

    override fun listEntries(
        groupUuid: String?,
        kindFilter: EntryKind?,
        query: String?,
        includeRecycleBin: Boolean,
    ): List<EntrySummary> = entries.values.filter { includeRecycleBin || it.groupUuid != "bin" }

    override fun getEntryDetail(entryUuid: String): EntryDetail {
        val summary = entries.getValue(entryUuid)
        return EntryDetail(
            summary = summary,
            username = summary.subtitle,
            notes = "",
            customFields = emptyList(),
            attachments = emptyList(),
            historyTimestampsEpochSec = emptyList(),
            createdAtEpochSec = 1L,
        )
    }

    override fun deleteEntry(entryUuid: String, permanent: Boolean) {
        if (entryUuid == failDeleteOnUuid) error("Simulated delete failure for $entryUuid")
        if (permanent) {
            entries.remove(entryUuid)
        } else {
            val cur = entries.getValue(entryUuid)
            entries[entryUuid] = cur.copy(groupUuid = "bin")
        }
    }

    override fun restoreEntry(entryUuid: String) {
        val cur = entries.getValue(entryUuid)
        entries[entryUuid] = cur.copy(groupUuid = "root")
    }

    override fun emptyRecycleBin() {
        entries.entries.removeIf { it.value.groupUuid == "bin" }
    }

    override fun batchDeleteEntries(entryUuids: List<String>, permanent: Boolean): Int {
        entryUuids.forEach { deleteEntry(it, permanent) }
        return entryUuids.size
    }
}
