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
 * Converges live Haze/LiquidGlass blur to lock-screen ambient cards and lightweight floating chrome;
 * scrollable body lists & forms ([BODY_CONTENT]) always degrade to opaque M3E surfaces.
 */
enum class VetraGlassSurfaceRole {
    LOCK_AMBIENT,
    FLOATING_CHROME,
    BODY_CONTENT,
}

/**
 * Runtime environment policy governing LiquidGlass / Haze degradation, OLED pure black,
 * and solid high-contrast surface enforcement.
 */
@Immutable
data class VetraVisualPolicy(
    val isPowerSaveMode: Boolean = false,
    val isCrossWindowBlurEnabled: Boolean = true,
    val isHighContrastEnabled: Boolean = false,
    val isReducedMotionEnabled: Boolean = false,
    val isUserGlassEnabled: Boolean = true,
    val isOledPureBlack: Boolean = false,
    val isSolidHighContrastMode: Boolean = false,
) {
    val isSolidSurfaceForced: Boolean
        get() = isSolidHighContrastMode || isHighContrastEnabled

    val isGlassAllowed: Boolean
        get() = isUserGlassEnabled &&
            !isSolidHighContrastMode &&
            !isPowerSaveMode &&
            isCrossWindowBlurEnabled &&
            !isHighContrastEnabled &&
            !isReducedMotionEnabled

    fun isGlassAllowedFor(role: VetraGlassSurfaceRole): Boolean = when (role) {
        VetraGlassSurfaceRole.LOCK_AMBIENT,
        VetraGlassSurfaceRole.FLOATING_CHROME,
        -> isGlassAllowed
        VetraGlassSurfaceRole.BODY_CONTENT -> false
    }
}

/**
 * High-contrast dark glass tint and modal sheet scrim alpha rules ensuring >= 3:1 icon contrast
 * and crisp text legibility over busy underlying content.
 */
object VetraGlassContrastPolicy {
    const val DARK_GLASS_TINT_ALPHA = 0.82f
    const val LIGHT_GLASS_TINT_ALPHA = 0.42f
    const val DARK_SHEET_SCRIM_ALPHA = 0.78f
    const val LIGHT_SHEET_SCRIM_ALPHA = 0.56f
    const val SOLID_HIGH_CONTRAST_SCRIM_ALPHA = 0.84f

    fun glassTintAlpha(isDark: Boolean, isSolidHighContrast: Boolean): Float = when {
        isSolidHighContrast -> 1.0f
        isDark -> DARK_GLASS_TINT_ALPHA
        else -> LIGHT_GLASS_TINT_ALPHA
    }

    fun sheetScrimAlpha(isDark: Boolean, isSolidHighContrast: Boolean): Float = when {
        isSolidHighContrast -> SOLID_HIGH_CONTRAST_SCRIM_ALPHA
        isDark -> DARK_SHEET_SCRIM_ALPHA
        else -> LIGHT_SHEET_SCRIM_ALPHA
    }
}

val LocalVetraVisualPolicy = compositionLocalOf { VetraVisualPolicy() }

val LocalVetraOledPureBlack = compositionLocalOf { false }

/**
 * Evaluates current Android 15+ power-save, blur, high-contrast, reduced-motion,
 * and user solid high-contrast flags.
 */
fun evaluateVetraVisualPolicy(
    context: Context,
    userGlassEnabled: Boolean = true,
    isOledPureBlack: Boolean = false,
    isSolidHighContrastMode: Boolean = false,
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
        isOledPureBlack = isOledPureBlack,
        isSolidHighContrastMode = isSolidHighContrastMode,
    )
}

@Composable
internal fun rememberLiveVetraVisualPolicy(
    userGlassEnabled: Boolean,
    isOledPureBlack: Boolean = false,
    isSolidHighContrastMode: Boolean = false,
    visualPolicyOverride: VetraVisualPolicy?,
): VetraVisualPolicy {
    val context = LocalContext.current
    var livePolicy by remember(context, userGlassEnabled, isOledPureBlack, isSolidHighContrastMode) {
        mutableStateOf(
            evaluateVetraVisualPolicy(
                context = context,
                userGlassEnabled = userGlassEnabled,
                isOledPureBlack = isOledPureBlack,
                isSolidHighContrastMode = isSolidHighContrastMode,
            ),
        )
    }

    DisposableEffect(context, userGlassEnabled, isOledPureBlack, isSolidHighContrastMode, visualPolicyOverride) {
        if (visualPolicyOverride != null) {
            onDispose { }
        } else {
            val mainHandler = Handler(Looper.getMainLooper())
            val refresh: () -> Unit = {
                livePolicy = evaluateVetraVisualPolicy(
                    context = context,
                    userGlassEnabled = userGlassEnabled,
                    isOledPureBlack = isOledPureBlack,
                    isSolidHighContrastMode = isSolidHighContrastMode,
                )
            }
            val powerSaveReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) = refresh()
            }
            val blurListener = Consumer<Boolean> { blurEnabled ->
                livePolicy = evaluateVetraVisualPolicy(
                    context = context,
                    userGlassEnabled = userGlassEnabled,
                    isOledPureBlack = isOledPureBlack,
                    isSolidHighContrastMode = isSolidHighContrastMode,
                ).copy(isCrossWindowBlurEnabled = blurEnabled)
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

    return visualPolicyOverride?.copy(
        isOledPureBlack = isOledPureBlack || visualPolicyOverride.isOledPureBlack,
        isSolidHighContrastMode = isSolidHighContrastMode || visualPolicyOverride.isSolidHighContrastMode,
    ) ?: livePolicy
}
