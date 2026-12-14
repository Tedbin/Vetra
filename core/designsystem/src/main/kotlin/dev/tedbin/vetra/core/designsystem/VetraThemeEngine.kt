package dev.tedbin.vetra.core.designsystem

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat

enum class VetraUiScale(
    val scaleFactor: Float,
    val percentLabel: String,
) {
    COMPACT(0.90f, "90%"),
    STANDARD(1.00f, "100%"),
    LARGE(1.10f, "110%"),
    ;

    companion object {
        fun fromStored(value: String?): VetraUiScale =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) || it.percentLabel == value } ?: STANDARD
    }
}

const val VETRA_MIN_SAFE_DENSITY = 0.75f
const val VETRA_MAX_SAFE_DENSITY = 6.0f

fun resolveScaledDensity(base: Density, uiScale: VetraUiScale): Density {
    val clampedDensity = (base.density * uiScale.scaleFactor).coerceIn(VETRA_MIN_SAFE_DENSITY, VETRA_MAX_SAFE_DENSITY)
    return Density(density = clampedDensity, fontScale = base.fontScale)
}

enum class VetraHapticsLevel {
    OFF,
    LIGHT,
    STRONG,
    ;

    companion object {
        fun fromStored(value: String?): VetraHapticsLevel =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LIGHT
    }
}

enum class VetraHapticIntent {
    SEGMENT_TICK,
    CONFIRM,
    REJECT,
    LONG_PRESS,
}

val LocalVetraHapticsLevel = staticCompositionLocalOf { VetraHapticsLevel.LIGHT }

