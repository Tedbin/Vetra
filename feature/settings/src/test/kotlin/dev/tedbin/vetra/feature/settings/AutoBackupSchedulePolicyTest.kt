package dev.tedbin.vetra.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupSchedulePolicyTest {

    @Test
    fun disabledPolicyReturnsNullWorkerConfigAndNextRun() {
        val policy = AutoBackupSchedulePolicy(cadence = AutoBackupCadence.OFF)
        assertFalse(policy.isEnabled)
        assertNull(policy.toWorkerConfig("vault-main"))
        assertNull(policy.nextBackupEpochMs(1_775_000_000_000L))
    }

    @Test
    fun enabledPolicyClampsRetentionAndBuildsScheduledWorkerConfig() {
        val policy = AutoBackupSchedulePolicy(
            cadence = AutoBackupCadence.DAILY,
            maxRetainedCount = 99,
            requireCharging = false,
        )
        assertTrue(policy.isEnabled)
        val config = requireNotNull(policy.toWorkerConfig("vault-main"))
        assertEquals("vault-main", config.vaultId)
        assertEquals(24L, config.intervalHours)
        assertEquals(AutoBackupSchedulePolicy.MAX_RETENTION_COUNT, config.maxRetainedBackups)
        assertFalse(config.requireCharging)

        val baseMs = 1_775_000_000_000L
        assertEquals(baseMs + 24L * 3_600_000L, policy.nextBackupEpochMs(baseMs))
    }
}
