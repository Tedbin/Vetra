package dev.tedbin.vetra.feature.autofill

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.widget.Button
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.session.VetraPreferencesStore

internal data class SecureImePalette(
    val boardBg: Int,
    val capsuleBg: Int,
    val capsuleStroke: Int,
    val keyBg: Int,
    val keyDepthEdge: Int,
    val keyStroke: Int,
    val keyText: Int,
    val accentBg: Int,
    val accentDepthEdge: Int,
    val accentText: Int,
    val rippleColor: Int,
)

internal fun Context.dpToPx(value: Int): Int = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_DIP,
    value.toFloat(),
    resources.displayMetrics,
).toInt()

internal fun Context.resolveSecureImePalette(): SecureImePalette {
    val prefs = VetraPreferencesStore(this).read()
    val themeMode = runCatching { VetraThemeMode.valueOf(prefs.themeMode) }.getOrDefault(VetraThemeMode.SYSTEM)
    val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val isDark = when (themeMode) {
        VetraThemeMode.DARK -> true
        VetraThemeMode.LIGHT -> false
        VetraThemeMode.SYSTEM -> systemDark
    }
    val colorPalette = VetraColorPalette.fromStored(prefs.colorPalette)
    val accentHex = when (colorPalette) {
        VetraColorPalette.OBSIDIAN_INDIGO -> if (isDark) "#4F67E8" else "#3C51C8"
        VetraColorPalette.AMBER_VAULT -> if (isDark) "#D9922A" else "#9A5B00"
        VetraColorPalette.ROSE_QUARTZ -> if (isDark) "#D66A8B" else "#A23A5D"
        else -> if (isDark) "#18A699" else "#006A61"
    }
    val accentColor = Color.parseColor(accentHex)
    return when {
        isDark && prefs.amoledBlack -> SecureImePalette(
            boardBg = Color.parseColor("#000000"),
            capsuleBg = Color.parseColor("#111616"),
            capsuleStroke = Color.parseColor("#222B2B"),
            keyBg = Color.parseColor("#1E2626"),
            keyDepthEdge = Color.parseColor("#0B1010"),
            keyStroke = Color.parseColor("#2A3434"),
            keyText = Color.parseColor("#E6F0F0"),
            accentBg = accentColor,
            accentDepthEdge = Color.parseColor("#072E2A"),
            accentText = Color.parseColor("#031715"),
            rippleColor = Color.parseColor("#33FFFFFF"),
        )
        isDark -> SecureImePalette(
            boardBg = Color.parseColor("#0F1415"),
            capsuleBg = Color.parseColor("#182022"),
            capsuleStroke = Color.parseColor("#2B3537"),
            keyBg = Color.parseColor("#1E2626"),
            keyDepthEdge = Color.parseColor("#0B1010"),
            keyStroke = Color.parseColor("#2F3A3B"),
            keyText = Color.parseColor("#E6ECF5"),
            accentBg = accentColor,
            accentDepthEdge = Color.parseColor("#08332E"),
            accentText = Color.parseColor("#031715"),
            rippleColor = Color.parseColor("#33FFFFFF"),
        )
        else -> SecureImePalette(
            boardBg = Color.parseColor("#EEF2F3"),
            capsuleBg = Color.parseColor("#FFFFFF"),
            capsuleStroke = Color.parseColor("#CFD8DA"),
            keyBg = Color.parseColor("#FFFFFF"),
            keyDepthEdge = Color.parseColor("#BAC5C8"),
            keyStroke = Color.parseColor("#D6DFE1"),
            keyText = Color.parseColor("#131C1E"),
            accentBg = accentColor,
            accentDepthEdge = Color.parseColor("#00433D"),
            accentText = Color.WHITE,
            rippleColor = Color.parseColor("#22000000"),
        )
    }
}

internal fun Context.styleSecureImeKeycap(button: Button, accent: Boolean, palette: SecureImePalette) {
    val radius = dpToPx(12).toFloat()
    val depthLayer = GradientDrawable().apply {
        setColor(if (accent) palette.accentDepthEdge else palette.keyDepthEdge)
        cornerRadius = radius
    }
    val faceLayer = GradientDrawable().apply {
        setColor(if (accent) palette.accentBg else palette.keyBg)
        if (!accent) setStroke(dpToPx(1), palette.keyStroke)
        cornerRadius = radius
    }
    val layered = LayerDrawable(arrayOf(depthLayer, faceLayer)).apply {
        // 1dp bottom tactile pressure edge
        setLayerInset(1, 0, 0, 0, dpToPx(1))
    }
    button.setTextColor(if (accent) palette.accentText else palette.keyText)
    button.background = RippleDrawable(ColorStateList.valueOf(palette.rippleColor), layered, faceLayer)
}
