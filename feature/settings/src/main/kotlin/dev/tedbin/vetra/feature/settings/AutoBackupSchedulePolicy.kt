package dev.tedbin.vetra.feature.settings

import dev.tedbin.vetra.core.storagesaf.ScheduledVaultBackupConfig

/**
 * Supported local encrypted auto-backup cadences.
 */
enum class AutoBackupCadence(val intervalHours: Long?, val intervalDays: Int) {
    OFF(null, 1),
    DAILY(24L, 1),
    EVERY_3_DAYS(72L, 3),
    WEEKLY(168L, 7),
}

/**
 * User-configurable policy for local encrypted rolling KDBX backups.
 */
data class AutoBackupSchedulePolicy(
    val cadence: AutoBackupCadence = AutoBackupCadence.OFF,
    val maxRetainedCount: Int = DEFAULT_RETENTION_COUNT,
    val requireCharging: Boolean = true,
) {
    val isEnabled: Boolean
        get() = cadence != AutoBackupCadence.OFF && cadence.intervalHours != null

    val intervalDays: Int
        get() = cadence.intervalDays

    fun normalized(): AutoBackupSchedulePolicy = copy(
        maxRetainedCount = maxRetainedCount.coerceIn(MIN_RETENTION_COUNT, MAX_RETENTION_COUNT),
    )

    fun toWorkerConfig(vaultId: String): ScheduledVaultBackupConfig? {
        val hours = cadence.intervalHours ?: return null
        val safe = normalized()
        return ScheduledVaultBackupConfig(
            vaultId = vaultId,
            intervalHours = hours,
            maxRetainedBackups = safe.maxRetainedCount,
            requireCharging = safe.requireCharging,
        )
    }

    fun nextBackupEpochMs(lastBackupEpochMs: Long?): Long? {
        val hours = cadence.intervalHours ?: return null
        val base = lastBackupEpochMs ?: return null
        return base + hours * 3_600_000L
    }

    companion object {
        const val MIN_RETENTION_COUNT = 1
        const val DEFAULT_RETENTION_COUNT = 7
        const val MAX_RETENTION_COUNT = 30
        val RETENTION_PRESETS = listOf(3, 7, 14)

        fun fromStored(
            enabled: Boolean,
            intervalDays: Int,
            maxRetainedCount: Int = DEFAULT_RETENTION_COUNT,
            requireCharging: Boolean = true,
        ): AutoBackupSchedulePolicy {
            val cadence = if (!enabled) {
                AutoBackupCadence.OFF
            } else {
                when {
                    intervalDays >= 7 -> AutoBackupCadence.WEEKLY
                    intervalDays >= 3 -> AutoBackupCadence.EVERY_3_DAYS
                    else -> AutoBackupCadence.DAILY
                }
            }
            return AutoBackupSchedulePolicy(
                cadence = cadence,
                maxRetainedCount = maxRetainedCount,
                requireCharging = requireCharging,
            ).normalized()
        }
    }
}
