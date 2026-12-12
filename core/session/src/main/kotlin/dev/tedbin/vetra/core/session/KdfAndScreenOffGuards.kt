package dev.tedbin.vetra.core.session

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface KdfMemoryPreflightResult {
    data object Safe : KdfMemoryPreflightResult
    data class HighMemoryWarning(
        val requestedBytes: Long,
        val availableBytes: Long,
        val reason: String,
    ) : KdfMemoryPreflightResult
}

/**
 * Preflight memory guard invoked before Argon2id KDF to prevent Android LMK kills on
 * externally crafted KDBX files with excessive memory parameters.
 */
object KdfMemoryGuard {
    const val HARD_WARNING_THRESHOLD_BYTES: Long = 128L * 1024L * 1024L
    const val AVAILABLE_RAM_FRACTION_LIMIT: Double = 0.40

    fun evaluate(header: KdbxHeaderInfo, availableRamBytes: Long): KdfMemoryPreflightResult {
        val requested = header.kdfMemoryBytes
        if (requested <= 0L) return KdfMemoryPreflightResult.Safe
        val exceedsHardCap = requested > HARD_WARNING_THRESHOLD_BYTES
        val exceedsRamShare = availableRamBytes > 0L &&
            requested.toDouble() > availableRamBytes.toDouble() * AVAILABLE_RAM_FRACTION_LIMIT
        return if (exceedsHardCap || exceedsRamShare) {
            val reqMiB = requested / (1024L * 1024L)
            val availMiB = (availableRamBytes / (1024L * 1024L)).coerceAtLeast(0L)
            KdfMemoryPreflightResult.HighMemoryWarning(
                requestedBytes = requested,
                availableBytes = availableRamBytes,
                reason = "KDF requests ${reqMiB} MiB (available RAM: ${availMiB} MiB)",
            )
        } else {
            KdfMemoryPreflightResult.Safe
        }
    }

    fun evaluateForContext(context: Context, header: KdbxHeaderInfo): KdfMemoryPreflightResult {
        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        val avail = if (am != null) {
            am.getMemoryInfo(memInfo)
            memInfo.availMem
        } else {
            0L
        }
        return evaluate(header, avail)
    }
}

/**
 * Dynamically registered `ACTION_SCREEN_OFF` receiver that uses `goAsync()` with an explicit
 * 8-second timeout guard to drain any in-flight foreground write-through (`localWriteMutex`)
 * and deterministically lock the vault without ever risking Android's 10-second broadcast ANR.
 */
class ScreenOffLockReceiver(
    private val onScreenOffDrainAndLock: suspend () -> Unit,
    private val timeoutMs: Long = SCREEN_OFF_DRAIN_TIMEOUT_MS,
) : BroadcastReceiver() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_SCREEN_OFF) return
        val pendingResult = goAsync()
        scope.launch {
            try {
                withTimeoutOrNull(timeoutMs) {
                    onScreenOffDrainAndLock()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    fun close() {
        scope.cancel()
    }

    companion object {
        const val SCREEN_OFF_DRAIN_TIMEOUT_MS: Long = 8_000L

        fun register(context: Context, receiver: ScreenOffLockReceiver) {
            context.registerReceiver(
                receiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                Context.RECEIVER_NOT_EXPORTED,
            )
        }
    }
}