fun resolveHapticConstant(
    level: VetraHapticsLevel,
    intent: VetraHapticIntent,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Int? = when (level) {
    VetraHapticsLevel.OFF -> null
    VetraHapticsLevel.LIGHT -> when (intent) {
        VetraHapticIntent.SEGMENT_TICK -> HapticFeedbackConstants.CLOCK_TICK
        VetraHapticIntent.CONFIRM -> if (sdkInt >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        VetraHapticIntent.REJECT -> if (sdkInt >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        VetraHapticIntent.LONG_PRESS -> HapticFeedbackConstants.KEYBOARD_TAP
    }
    VetraHapticsLevel.STRONG -> when (intent) {
        VetraHapticIntent.SEGMENT_TICK -> HapticFeedbackConstants.VIRTUAL_KEY
        VetraHapticIntent.CONFIRM -> HapticFeedbackConstants.LONG_PRESS
        VetraHapticIntent.REJECT -> if (sdkInt >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        VetraHapticIntent.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
    }
}

fun performVetraHaptic(
    view: View,
    level: VetraHapticsLevel,
    intent: VetraHapticIntent = VetraHapticIntent.SEGMENT_TICK,
): Boolean {
    val constant = resolveHapticConstant(level = level, intent = intent) ?: return false
    return view.performHapticFeedback(constant)
}

val LocalVetraReduceMotion = staticCompositionLocalOf { false }

val LocalVetraSolidHighContrast = staticCompositionLocalOf { false }

fun resolveEffectiveReduceMotion(
    systemAnimatorDurationScale: Float,
    appReduceMotion: Boolean,
): Boolean = appReduceMotion || systemAnimatorDurationScale <= 0f

enum class VetraLtrFieldKind {
    PASSWORD,
    OTP,
    RECOVERY_CODE,
    URL,
    LATIN_KEYBOARD,
    GENERAL_TEXT,
}

fun isLtrSensitiveField(kind: VetraLtrFieldKind): Boolean = kind != VetraLtrFieldKind.GENERAL_TEXT

@Composable
fun VetraForceLtr(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        content = content,
    )
}

@Composable
fun VetraTheme(
    themeMode: VetraThemeMode = VetraThemeMode.SYSTEM,
    amoledBlack: Boolean = false,
    colorPalette: VetraColorPalette = VetraColorPalette.DYNAMIC_MONET,
    glassEnabled: Boolean = true,
    solidHighContrastMode: Boolean = false,
    darkTheme: Boolean? = null,
    dynamicColor: Boolean? = null,
    visualPolicyOverride: VetraVisualPolicy? = null,
    oledPureBlack: Boolean? = null,
    seedColor: VetraSeedColor? = null,
    catppuccinFlavor: VetraCatppuccinFlavor? = null,
    uiScale: VetraUiScale = VetraUiScale.STANDARD,
    hapticsLevel: VetraHapticsLevel = VetraHapticsLevel.LIGHT,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val baseDensity = LocalDensity.current
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = catppuccinFlavor?.isDarkFlavor ?: darkTheme ?: when (themeMode) {
        VetraThemeMode.SYSTEM -> systemDark
        VetraThemeMode.LIGHT -> false
        VetraThemeMode.DARK -> true
    }
    val effectivePalette = when (dynamicColor) {
        true -> VetraColorPalette.DYNAMIC_MONET
        false -> if (colorPalette == VetraColorPalette.DYNAMIC_MONET) VetraColorPalette.VETRA_TEAL else colorPalette
        null -> colorPalette
    }
    val effectiveOledPureBlack = useDarkTheme && (oledPureBlack ?: amoledBlack)
    val systemAnimatorScale = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }
    val effectiveReduceMotion = resolveEffectiveReduceMotion(systemAnimatorScale, reduceMotion)

    val basePolicy = rememberLiveVetraVisualPolicy(
        userGlassEnabled = glassEnabled && !solidHighContrastMode,
        isOledPureBlack = effectiveOledPureBlack,
        isSolidHighContrastMode = solidHighContrastMode,
        visualPolicyOverride = visualPolicyOverride,
    )
    val policy = if (effectiveReduceMotion && !basePolicy.isReducedMotionEnabled) {
        basePolicy.copy(isReducedMotionEnabled = true)
    } else {
        basePolicy
    }

    val dynamicScheme: ColorScheme? = if (catppuccinFlavor == null && effectivePalette == VetraColorPalette.DYNAMIC_MONET) {
        if (useDarkTheme) {
            runCatching { dynamicDarkColorScheme(context) }.getOrNull()
        } else {
            runCatching { dynamicLightColorScheme(context) }.getOrNull()
        }
    } else {
        null
    }
    val finalScheme = resolveVetraColorScheme(
        palette = effectivePalette,
        isDark = useDarkTheme,
        oledPureBlack = effectiveOledPureBlack,
        dynamicScheme = dynamicScheme,
        seedColor = seedColor,
        catppuccinFlavor = catppuccinFlavor,
    )
    val extendedColors = if (useDarkTheme) DarkVetraExtendedColors else LightVetraExtendedColors
    val scaledDensity = remember(baseDensity, uiScale) { resolveScaledDensity(baseDensity, uiScale) }

    val componentActivity = context.findComponentActivity()
    DisposableEffect(componentActivity, useDarkTheme) {
        if (componentActivity != null) {
            val barStyle = if (useDarkTheme) {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            }
            runCatching {
                componentActivity.enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                WindowCompat.setDecorFitsSystemWindows(componentActivity.window, false)
                val insetsController = WindowCompat.getInsetsController(componentActivity.window, view)
                insetsController.isAppearanceLightStatusBars = !useDarkTheme
                insetsController.isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
        onDispose {}
    }

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalVetraVisualPolicy provides policy,
        LocalVetraOledPureBlack provides effectiveOledPureBlack,
        LocalVetraExtendedColors provides extendedColors,
        LocalVetraHapticsLevel provides hapticsLevel,
        LocalVetraReduceMotion provides effectiveReduceMotion,
        LocalVetraSolidHighContrast provides policy.isSolidSurfaceForced,
    ) {
        MaterialTheme(
            colorScheme = finalScheme,
            typography = VetraTypography,
            shapes = VetraShapes,
            content = content,
        )
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is Activity -> null
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}
