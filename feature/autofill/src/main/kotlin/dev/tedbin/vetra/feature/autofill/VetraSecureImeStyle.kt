package dev.tedbin.vetra.feature.autofill

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import android.widget.Button
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import dev.tedbin.vetra.core.designsystem.VetraCardElevationTokens
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraHapticIntent
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.performReliableVetraHaptic
import dev.tedbin.vetra.core.designsystem.resolveVetraColorScheme
import dev.tedbin.vetra.core.session.VetraPreferencesStore

internal data class SecureImePalette(
    val boardBg: Int,
    val capsuleBg: Int,
    val capsuleStroke: Int,
    val capsuleStrokeWidthPx: Int,
    val keyBg: Int,
    val keyDepthEdge: Int,
    val keyStroke: Int,
    val keyStrokeWidthPx: Int,
    val keyText: Int,
    val accentBg: Int,
    val accentDepthEdge: Int,
    val accentText: Int,
    val rippleColor: Int,
    val accentRippleColor: Int,
    val hapticsLevel: VetraHapticsLevel,
)

internal fun Context.dpToPx(value: Int): Int = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_DIP,
    value.toFloat(),
    resources.displayMetrics,
).toInt()

internal fun Context.resolveSecureImePalette(): SecureImePalette {
    val prefs = VetraPreferencesStore(this).read()
    val themeMode = VetraThemeMode.fromStored(prefs.themeMode)
    val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val catppuccinFlavor = VetraCatppuccinFlavor.fromStored(prefs.catppuccinFlavorName)
    val seedColor = VetraSeedColor.fromStored(prefs.seedColorName)
    val isDark = catppuccinFlavor?.isDarkFlavor ?: when (themeMode) {
        VetraThemeMode.DARK -> true
        VetraThemeMode.LIGHT -> false
        VetraThemeMode.SYSTEM -> systemDark
    }
    val colorPalette = VetraColorPalette.fromStored(prefs.colorPalette)
    val isOledPureBlack = isDark && prefs.amoledBlack
    val isSolidHighContrast = prefs.solidHighContrastMode
    val dynamicScheme = if (catppuccinFlavor == null && colorPalette == VetraColorPalette.DYNAMIC_MONET) {
        runCatching {
            if (isDark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
        }.getOrNull()
    } else {
        null
    }
    val scheme = resolveVetraColorScheme(
        palette = colorPalette,
        isDark = isDark,
        oledPureBlack = isOledPureBlack,
        dynamicScheme = dynamicScheme,
        seedColor = seedColor,
        catppuccinFlavor = catppuccinFlavor,
    )

    val borderStrokeWidthPx = when {
        isSolidHighContrast -> dpToPx(1).coerceAtLeast(1)
        isOledPureBlack -> dpToPx(1).coerceAtLeast(1)
        else -> 0
    }
    val borderStrokeColor = when {
        isSolidHighContrast -> scheme.outline.toArgb()
        isOledPureBlack -> scheme.outlineVariant.copy(alpha = VetraCardElevationTokens.OLED_BORDER_ALPHA).toArgb()
        else -> Color.TRANSPARENT
    }
    val keyBgColor = if (isDark) {
        scheme.surfaceContainerHigh.toArgb()
    } else {
        scheme.surfaceContainerLowest.toArgb()
    }
    val keyDepthColor = if (isDark) {
        ColorUtils.blendARGB(keyBgColor, Color.BLACK, 0.42f)
    } else {
        ColorUtils.blendARGB(keyBgColor, scheme.outlineVariant.toArgb(), 0.48f)
    }
    val accentBgColor = scheme.primary.toArgb()
    val accentDepthColor = ColorUtils.blendARGB(accentBgColor, Color.BLACK, 0.28f)

    return SecureImePalette(
        boardBg = scheme.background.toArgb(),
        capsuleBg = if (isDark) scheme.surfaceContainerLow.toArgb() else scheme.surfaceContainerLowest.toArgb(),
        capsuleStroke = borderStrokeColor,
        capsuleStrokeWidthPx = borderStrokeWidthPx,
        keyBg = keyBgColor,
        keyDepthEdge = keyDepthColor,
        keyStroke = borderStrokeColor,
        keyStrokeWidthPx = borderStrokeWidthPx,
        keyText = scheme.onSurface.toArgb(),
        accentBg = accentBgColor,
        accentDepthEdge = accentDepthColor,
        accentText = scheme.onPrimary.toArgb(),
        rippleColor = scheme.onSurface.copy(alpha = if (isDark) 0.16f else 0.12f).toArgb(),
        accentRippleColor = scheme.onPrimary.copy(alpha = 0.20f).toArgb(),
        hapticsLevel = VetraHapticsLevel.fromStored(prefs.hapticsLevelName),
    )
}

internal fun performSecureImeHaptic(
    view: View,
    level: VetraHapticsLevel,
    intent: VetraHapticIntent = VetraHapticIntent.SEGMENT_TICK,
): Boolean = performReliableVetraHaptic(
    view = view,
    level = level,
    intent = intent,
)

internal fun Context.styleSecureImeKeycap(button: Button, accent: Boolean, palette: SecureImePalette) {
    val radius = dpToPx(12).toFloat()
    val depthLayer = GradientDrawable().apply {
        setColor(if (accent) palette.accentDepthEdge else palette.keyDepthEdge)
        cornerRadius = radius
    }
    val faceLayer = GradientDrawable().apply {
        setColor(if (accent) palette.accentBg else palette.keyBg)
        if (!accent && palette.keyStrokeWidthPx > 0) {
            setStroke(palette.keyStrokeWidthPx, palette.keyStroke)
        }
        cornerRadius = radius
    }
    val layered = LayerDrawable(arrayOf(depthLayer, faceLayer)).apply {
        // 1dp bottom tactile pressure edge
        setLayerInset(1, 0, 0, 0, dpToPx(1))
    }
    button.setTextColor(if (accent) palette.accentText else palette.keyText)
    val ripple = if (accent) palette.accentRippleColor else palette.rippleColor
    button.background = RippleDrawable(ColorStateList.valueOf(ripple), layered, faceLayer)
}
