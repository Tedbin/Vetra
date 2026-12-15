package dev.tedbin.vetra.core.designsystem

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
 * Elevation and border tokens for regular cards under §3.1 (default no-border) and §3.2
 * (Light mode restrained shadow separation).
 */
@Immutable
object VetraCardElevationTokens {
    val LightRestingShadowElevation: Dp = 1.5.dp
    val LightPressedShadowElevation: Dp = 4.dp
    val HighContrastBorderWidth: Dp = 1.dp
    const val OLED_BORDER_ALPHA: Float = 0.55f
}

/**
 * Runtime environment policy governing LiquidGlass / Haze degradation, OLED pure black,
 * solid high-contrast surface enforcement, and card border/elevation contracts.
 */
@Immutable
data class VetraVisualPolicy(
    val isPowerSaveMode: Boolean = false,
    @Deprecated("Ignored for in-app Haze blur gating (UI Design Spec §4.2); kept for source compatibility.")
    val isCrossWindowBlurEnabled: Boolean = true,
    val isHighContrastEnabled: Boolean = false,
    val isReducedMotionEnabled: Boolean = false,
    val isUserGlassEnabled: Boolean = true,
    val isOledPureBlack: Boolean = false,
    val isSolidHighContrastMode: Boolean = false,
    val isHardwareAccelerated: Boolean = true,
    val sdkInt: Int = if (Build.VERSION.SDK_INT == 0) Build.VERSION_CODES.S else Build.VERSION.SDK_INT,
) {
    val isSolidSurfaceForced: Boolean
        get() = isSolidHighContrastMode || isHighContrastEnabled

    /**
     * Unified in-app Haze Liquid Glass gate aligned with [isVetraInAppGlassAllowed]:
     * depends ONLY on hardware acceleration, API >= 31, and user transparency/high-contrast
     * preferences (never `WindowManager.isCrossWindowBlurEnabled`).
     */
    val isGlassAllowed: Boolean
        get() = isVetraInAppGlassAllowed(
            policy = this,
            role = VetraGlassSurfaceRole.FLOATING_CHROME,
            isHardwareAccelerated = isHardwareAccelerated,
            sdkInt = sdkInt,
        )

    fun isGlassAllowedFor(role: VetraGlassSurfaceRole): Boolean = isVetraInAppGlassAllowed(
        policy = this,
        role = role,
        isHardwareAccelerated = isHardwareAccelerated,
        sdkInt = sdkInt,
    )

    /**
     * Default no-border contract (§3.1):
     * - Standard Light mode (including Dynamic Monet) and standard Dark mode: `null` (no border).
     * - Solid high-contrast mode (or system high contrast): `1.dp` using [ColorScheme.outline].
     * - OLED pure-black mode: `0.5.dp` hairline using [ColorScheme.outlineVariant] at 55% alpha.
     */
    fun cardBorderStroke(colorScheme: ColorScheme): BorderStroke? = when {
        isSolidSurfaceForced -> BorderStroke(
            width = VetraCardElevationTokens.HighContrastBorderWidth,
            color = colorScheme.outline,
        )
        isOledPureBlack -> BorderStroke(
            width = VetraOledTokens.oledBorderWidth,
            color = colorScheme.outlineVariant.copy(alpha = VetraCardElevationTokens.OLED_BORDER_ALPHA),
        )
        else -> null
    }

    /**
     * Resolves card shadow elevation (§3.2):
     * - Light mode: restrained shadow (`1.5.dp` resting, `4.dp` pressed) over tinted canvas.
     * - Dark and OLED modes: `0.dp` (hierarchy is expressed via monotonic luminance tiers).
     */
    fun cardShadowElevation(
        isLightTheme: Boolean,
        isPressed: Boolean = false,
    ): Dp = when {
        !isLightTheme || isOledPureBlack -> 0.dp
        isPressed -> VetraCardElevationTokens.LightPressedShadowElevation
        else -> VetraCardElevationTokens.LightRestingShadowElevation
    }

    /**
     * Resolves default regular card container color (§3.2):
     * - Light mode: [ColorScheme.surfaceContainerLowest] (pure/near white) against tinted canvas.
     * - Dark / OLED mode: [ColorScheme.surfaceContainerLow] (one step above canvas).
     */
    fun cardContainerColor(colorScheme: ColorScheme): Color =
        if (colorScheme.background.luminance() >= 0.5f) {
            colorScheme.surfaceContainerLowest
        } else {
            colorScheme.surfaceContainerLow
        }
}

