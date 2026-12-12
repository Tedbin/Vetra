package dev.tedbin.vetra.feature.vault

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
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
            VaultListPresenter(handle = handle, events = events, initialNowEpochSec = 1_700_000_000L, ioDispatcher = Dispatchers.Unconfined)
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
    fun entryDetailPresenterRevealsHidesAndDeletes() = runTest {
        val handle = InMemoryFeatureVaultHandle()
        val events = MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 8)
        var persistedCount = 0

        moleculeFlow(RecompositionMode.Immediate) {
            EntryDetailPresenter(
                entryUuid = "e-1",
                handle = handle,
                events = events,
                onPersistMutation = { persistedCount += 1 },
                initialNowEpochSec = 1_700_000_000L,
                ioDispatcher = Dispatchers.Unconfined,
            )
        }.test {
            var state = awaitItem()
            while (state.detail == null) {
                state = awaitItem()
            }
            assertNull(state.revealedPassword)

            events.tryEmit(EntryDetailEvent.ToggleRevealPassword)
            while (state.revealedPassword == null) {
                state = awaitItem()
            }
            assertEquals("s3cr3t!", state.revealedPassword)

            events.tryEmit(EntryDetailEvent.HideSecrets)
            while (state.revealedPassword != null) {
                state = awaitItem()
            }

            events.tryEmit(EntryDetailEvent.DeleteEntry(permanent = false))
            while (!state.isDeleted) {
                state = awaitItem()
            }
            assertEquals(1, persistedCount)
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
}

private class InMemoryFeatureVaultHandle : VaultHandle by FakeVaultHandle("test") {
    private val items = mutableListOf(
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
            hasAttachments = false,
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

    override fun listGroups(): List<GroupSummary> =
        listOf(GroupSummary("g-root", null, "Root", null, false, items.size))

    override fun listEntries(groupUuid: String?, kindFilter: EntryKind?, query: String?): List<EntrySummary> {
        val base = if (!query.isNullOrBlank()) {
            if (query.equals("zsyh", ignoreCase = true)) listOf(items.first()) else items.filter {
                it.title.contains(query, ignoreCase = true)
            }
        } else {
            items
        }
        return base.filter {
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
            attachments = emptyList(),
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
