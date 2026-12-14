package dev.tedbin.vetra.core.session

import android.security.keystore.KeyProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException

class Phase3SessionSecurityTest {

    @Test
    fun mapsKeyInfoSecurityLevelToDynamicHardwareBadgeLabels() {
        val strongBox = BiometricCompositeKeyStore.mapKeyInfoSecurityLevel(KeyProperties.SECURITY_LEVEL_STRONGBOX)
        val tee = BiometricCompositeKeyStore.mapKeyInfoSecurityLevel(KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT)
        val software = BiometricCompositeKeyStore.mapKeyInfoSecurityLevel(KeyProperties.SECURITY_LEVEL_SOFTWARE)

        assertEquals(HardwareKeystoreTier.STRONG_BOX, strongBox)
        assertEquals(HardwareKeystoreTier.TEE, tee)
        assertEquals(HardwareKeystoreTier.UNAVAILABLE, software)

        val strongBoxLabel = BiometricCompositeKeyStore.hardwareProtectionBadgeLabel(strongBox)
        val teeLabel = BiometricCompositeKeyStore.hardwareProtectionBadgeLabel(tee)
        assertEquals("STRONG BOX", strongBoxLabel)
        assertEquals("TEE HARDWARE", teeLabel)
        assertNull(BiometricCompositeKeyStore.hardwareProtectionBadgeLabel(software))
        // Ensure no hardcoded CJK strings leak in core/session badge labels
        assertTrue(listOfNotNull(strongBoxLabel, teeLabel).all { label -> label.all { it.code < 128 } })
    }

    @Test
    fun diagnosesKeyfilePermissionExpiryAndMissingFile() {
        assertEquals(
            KeyfileRecoveryReason.PERMISSION_EXPIRED,
            BiometricCompositeKeyStore.diagnoseKeyfileError(SecurityException("Permission Denial reading SAF keyx")),
        )
        assertEquals(
            KeyfileRecoveryReason.FILE_MOVED_OR_MISSING,
            BiometricCompositeKeyStore.diagnoseKeyfileError(FileNotFoundException("ENOENT keyfile.keyx")),
        )
        assertEquals(
            KeyfileRecoveryReason.NONE,
            BiometricCompositeKeyStore.diagnoseKeyfileError(IllegalStateException("Wrong password")),
        )
    }

    @Test
    fun temporaryScreenshotAllowanceExpiresAndAutoRestoresProtection() {
        var nowMs = 10_000L
        val allowance = TemporaryScreenshotAllowance(clockMs = { nowMs })
        assertFalse(allowance.isAllowedNow())
        assertTrue(WindowPrivacyGuard.shouldProtectScreen(true, allowance.isAllowedNow()))

        allowance.allowTemporarily(durationMs = 30_000L)
        assertTrue(allowance.isAllowedNow())
        assertFalse(WindowPrivacyGuard.shouldProtectScreen(true, allowance.isAllowedNow()))
        assertEquals(30_000L, allowance.remainingMs())

        nowMs += 30_001L
        assertFalse(allowance.isAllowedNow())
        assertTrue(WindowPrivacyGuard.shouldProtectScreen(true, allowance.isAllowedNow()))

        allowance.allowTemporarily(durationMs = 60_000L)
        assertTrue(allowance.isAllowedNow())
        allowance.revoke()
        assertFalse(allowance.isAllowedNow())
        assertEquals(0L, allowance.remainingMs())
    }

    @Test
    fun foregroundClipboardComparisonClearsOnlyMatchingSecretOrUnreadableClip() {
        val hash = SensitiveClipboardManager.sha256Hex("MySecretPass!123")
        assertTrue(SensitiveClipboardManager.shouldClearForegroundClipboard(hash, "MySecretPass!123"))
        assertFalse(SensitiveClipboardManager.shouldClearForegroundClipboard(hash, "OtherUserText"))
        assertTrue(SensitiveClipboardManager.shouldClearForegroundClipboard(hash, null))
        assertFalse(SensitiveClipboardManager.shouldClearForegroundClipboard(null, "MySecretPass!123"))
    }
}