/**
 * Liquid Glass tint alpha and modal sheet scrim alpha rules aligned with [VetraLiquidGlassTokens].
 */
object VetraGlassContrastPolicy {
    const val DARK_GLASS_TINT_ALPHA = VetraLiquidGlassTokens.DARK_TINT_ALPHA
    const val LIGHT_GLASS_TINT_ALPHA = VetraLiquidGlassTokens.LIGHT_TINT_ALPHA
    const val DARK_SHEET_SCRIM_ALPHA = 0.78f
    const val LIGHT_SHEET_SCRIM_ALPHA = 0.56f
    const val SOLID_HIGH_CONTRAST_SCRIM_ALPHA = 0.84f

    fun glassTintAlpha(isDark: Boolean, isSolidHighContrast: Boolean): Float =
        VetraLiquidGlassTokens.resolveTintAlpha(
            isDark = isDark,
            isSolidFallback = isSolidHighContrast,
        )

    fun sheetScrimAlpha(isDark: Boolean, isSolidHighContrast: Boolean): Float = when {
        isSolidHighContrast -> SOLID_HIGH_CONTRAST_SCRIM_ALPHA
        isDark -> DARK_SHEET_SCRIM_ALPHA
        else -> LIGHT_SHEET_SCRIM_ALPHA
    }
}

val LocalVetraVisualPolicy = compositionLocalOf { VetraVisualPolicy() }

val LocalVetraOledPureBlack = compositionLocalOf { false }

/**
 * Evaluates current Android power-save, high-contrast, reduced-motion, hardware-acceleration,
 * and user glass / solid high-contrast flags without querying `WindowManager.isCrossWindowBlurEnabled`.
 */
fun evaluateVetraVisualPolicy(
    context: Context,
    userGlassEnabled: Boolean = true,
    isOledPureBlack: Boolean = false,
    isSolidHighContrastMode: Boolean = false,
    isHardwareAccelerated: Boolean = true,
    sdkInt: Int = if (Build.VERSION.SDK_INT == 0) Build.VERSION_CODES.S else Build.VERSION.SDK_INT,
): VetraVisualPolicy {
    val powerSave = runCatching {
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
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
        isHighContrastEnabled = highContrast,
        isReducedMotionEnabled = animatorScale == 0f,
        isUserGlassEnabled = userGlassEnabled,
        isOledPureBlack = isOledPureBlack,
        isSolidHighContrastMode = isSolidHighContrastMode,
        isHardwareAccelerated = isHardwareAccelerated,
        sdkInt = sdkInt,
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
    val view = LocalView.current
    val isHardwareAccelerated = !view.isAttachedToWindow || view.isHardwareAccelerated
    var livePolicy by remember(
        context,
        userGlassEnabled,
        isOledPureBlack,
        isSolidHighContrastMode,
        isHardwareAccelerated,
    ) {
        mutableStateOf(
            evaluateVetraVisualPolicy(
                context = context,
                userGlassEnabled = userGlassEnabled,
                isOledPureBlack = isOledPureBlack,
                isSolidHighContrastMode = isSolidHighContrastMode,
                isHardwareAccelerated = isHardwareAccelerated,
            ),
        )
    }

    DisposableEffect(
        context,
        userGlassEnabled,
        isOledPureBlack,
        isSolidHighContrastMode,
        isHardwareAccelerated,
        visualPolicyOverride,
    ) {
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
                    isHardwareAccelerated = isHardwareAccelerated,
                )
            }
            val powerSaveReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) = refresh()
            }
            val settingsObserver = object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) = refresh()
            }
            runCatching {
                context.registerReceiver(
                    powerSaveReceiver,
                    IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED,
                )
            }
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
                runCatching { context.contentResolver.unregisterContentObserver(settingsObserver) }
            }
        }
    }

    return visualPolicyOverride?.copy(
        isOledPureBlack = isOledPureBlack || visualPolicyOverride.isOledPureBlack,
        isSolidHighContrastMode = isSolidHighContrastMode || visualPolicyOverride.isSolidHighContrastMode,
    ) ?: livePolicy
}
