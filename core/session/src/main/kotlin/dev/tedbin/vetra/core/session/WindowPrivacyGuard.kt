package dev.tedbin.vetra.core.session

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.View
import android.view.WindowManager

/**
 * Activity-level bridge allowing settings/diagnostics screens to trigger a time-bounded
 * temporary screenshot exemption without coupling directly to `MainActivity`.
 */
interface TemporaryScreenshotHost {
    fun allowTemporaryScreenshot(durationMs: Long = TemporaryScreenshotAllowance.DEFAULT_DURATION_MS)
    fun temporaryScreenshotRemainingMs(): Long
}

fun Context.findTemporaryScreenshotHost(): TemporaryScreenshotHost? {
    var current: Context? = this
    while (current != null) {
        if (current is TemporaryScreenshotHost) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

/**
 * Snapshot of active anti-surveillance window protections applied across API 31–37.
 */
data class WindowPrivacySnapshot(
    val flagSecureActive: Boolean,
    val hideOverlayWindowsApplied: Boolean,
    val recentsScreenshotDisabled: Boolean,
    val accessibilityDataSensitiveApplied: Boolean,
    val contentSensitivityApplied: Boolean,
)

/**
 * Time-bounded temporary screenshot allowance so users can capture a screenshot when needed
 * while guaranteeing automatic restoration of [WindowManager.LayoutParams.FLAG_SECURE].
 */
class TemporaryScreenshotAllowance(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    @Volatile
    private var allowedUntilEpochMs: Long = 0L

    @Synchronized
    fun allowTemporarily(durationMs: Long = DEFAULT_DURATION_MS): Long {
        val safeDuration = durationMs.coerceAtLeast(1_000L)
        allowedUntilEpochMs = clockMs() + safeDuration
        return allowedUntilEpochMs
    }

    @Synchronized
    fun isAllowedNow(): Boolean = allowedUntilEpochMs > clockMs()

    @Synchronized
    fun remainingMs(): Long = (allowedUntilEpochMs - clockMs()).coerceAtLeast(0L)

    @Synchronized
    fun revoke() {
        allowedUntilEpochMs = 0L
    }

    companion object {
        const val DEFAULT_DURATION_MS: Long = 60_000L
    }
}

/**
 * Layered Android 12–17 (API 31–37) anti-surveillance & anti-tapjacking guard:
 * - Default `FLAG_SECURE` with temporary screenshot exemption support
 * - API 31+: `Window.setHideOverlayWindows(true)` (anti-tapjacking)
 * - API 33+: `Activity.setRecentsScreenshotEnabled(false)`
 * - API 34+: `View.setAccessibilityDataSensitive(ACCESSIBILITY_DATA_SENSITIVE_YES)`
 * - API 35–37+: `View.setContentSensitivity(CONTENT_SENSITIVITY_SENSITIVE)` (including Android 17 Content Capture)
 */
object WindowPrivacyGuard {

    fun shouldProtectScreen(
        screenCaptureProtectionEnabled: Boolean,
        temporaryScreenshotAllowed: Boolean,
    ): Boolean = screenCaptureProtectionEnabled && !temporaryScreenshotAllowed

    fun applyToActivity(
        activity: Activity,
        protectScreen: Boolean,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): WindowPrivacySnapshot {
        val window = activity.window
        if (protectScreen) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        val hideOverlayApplied = if (sdkInt >= Build.VERSION_CODES.S) {
            runCatching {
                window.setHideOverlayWindows(true)
                true
            }.getOrDefault(false)
        } else {
            false
        }

        val recentsDisabled = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                activity.setRecentsScreenshotEnabled(!protectScreen)
                protectScreen
            }.getOrDefault(false)
        } else {
            false
        }

        val accessibilitySensitive = if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                window.decorView.setAccessibilityDataSensitive(
                    if (protectScreen) {
                        View.ACCESSIBILITY_DATA_SENSITIVE_YES
                    } else {
                        View.ACCESSIBILITY_DATA_SENSITIVE_AUTO
                    },
                )
                protectScreen
            }.getOrDefault(false)
        } else {
            false
        }

        val contentSensitive = if (sdkInt >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            runCatching {
                window.decorView.setContentSensitivity(
                    if (protectScreen) {
                        View.CONTENT_SENSITIVITY_SENSITIVE
                    } else {
                        View.CONTENT_SENSITIVITY_AUTO
                    },
                )
                protectScreen
            }.getOrDefault(false)
        } else {
            false
        }

        return WindowPrivacySnapshot(
            flagSecureActive = protectScreen,
            hideOverlayWindowsApplied = hideOverlayApplied,
            recentsScreenshotDisabled = recentsDisabled,
            accessibilityDataSensitiveApplied = accessibilitySensitive,
            contentSensitivityApplied = contentSensitive,
        )
    }
}
