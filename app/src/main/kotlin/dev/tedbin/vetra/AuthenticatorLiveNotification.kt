package dev.tedbin.vetra

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.session.SensitiveClipboardManager

data class LiveOtpNotificationPayload(
    val entryId: String,
    val title: String,
    val accountSubtitle: String,
    val code: String,
    val remainingSeconds: Int,
    val periodSeconds: Int,
)

data class LiveNotificationProgress(
    val max: Int,
    val progress: Int,
    val isExpiringSoon: Boolean,
)

/**
 * Pure progress calculation for ongoing & Android 16 live OTP notifications.
 */
fun buildLiveNotificationProgress(
    remainingSeconds: Int,
    periodSeconds: Int,
    warningThresholdSeconds: Int = 5,
): LiveNotificationProgress {
    val safeMax = periodSeconds.coerceAtLeast(1)
    val safeProgress = remainingSeconds.coerceIn(0, safeMax)
    return LiveNotificationProgress(
        max = safeMax,
        progress = safeProgress,
        isExpiringSoon = safeProgress in 1..warningThresholdSeconds,
    )
}

/**
 * Controller for persistent 2FA notification bar & Android 16 Live Update promotion.
 * Enforces strict POST_NOTIFICATIONS runtime checks and degrades smoothly on API < 36.
 */
object AuthenticatorLiveNotificationController {
    const val CHANNEL_ID = "vetra_live_otp"
    const val NOTIFICATION_ID = 50301
    const val ACTION_COPY_OTP = "dev.tedbin.vetra.action.COPY_LIVE_OTP"
    const val EXTRA_OTP_CODE = "extra_otp_code"

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun showOrUpdate(
        context: Context,
        payload: LiveOtpNotificationPayload,
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannel(context)

        val progressState = buildLiveNotificationProgress(
            remainingSeconds = payload.remainingSeconds,
            periodSeconds = payload.periodSeconds,
        )
        val formattedCode = formatOtpCode(payload.code)
        val contentTitle = if (payload.accountSubtitle.isNotBlank()) {
            "${payload.title} · ${payload.accountSubtitle}"
        } else {
            payload.title
        }
        val contentText = context.getString(
            R.string.authenticator_live_notification_text,
            formattedCode,
            progressState.progress,
        )
        val copyPendingIntent = buildCopyPendingIntent(context, payload.code)

        val notification = if (Build.VERSION.SDK_INT >= 36) {
            buildAndroid16LiveNotification(
                context = context,
                contentTitle = contentTitle,
                contentText = contentText,
                formattedCode = formattedCode,
                progressState = progressState,
                copyPendingIntent = copyPendingIntent,
            ) ?: buildCompatOngoingNotification(
                context = context,
                contentTitle = contentTitle,
                contentText = contentText,
                progressState = progressState,
                copyPendingIntent = copyPendingIntent,
            )
        } else {
            buildCompatOngoingNotification(
                context = context,
                contentTitle = contentTitle,
                contentText = contentText,
                progressState = progressState,
                copyPendingIntent = copyPendingIntent,
            )
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun dismiss(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.authenticator_live_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.authenticator_live_notification_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildCopyPendingIntent(context: Context, rawCode: String): PendingIntent {
        val intent = Intent(context, LiveOtpCopyReceiver::class.java).apply {
            action = ACTION_COPY_OTP
            setPackage(context.packageName)
            putExtra(EXTRA_OTP_CODE, rawCode)
        }
        return PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildCompatOngoingNotification(
        context: Context,
        contentTitle: String,
        contentText: String,
        progressState: LiveNotificationProgress,
        copyPendingIntent: PendingIntent,
    ): Notification = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
        .setContentTitle(contentTitle)
        .setContentText(contentText)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setProgress(progressState.max, progressState.progress, false)
        .addAction(
            android.R.drawable.ic_menu_set_as,
            context.getString(R.string.authenticator_copy_code),
            copyPendingIntent,
        )
        .build()

    /**
     * Reflection-gated Android 16 (API 36+) ProgressStyle / Live Update promotion builder.
     * Returns null if any API 36 symbol is unavailable so the caller smoothly falls back.
     */
    private fun buildAndroid16LiveNotification(
        context: Context,
        contentTitle: String,
        contentText: String,
        formattedCode: String,
        progressState: LiveNotificationProgress,
        copyPendingIntent: PendingIntent,
    ): Notification? = runCatching {
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(
                Notification.Action.Builder(
                    null,
                    context.getString(R.string.authenticator_copy_code),
                    copyPendingIntent,
                ).build(),
            )

        val progressStyleClass = Class.forName("android.app.Notification\$ProgressStyle")
        val progressStyle = progressStyleClass.getDeclaredConstructor().newInstance()
        progressStyleClass
            .getMethod("setProgress", Int::class.javaPrimitiveType)
            .invoke(progressStyle, progressState.progress)
        progressStyleClass
            .getMethod("setStyledByProgress", Boolean::class.javaPrimitiveType)
            .invoke(progressStyle, true)

        builder.setStyle(progressStyle as Notification.Style)

        runCatching {
            Notification.Builder::class.java
                .getMethod("setShortCriticalText", CharSequence::class.java)
                .invoke(builder, formattedCode)
        }
        runCatching {
            Notification.Builder::class.java
                .getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
                .invoke(builder, true)
        }

        builder.build()
    }.getOrNull()
}

/**
 * Receives notification-bar "Copy" action broadcasts and copies the OTP code
 * via [SensitiveClipboardManager] with EXTRA_IS_SENSITIVE and automatic timed clearing.
 */
class LiveOtpCopyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != AuthenticatorLiveNotificationController.ACTION_COPY_OTP) return
        val code = intent.getStringExtra(AuthenticatorLiveNotificationController.EXTRA_OTP_CODE)
            ?.trim()
            .orEmpty()
        if (code.isBlank()) return
        val appContext = context.applicationContext
        val delayMs = (appContext as? VetraApplication)
            ?.vaultController
            ?.prefsStore
            ?.read()
            ?.clipboardClearDelaySec
            ?.times(1000L)
            ?: SensitiveClipboardManager.DEFAULT_CLEAR_DELAY_MS
        clipboardManagerFor(appContext).copySensitive(
            label = "2FA",
            secret = code,
            overrideDelayMs = delayMs,
        )
    }

    companion object {
        @Volatile
        private var sharedClipboardManager: SensitiveClipboardManager? = null

        private fun clipboardManagerFor(appContext: Context): SensitiveClipboardManager =
            sharedClipboardManager ?: synchronized(this) {
                sharedClipboardManager ?: SensitiveClipboardManager(appContext).also {
                    sharedClipboardManager = it
                }
            }
    }
}
