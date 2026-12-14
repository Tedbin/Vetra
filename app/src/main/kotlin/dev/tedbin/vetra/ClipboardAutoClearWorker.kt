package dev.tedbin.vetra

import android.content.ClipboardManager
import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Background [WorkManager] worker that unconditionally invokes [ClipboardManager.clearPrimaryClip]
 * after the configured delay once the app leaves foreground (where Android blocks reading
 * clipboard content for comparison). Survives Doze and process death.
 */
class ClipboardAutoClearWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        clearUnconditionally(applicationContext)
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME: String = "vetra_clipboard_auto_clear"

        fun schedule(context: Context, delayMs: Long) {
            val safeDelay = delayMs.coerceAtLeast(1_000L)
            val request = OneTimeWorkRequestBuilder<ClipboardAutoClearWorker>()
                .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }

        fun clearUnconditionally(context: Context): Boolean = runCatching {
            val cm = context.applicationContext.getSystemService(ClipboardManager::class.java)
                ?: return@runCatching false
            cm.clearPrimaryClip()
            true
        }.getOrDefault(false)
    }
}
