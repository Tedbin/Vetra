package dev.tedbin.vetra.feature.settings

import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsAndWalRecoveryTest {

    @Test
    fun sanitizedDiagnosticLogScrubsSecretsAndEnforces512KiBCap() {
        val log = SanitizedDiagnosticLog(maxBytes = 512, clockEpochMs = { 1_700_000_000_000L })
        log.record(
            DiagnosticCategory.SECURITY,
            "Failed otpauth://totp/Example:alice?secret=JBSWY3DPEHPK3PXP and password=MySecret123 steamLoginSecure=765611||tok123",
        )
        val exported = log.exportText()
        assertFalse(exported.contains("JBSWY3DPEHPK3PXP"))
        assertFalse(exported.contains("MySecret123"))
        assertFalse(exported.contains("tok123"))
        assertTrue(exported.contains("[REDACTED]"))

        repeat(40) { i ->
            log.record(DiagnosticCategory.SAF_WAL, "WAL event #$i completed safely")
        }
        assertTrue("Ring buffer must never exceed maxBytes", log.currentSizeBytes() <= 512)
    }

    @Test
    fun formatDiagnosticByteSizeProducesReadableUnits() {
        assertEquals("0 B", formatDiagnosticByteSize(-10))
        assertEquals("0 B", formatDiagnosticByteSize(0))
        assertEquals("512 B", formatDiagnosticByteSize(512))
        assertEquals("1 KB", formatDiagnosticByteSize(1024))
        assertEquals("1.5 KB", formatDiagnosticByteSize(1536))
        assertEquals("512 KB", formatDiagnosticByteSize(DIAGNOSTIC_LOG_CAPACITY_BYTES))
        assertEquals("1.5 MB", formatDiagnosticByteSize(1_572_864))
        assertEquals("1.5 KB / 512 KB", formatDiagnosticSizeSummary(1536))
        assertEquals("0 B / 512 KB", formatDiagnosticSizeSummary(0))
    }
}
