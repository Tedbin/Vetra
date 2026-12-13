package dev.tedbin.vetra.core.designsystem

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun VetraTheme(
    themeMode: VetraThemeMode = VetraThemeMode.SYSTEM,
    amoledBlack: Boolean = false,
    colorPalette: VetraColorPalette = VetraColorPalette.DYNAMIC_MONET,
    glassEnabled: Boolean = true,
    darkTheme: Boolean? = null,
    dynamicColor: Boolean? = null,
    visualPolicyOverride: VetraVisualPolicy? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = darkTheme ?: when (themeMode) {
        VetraThemeMode.SYSTEM -> systemDark
        VetraThemeMode.LIGHT -> false
        VetraThemeMode.DARK -> true
    }
    val effectivePalette = when (dynamicColor) {
        true -> VetraColorPalette.DYNAMIC_MONET
        false -> if (colorPalette == VetraColorPalette.DYNAMIC_MONET) VetraColorPalette.VETRA_TEAL else colorPalette
        null -> colorPalette
    }

    val policy = rememberLiveVetraVisualPolicy(
        userGlassEnabled = glassEnabled,
        visualPolicyOverride = visualPolicyOverride,
    )

    val baseScheme: ColorScheme = when (effectivePalette) {
        VetraColorPalette.DYNAMIC_MONET -> if (useDarkTheme) {
            runCatching { dynamicDarkColorScheme(context) }.getOrDefault(VetraTealDarkScheme)
        } else {
            runCatching { dynamicLightColorScheme(context) }.getOrDefault(VetraTealLightScheme)
        }
        VetraColorPalette.VETRA_TEAL -> if (useDarkTheme) VetraTealDarkScheme else VetraTealLightScheme
        VetraColorPalette.OBSIDIAN_INDIGO -> if (useDarkTheme) ObsidianIndigoDarkScheme else ObsidianIndigoLightScheme
        VetraColorPalette.AMBER_VAULT -> if (useDarkTheme) AmberVaultDarkScheme else AmberVaultLightScheme
        VetraColorPalette.ROSE_QUARTZ -> if (useDarkTheme) RoseQuartzDarkScheme else RoseQuartzLightScheme
    }
    val finalScheme = if (useDarkTheme && amoledBlack) baseScheme.withAmoledBlack() else baseScheme
    val extendedColors = if (useDarkTheme) DarkVetraExtendedColors else LightVetraExtendedColors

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
        LocalVetraVisualPolicy provides policy,
        LocalVetraExtendedColors provides extendedColors,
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
