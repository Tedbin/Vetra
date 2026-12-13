package dev.tedbin.vetra.feature.vault

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import dev.tedbin.vetra.core.model.AttachmentMeta
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class VaultM4FixTest {

    @Test
    fun toggleMarkdownTaskLineTogglesCheckedStateSafely() {
        val src = "# Todo\n- [ ] Buy milk\n- [x] Backup vault"
        val checked = toggleMarkdownTaskLine(src, lineIndex = 1, checked = true)
        assertEquals("# Todo\n- [x] Buy milk\n- [x] Backup vault", checked)

        val unchecked = toggleMarkdownTaskLine(checked, lineIndex = 2, checked = false)
        assertEquals("# Todo\n- [x] Buy milk\n- [ ] Backup vault", unchecked)

        assertEquals(src, toggleMarkdownTaskLine(src, lineIndex = 0, checked = true))
        assertEquals(src, toggleMarkdownTaskLine(src, lineIndex = 99, checked = true))
    }

    @Test
    fun computeId1CropRectAndDownsampledSizeRespectAspectAndBounds() {
        val landscape = computeId1CropRect(srcWidth = 2000, srcHeight = 1000, zoom = 1f)
        val ratio = landscape.width.toFloat() / landscape.height.toFloat()
        assertTrue(abs(ratio - ID1_CARD_ASPECT_RATIO) < 0.01f)
        assertTrue(landscape.left >= 0 && landscape.left + landscape.width <= 2000)

        val portrait = computeId1CropRect(srcWidth = 1000, srcHeight = 2000, zoom = 2f, panXFraction = 1f, panYFraction = -1f)
        assertTrue(portrait.left >= 0 && portrait.left + portrait.width <= 1000)
        assertTrue(portrait.top >= 0 && portrait.top + portrait.height <= 2000)

        assertEquals(CardOutputSize(1200, 757), computeDownsampledSize(2400, 1514))
        assertEquals(CardOutputSize(800, 504), computeDownsampledSize(800, 504))
    }

    @Test
    fun entryDetailPresenterPersistsMarkdownTaskToggleAndCardPhoto() = runTest {
        val fakeHandle = M4FixFakeVaultHandle()
        val events = MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 8)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var persistCount = 0
        val storedAttachments = LinkedHashMap<String, ByteArray>()

        moleculeFlow(RecompositionMode.Immediate) {
            EntryDetailPresenter(
                entryUuid = "e1",
                handle = fakeHandle,
                events = events,
                onPersistMutation = { persistCount += 1 },
                enableTicker = false,
                ioDispatcher = dispatcher,
                onWriteAttachmentBytes = { _, _, name, bytes ->
                    storedAttachments[name] = bytes
                    fakeHandle.attachments += AttachmentMeta(name, bytes.size.toLong(), "deadbeef")
                },
                onReadAttachmentBytes = { _, _, name -> storedAttachments[name] },
            )
        }.test {
            var latest = awaitItem()
            while (latest.isLoading) latest = awaitItem()
            assertEquals("- [ ] Step 1\n- [x] Step 2", latest.detail?.notes)

            events.emit(EntryDetailEvent.ToggleMarkdownTask(lineIndex = 0, checked = true))
            latest = awaitItem()
            while (latest.isBusy || latest.detail?.notes?.startsWith("- [x] Step 1") != true) {
                latest = awaitItem()
            }
            assertEquals("- [x] Step 1\n- [x] Step 2", fakeHandle.currentNotes)
            assertEquals(1, persistCount)

            val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x42, 0xFF.toByte(), 0xD9.toByte())
            events.emit(EntryDetailEvent.SaveCardPhoto(fakeJpeg))
            latest = awaitItem()
            while (latest.isBusy || latest.cardPhotoBytes == null) {
                latest = awaitItem()
            }
            assertArrayEquals(fakeJpeg, latest.cardPhotoBytes)
            assertArrayEquals(fakeJpeg, storedAttachments[CARD_FRONT_PHOTO_ATTACHMENT])
            assertEquals(2, persistCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun entryDetailPresenterBlocksTaskToggleAndCardPhotoWhenReadOnly() = runTest {
        val fakeHandle = M4FixFakeVaultHandle(readOnly = true)
        val events = MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 8)
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var writeCalled = false

        moleculeFlow(RecompositionMode.Immediate) {
            EntryDetailPresenter(
                entryUuid = "e1",
                handle = fakeHandle,
                events = events,
                enableTicker = false,
                ioDispatcher = dispatcher,
                onWriteAttachmentBytes = { _, _, _, _ -> writeCalled = true },
                onReadAttachmentBytes = { _, _, _ -> null },
            )
        }.test {
            var latest = awaitItem()
            while (latest.isLoading) latest = awaitItem()

            events.emit(EntryDetailEvent.ToggleMarkdownTask(lineIndex = 0, checked = true))
            events.emit(EntryDetailEvent.SaveCardPhoto(byteArrayOf(1, 2, 3)))
            testScheduler.advanceUntilIdle()
            assertEquals("- [ ] Step 1\n- [x] Step 2", fakeHandle.currentNotes)
            assertTrue(!writeCalled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private class M4FixFakeVaultHandle(
        private val readOnly: Boolean = false,
    ) : VaultHandle by FakeVaultHandle("m4-fix") {
        var currentNotes = "- [ ] Step 1\n- [x] Step 2"
        val attachments = mutableListOf<AttachmentMeta>()

        override fun isReadOnlyLegacyKdbx3(): Boolean = readOnly
        override fun listGroups(): List<GroupSummary> = listOf(
            GroupSummary("g1", null, "Root", null, false, 1),
        )
        override fun getEntryDetail(entryUuid: String): EntryDetail = EntryDetail(
            summary = EntrySummary(
                uuid = entryUuid,
                groupUuid = "g1",
                kind = EntryKind.SecureNote,
                title = "Checklist",
                subtitle = "",
                urls = emptyList(),
                tags = emptyList(),
                isFavorite = false,
                hasTotp = false,
                hasPasskey = false,
                hasAttachments = attachments.isNotEmpty(),
                iconKey = null,
                updatedAtEpochSec = 1_700_000_000L,
            ),
            username = "",
            notes = currentNotes,
            customFields = listOf(CustomFieldMeta("VETRA_NOTE_FORMAT", "markdown", isProtected = false)),
            attachments = attachments.toList(),
            historyTimestampsEpochSec = emptyList(),
            createdAtEpochSec = 1_700_000_000L,
        )
        override fun updateEntry(entryUuid: String, draft: EntryDraft) {
            currentNotes = draft.notes
        }
    }
}
