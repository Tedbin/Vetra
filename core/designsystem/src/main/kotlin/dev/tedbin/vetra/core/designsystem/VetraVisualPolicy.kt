package dev.tedbin.vetra.core.designsystem

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.function.Consumer

/**
 * Runtime environment policy governing LiquidGlass / Haze degradation.
 * Whenever power-save, disabled cross-window blur, high-contrast text, reduced-motion,
 * or user-disabled glass is active, [isGlassAllowed] returns `false` and all glass containers
 * fall back to high-contrast opaque M3E surfaces with `1.dp` outline borders.
 */
@Immutable
data class VetraVisualPolicy(
    val isPowerSaveMode: Boolean = false,
    val isCrossWindowBlurEnabled: Boolean = true,
    val isHighContrastEnabled: Boolean = false,
    val isReducedMotionEnabled: Boolean = false,
    val isUserGlassEnabled: Boolean = true,
) {
    val isGlassAllowed: Boolean
        get() = isUserGlassEnabled &&
            !isPowerSaveMode &&
            isCrossWindowBlurEnabled &&
            !isHighContrastEnabled &&
            !isReducedMotionEnabled
}

val LocalVetraVisualPolicy = compositionLocalOf { VetraVisualPolicy() }

/**
 * Evaluates current Android 15+ power-save, blur, high-contrast, and reduced-motion flags.
 */
fun evaluateVetraVisualPolicy(
    context: Context,
    userGlassEnabled: Boolean = true,
): VetraVisualPolicy {
    val powerSave = runCatching {
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    }.getOrDefault(false)

    val crossWindowBlur = runCatching {
        context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    }.getOrDefault(false)

    val animatorScale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)

    val highContrast = runCatching {
        Settings.Secure.getInt(
            context.contentResolver,
            "high_text_contrast_enabled",
            0,
        ) == 1
    }.getOrDefault(false)

    return VetraVisualPolicy(
        isPowerSaveMode = powerSave,
        isCrossWindowBlurEnabled = crossWindowBlur,
        isHighContrastEnabled = highContrast,
        isReducedMotionEnabled = animatorScale == 0f,
        isUserGlassEnabled = userGlassEnabled,
    )
}

@Composable
internal fun rememberLiveVetraVisualPolicy(
    userGlassEnabled: Boolean,
    visualPolicyOverride: VetraVisualPolicy?,
): VetraVisualPolicy {
    val context = LocalContext.current
    var livePolicy by remember(context, userGlassEnabled) {
        mutableStateOf(evaluateVetraVisualPolicy(context, userGlassEnabled))
    }

    DisposableEffect(context, userGlassEnabled, visualPolicyOverride) {
        if (visualPolicyOverride != null) {
            onDispose { }
        } else {
            val mainHandler = Handler(Looper.getMainLooper())
            val refresh: () -> Unit = {
                livePolicy = evaluateVetraVisualPolicy(context, userGlassEnabled)
            }
            val powerSaveReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) = refresh()
            }
            val blurListener = Consumer<Boolean> { blurEnabled ->
                livePolicy = evaluateVetraVisualPolicy(context, userGlassEnabled).copy(
                    isCrossWindowBlurEnabled = blurEnabled,
                )
            }
            val settingsObserver = object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) = refresh()
            }
            val wm = context.getSystemService(WindowManager::class.java)
            runCatching {
                context.registerReceiver(
                    powerSaveReceiver,
                    IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED,
                )
            }
            runCatching { wm?.addCrossWindowBlurEnabledListener(context.mainExecutor, blurListener) }
            runCatching {
                context.contentResolver.registerContentObserver(
                    Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                    false,
                    settingsObserver,
                )
            }
            runCatching {
                context.contentResolver.registerContentObserver(
                    Settings.Secure.getUriFor("high_text_contrast_enabled"),
                    false,
                    settingsObserver,
                )
            }
            onDispose {
                runCatching { context.unregisterReceiver(powerSaveReceiver) }
                runCatching { wm?.removeCrossWindowBlurEnabledListener(blurListener) }
                runCatching { context.contentResolver.unregisterContentObserver(settingsObserver) }
            }
        }
    }

    return visualPolicyOverride ?: livePolicy
}
