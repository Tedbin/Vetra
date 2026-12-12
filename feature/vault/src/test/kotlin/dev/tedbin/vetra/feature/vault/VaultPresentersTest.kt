package dev.tedbin.vetra.feature.vault

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import dev.tedbin.vetra.core.model.AttachmentMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPresentersTest {

    @Test
    fun vaultListPresenterSearchesAndLoadsOtps() = runTest {
        val handle = InMemoryFeatureVaultHandle()
        val events = MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 8)

        moleculeFlow(RecompositionMode.Immediate) {
            VaultListPresenter(
                handle = handle,
                events = events,
                initialNowEpochSec = 1_700_000_000L,
                ioDispatcher = Dispatchers.Unconfined,
                enableTicker = false,
            )
        }.test {
            var state = awaitItem()
            while (state.entries.isEmpty() || state.otpByEntryUuid.isEmpty()) {
                state = awaitItem()
            }
            assertEquals(2, state.entries.size)
            assertEquals("123456", state.otpByEntryUuid["e-1"]?.code)

            events.tryEmit(VaultListEvent.SearchQueryChanged("zsyh"))
            while (state.entries.size != 1) {
                state = awaitItem()
            }
            assertEquals("招商银行", state.entries.single().title)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun vaultListPresenterExcludesRecycleBinEntriesByDefault() = runTest {
        val handle = InMemoryFeatureVaultHandle().apply {
            groups.add(GroupSummary("g-bin", null, "Recycle Bin", null, true, 1))
            items.add(
                EntrySummary(
                    uuid = "e-trashed",
                    groupUuid = "g-bin",
                    title = "Old Deleted Account",
                    subtitle = "old@example.com",
                    kind = EntryKind.Login,
                    iconKey = null,
                    hasTotp = false,
                    hasPasskey = false,
                    hasAttachments = false,
                    isFavorite = false,
                    tags = emptyList(),
                    urls = emptyList(),
                    updatedAtEpochSec = 1_699_000_000L,
                ),
            )
        }
        val events = MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 8)
        moleculeFlow(RecompositionMode.Immediate) {
            VaultListPresenter(
                handle = handle,
                events = events,
                initialNowEpochSec = 1_700_000_000L,
                ioDispatcher = Dispatchers.Unconfined,
                enableTicker = false,
            )
        }.test {
            var state = awaitItem()
            while (state.entries.isEmpty()) {
                state = awaitItem()
            }
            assertTrue(state.entries.none { it.uuid == "e-trashed" })

            events.tryEmit(VaultListEvent.SelectGroup("g-bin"))
            while (state.entries.none { it.uuid == "e-trashed" }) {
                state = awaitItem()
            }
            assertEquals(listOf("e-trashed"), state.entries.map { it.uuid })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun vaultListPresenterManagesGroupsFavoritesAndRecycleBin() = runTest {
        val handle = InMemoryFeatureVaultHandle()
        val events = MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 16)
        var persistedCount = 0

        moleculeFlow(RecompositionMode.Immediate) {
            VaultListPresenter(
                handle = handle,
                events = events,
                onPersistMutation = { persistedCount += 1 },
                initialNowEpochSec = 1_700_000_000L,
                ioDispatcher = Dispatchers.Unconfined,
                enableTicker = false,
            )
        }.test {
            var state = awaitItem()
            while (state.groups.isEmpty()) {
                state = awaitItem()
            }
            assertEquals(2, state.groups.size)

            events.tryEmit(VaultListEvent.CreateGroup(parentUuid = null, name = "Finance"))
            while (state.groups.none { it.name == "Finance" }) {
                state = awaitItem()
            }
            val financeGroup = state.groups.first { it.name == "Finance" }
            assertEquals(1, persistedCount)

            events.tryEmit(VaultListEvent.ToggleFavorite("e-2"))
            while (state.entries.first { it.uuid == "e-2" }.isFavorite.not()) {
                state = awaitItem()
            }
            assertEquals(2, persistedCount)
            assertEquals(1, handle.setFavoriteCalls)
            assertEquals(0, handle.updateEntryCalls)

            events.tryEmit(VaultListEvent.DeleteGroup(financeGroup.uuid))
            while (state.groups.any { it.uuid == financeGroup.uuid }) {
                state = awaitItem()
            }
            assertEquals(3, persistedCount)

            events.tryEmit(VaultListEvent.EmptyRecycleBin)
            while (persistedCount < 4) {
                state = awaitItem()
            }
            assertTrue(handle.emptiedRecycleBin)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun entryDetailPresenterRevealsHidesMovesDeletesAttachmentAndDeletesEntry() = runTest {
        val handle = InMemoryFeatureVaultHandle()
        val events = MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 16)
        var persistedCount = 0

        moleculeFlow(RecompositionMode.Immediate) {
            EntryDetailPresenter(
                entryUuid = "e-1",
                handle = handle,
                events = events,
                onPersistMutation = { persistedCount += 1 },
                initialNowEpochSec = 1_700_000_000L,
                ioDispatcher = Dispatchers.Unconfined,
                enableTicker = false,
            )
        }.test {
            var state = awaitItem()
            while (state.detail == null) {
                state = awaitItem()
            }
            assertNull(state.revealedPassword)
            assertEquals(1, state.detail!!.attachments.size)

            events.tryEmit(EntryDetailEvent.ToggleRevealPassword)
            while (state.revealedPassword == null) {
                state = awaitItem()
            }
            assertEquals("s3cr3t!", state.revealedPassword)

            events.tryEmit(EntryDetailEvent.HideSecrets)
            while (state.revealedPassword != null) {
                state = awaitItem()
            }

            events.tryEmit(EntryDetailEvent.DeleteAttachment("recovery.txt"))
            while (state.detail!!.attachments.isNotEmpty()) {
                state = awaitItem()
            }
            assertEquals(1, persistedCount)

            events.tryEmit(EntryDetailEvent.ToggleFavorite)
            while (state.detail!!.summary.isFavorite) {
                state = awaitItem()
            }
            assertFalse(state.detail!!.summary.isFavorite)
            assertEquals(2, persistedCount)
            assertEquals(1, handle.setFavoriteCalls)
            assertEquals(0, handle.updateEntryCalls)

            events.tryEmit(EntryDetailEvent.MoveToGroup("g-work"))
            while (state.detail!!.summary.groupUuid != "g-work") {
                state = awaitItem()
            }
            assertEquals(3, persistedCount)

            events.tryEmit(EntryDetailEvent.DeleteEntry(permanent = false))
            while (!state.isDeleted) {
                state = awaitItem()
            }
            assertEquals(4, persistedCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun entryEditPresenterSavesAndZeroizesInputBuffers() = runTest {
        val handle = InMemoryFeatureVaultHandle()
        val events = MutableSharedFlow<EntryEditEvent>(extraBufferCapacity = 4)
        var persisted = 0

        moleculeFlow(RecompositionMode.Immediate) {
            EntryEditPresenter(
                handle = handle,
                events = events,
                onPersistMutation = { persisted += 1 },
            )
        }.test {
            var state = awaitItem()
            val pwChars = "my-pass".toCharArray()
            events.tryEmit(
                EntryEditEvent.Save(
                    existingEntryUuid = null,
                    groupUuid = "g-root",
                    kind = EntryKind.Login,
                    title = "GitHub",
                    username = "tedbin",
                    passwordChars = pwChars,
                    totpUriChars = null,
                    urls = listOf("https://github.com"),
                    tags = listOf("dev"),
                    notes = "",
                    isFavorite = true,
                ),
            )
            while (state.savedEntryUuid == null) {
                state = awaitItem()
            }
            assertNotNull(state.savedEntryUuid)
            assertEquals(1, persisted)
            assertTrue("Input password chars must be zeroed", pwChars.all { it == '\u0000' })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun entryEditPresenterPreservesUnlistedProtectedFieldsAndZeroizesCustomSecrets() = runTest {
        val handle = InMemoryFeatureVaultHandle()
        val events = MutableSharedFlow<EntryEditEvent>(extraBufferCapacity = 8)
        val secretPin = "987654".toCharArray()
        moleculeFlow(RecompositionMode.Immediate) {
            EntryEditPresenter(
                handle = handle,
                events = events,
                ioDispatcher = Dispatchers.Unconfined,
            )
        }.test {
            awaitItem()
            events.tryEmit(
                EntryEditEvent.Save(
                    existingEntryUuid = "e-1",
                    groupUuid = "g-root",
                    kind = EntryKind.Login,
                    title = "招商银行 (Updated)",
                    username = "alice",
                    passwordChars = null,
                    totpUriChars = null,
                    urls = listOf("https://cmbchina.com"),
                    tags = emptyList(),
                    notes = "",
                    isFavorite = true,
                    protectedCustomFieldsChars = mapOf("PIN" to secretPin),
                    preserveUnlistedProtectedFields = true,
                ),
            )
            var state = awaitItem()
            while (state.savedEntryUuid == null) {
                state = awaitItem()
            }
            assertEquals("e-1", state.savedEntryUuid)
            assertEquals(true, handle.lastUpdatedDraft?.preserveUnlistedProtectedFields)
            assertTrue(secretPin.all { it == '\u0000' })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun vaultListPresenterQuickCopyAndBatchOperations() = runTest {
        val handle = InMemoryFeatureVaultHandle()
        val events = MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 16)
        var persisted = 0
        var copiedLabel: String? = null
        var copiedSecret: String? = null

        moleculeFlow(RecompositionMode.Immediate) {
            VaultListPresenter(
                handle = handle,
                events = events,
                onPersistMutation = { persisted += 1 },
                initialNowEpochSec = 1_700_000_000L,
                ioDispatcher = Dispatchers.Unconfined,
                enableTicker = false,
            )
        }.test {
            var state = awaitItem()
            while (state.entries.size < 2) {
                state = awaitItem()
            }

            events.tryEmit(
                VaultListEvent.QuickCopyPassword(
                    entryUuid = "e-1",
                    entryTitle = "招商银行",
                    onSecretReady = { label, secret ->
                        copiedLabel = label
                        copiedSecret = secret
                    },
                ),
            )
            // QuickCopyPassword intentionally does not emit secret state; with Unconfined it completes immediately.
            assertEquals("招商银行", copiedLabel)
            assertEquals("s3cr3t!", copiedSecret)

            events.tryEmit(VaultListEvent.BatchMoveEntries(listOf("e-1", "e-2"), "g-work"))
            while (persisted < 1) {
                state = awaitItem()
            }
            assertTrue(handle.items.all { it.groupUuid == "g-work" })

            events.tryEmit(VaultListEvent.BatchAddTag(listOf("e-1"), "banking"))
            while (persisted < 2) {
                state = awaitItem()
            }
            assertEquals(listOf("e-1" to "banking"), handle.batchTagged)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun entryDetailPresenterProtectedFieldRevealAndHideSecrets() = runTest {
        val handle = InMemoryFeatureVaultHandle()
        val events = MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 16)

        moleculeFlow(RecompositionMode.Immediate) {
            EntryDetailPresenter(
                entryUuid = "e-1",
                handle = handle,
                events = events,
                initialNowEpochSec = 1_700_000_000L,
                ioDispatcher = Dispatchers.Unconfined,
                enableTicker = false,
            )
        }.test {
            var state = awaitItem()
            while (state.detail == null) {
                state = awaitItem()
            }
            assertTrue(state.revealedProtectedFields.isEmpty())

            events.tryEmit(EntryDetailEvent.ToggleRevealProtectedField("CardCvv"))
            while ("CardCvv" !in state.revealedProtectedFields) {
                state = awaitItem()
            }
            assertEquals("s3cr3t!", state.revealedProtectedFields["CardCvv"])

            events.tryEmit(EntryDetailEvent.HideSecrets)
            while (state.revealedProtectedFields.isNotEmpty()) {
                state = awaitItem()
            }
            assertTrue(state.revealedProtectedFields.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }
}


private class InMemoryFeatureVaultHandle : VaultHandle by FakeVaultHandle("test") {
    var emptiedRecycleBin = false
    val groups = mutableListOf(
        GroupSummary("g-root", null, "Root", null, false, 2),
        GroupSummary("g-work", null, "Work", null, false, 0),
    )
    private val attachmentsByEntry = mutableMapOf(
        "e-1" to mutableListOf(AttachmentMeta(name = "recovery.txt", sizeBytes = 42, sha256Hex = "0".repeat(64))),
    )
    val items = mutableListOf(
        EntrySummary(
            uuid = "e-1",
            groupUuid = "g-root",
            kind = EntryKind.Login,
            title = "招商银行",
            subtitle = "alice",
            urls = listOf("https://cmbchina.com"),
            tags = emptyList(),
            isFavorite = true,
            hasTotp = true,
            hasPasskey = false,
            hasAttachments = true,
            iconKey = null,
            updatedAtEpochSec = 1_700_000_000L,
        ),
        EntrySummary(
            uuid = "e-2",
            groupUuid = "g-root",
            kind = EntryKind.Login,
            title = "GitHub",
            subtitle = "dev",
            urls = listOf("https://github.com"),
            tags = emptyList(),
            isFavorite = false,
            hasTotp = false,
            hasPasskey = true,
            hasAttachments = false,
            iconKey = null,
            updatedAtEpochSec = 1_700_000_001L,
        ),
    )

    override fun listGroups(): List<GroupSummary> = groups.toList()

    override fun createGroup(parentUuid: String?, name: String, iconKey: String?): String {
        val uuid = "g-${groups.size + 1}"
        groups.add(GroupSummary(uuid, parentUuid, name, null, false, 0))
        return uuid
    }

    override fun deleteGroup(groupUuid: String) {
        groups.removeAll { it.uuid == groupUuid }
    }

    override fun emptyRecycleBin() {
        emptiedRecycleBin = true
    }

    override fun moveEntry(entryUuid: String, targetGroupUuid: String) {
        val idx = items.indexOfFirst { it.uuid == entryUuid }
        if (idx >= 0) {
            items[idx] = items[idx].copy(groupUuid = targetGroupUuid)
        }
    }

    override fun batchMoveEntries(entryUuids: List<String>, targetGroupUuid: String): Int {
        entryUuids.forEach { moveEntry(it, targetGroupUuid) }
        return entryUuids.size
    }

    override fun batchDeleteEntries(entryUuids: List<String>, permanent: Boolean): Int {
        entryUuids.forEach { deleteEntry(it, permanent) }
        return entryUuids.size
    }

    val batchTagged = mutableListOf<Pair<String, String>>()
    override fun batchAddTag(entryUuids: List<String>, tag: String): Int {
        entryUuids.forEach { batchTagged.add(it to tag) }
        return entryUuids.size
    }
    var setFavoriteCalls = 0
    var updateEntryCalls = 0
    var lastUpdatedDraft: EntryDraft? = null

    override fun setEntryFavorite(entryUuid: String, isFavorite: Boolean) {
        setFavoriteCalls += 1
        val idx = items.indexOfFirst { it.uuid == entryUuid }
        if (idx >= 0) {
            items[idx] = items[idx].copy(isFavorite = isFavorite)
        }
    }

    override fun updateEntry(entryUuid: String, draft: EntryDraft) {
        updateEntryCalls += 1
        lastUpdatedDraft = draft
        val idx = items.indexOfFirst { it.uuid == entryUuid }
        if (idx >= 0) {
            items[idx] = items[idx].copy(
                groupUuid = draft.groupUuid,
                title = draft.title,
                isFavorite = draft.isFavorite,
            )
        }
    }

    override fun deleteAttachment(entryUuid: String, name: String) {
        attachmentsByEntry[entryUuid]?.removeAll { it.name == name }
    }

    override fun listEntries(
        groupUuid: String?,
        kindFilter: EntryKind?,
        query: String?,
        includeRecycleBin: Boolean,
    ): List<EntrySummary> {
        val recycleUuids = groups.filter { it.isRecycleBin }.map { it.uuid }.toSet()
        val base = if (!query.isNullOrBlank()) {
            if (query.equals("zsyh", ignoreCase = true)) listOf(items.first()) else items.filter {
                it.title.contains(query, ignoreCase = true)
            }
        } else {
            items
        }
        return base.filter {
            (includeRecycleBin || groupUuid != null || it.groupUuid !in recycleUuids) &&
                (groupUuid == null || it.groupUuid == groupUuid) &&
                (kindFilter == null || it.kind == kindFilter)
        }
    }

    override fun getEntryDetail(entryUuid: String): EntryDetail {
        val summary = items.first { it.uuid == entryUuid }
        return EntryDetail(
            summary = summary,
            username = summary.subtitle,
            notes = "",
            customFields = emptyList(),
            attachments = attachmentsByEntry[entryUuid].orEmpty().toList(),
            historyTimestampsEpochSec = listOf(1_699_999_000L),
            createdAtEpochSec = 1_699_000_000L,
        )
    }

    override fun revealSecretUtf8(entryUuid: String, fieldKey: SecretFieldKey, customFieldName: String?): ByteArray =
        "s3cr3t!".encodeToByteArray()

    override fun computeOtpBatch(entryUuids: List<String>, nowEpochSec: Long, steamTimeOffsetSec: Long): List<OtpCodeSnapshot> =
        entryUuids.map { OtpCodeSnapshot(it, "123456", 30, 15) }

    override fun createEntry(draft: EntryDraft): String = "e-new-${items.size + 1}"
    override fun deleteEntry(entryUuid: String, permanent: Boolean) {
        items.removeAll { it.uuid == entryUuid }
    }
}
