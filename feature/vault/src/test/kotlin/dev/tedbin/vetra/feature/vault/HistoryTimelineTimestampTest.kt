package dev.tedbin.vetra.feature.vault

import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryTimelineTimestampTest {

    // 2026-06-15T12:00:00Z
    private val epochSec2026 = 1_781_524_800L

    @Test
    fun normalizeHistoryTimelineEpochSecHandlesSecMillisAndKdbx4Baseline() {
        assertEquals(0L, normalizeHistoryTimelineEpochSec(0L))
        assertEquals(0L, normalizeHistoryTimelineEpochSec(-500L))
        assertEquals(epochSec2026, normalizeHistoryTimelineEpochSec(epochSec2026))
        assertEquals(epochSec2026, normalizeHistoryTimelineEpochSec(epochSec2026 * 1_000L))
        assertEquals(epochSec2026, normalizeHistoryTimelineEpochSec(epochSec2026 + 62_135_596_800L))
    }

    @Test
    fun formatHistoryTimelineTimestampRendersFull2026YearUnambiguously() {
        val utc = TimeZone.getTimeZone("UTC")
        assertEquals("2026-06-15 12:00", formatHistoryTimelineTimestamp(epochSec2026, Locale.US, utc))
        assertEquals("2026-06-15 12:00", formatHistoryTimelineTimestamp(epochSec2026 * 1_000L, Locale.US, utc))
        assertEquals(
            "2026-06-15 12:00",
            formatHistoryTimelineTimestamp(epochSec2026 + 62_135_596_800L, Locale.US, utc),
        )
        assertEquals("-", formatHistoryTimelineTimestamp(0L, Locale.US, utc))
    }

    @Test
    fun orderHistoryTimelineTimestampsSortsNewestFirstPreservingRawValues() {
        val olderSec = 1_770_000_000L
        val newerMs = epochSec2026 * 1_000L
        val middleKdbx = 1_775_000_000L + 62_135_596_800L

        val ordered = orderHistoryTimelineTimestamps(listOf(olderSec, middleKdbx, newerMs))
        assertEquals(listOf(newerMs, middleKdbx, olderSec), ordered)
    }
}
