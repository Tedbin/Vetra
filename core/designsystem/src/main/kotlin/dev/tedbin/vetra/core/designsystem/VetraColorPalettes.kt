package dev.tedbin.vetra.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class VetraThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    companion object {
        fun fromStored(value: String?): VetraThemeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

enum class VetraColorPalette {
    DYNAMIC_MONET,
    VETRA_TEAL,
    OBSIDIAN_INDIGO,
    AMBER_VAULT,
    ROSE_QUARTZ,
    ;

    companion object {
        fun fromStored(value: String?): VetraColorPalette =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: DYNAMIC_MONET
    }
}

enum class VetraCatppuccinFlavor(val isDarkFlavor: Boolean) {
    LATTE(isDarkFlavor = false),
    FRAPPE(isDarkFlavor = true),
    MACCHIATO(isDarkFlavor = true),
    MOCHA(isDarkFlavor = true),
    ;

    companion object {
        fun fromStored(value: String?): VetraCatppuccinFlavor? =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

enum class VetraSeedColor(
    val swatch: Color,
    val lightPrimary: Color,
    val lightOnPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
) {
    TEAL(
        swatch = Color(0xFF00897B),
        lightPrimary = Color(0xFF006A6A), lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFF9CF1F0), lightOnPrimaryContainer = Color(0xFF002020),
        darkPrimary = Color(0xFF4CDADA), darkOnPrimary = Color(0xFF003737),
        darkPrimaryContainer = Color(0xFF004F4F), darkOnPrimaryContainer = Color(0xFF9CF1F0),
    ),
    SAPPHIRE(
        swatch = Color(0xFF1E88E5),
        lightPrimary = Color(0xFF1B5FA7), lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFD4E3FF), lightOnPrimaryContainer = Color(0xFF001C3A),
        darkPrimary = Color(0xFFA5C8FF), darkOnPrimary = Color(0xFF00315E),
        darkPrimaryContainer = Color(0xFF004785), darkOnPrimaryContainer = Color(0xFFD4E3FF),
    ),
    MAUVE(
        swatch = Color(0xFF8E24AA),
        lightPrimary = Color(0xFF6F43C0), lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFEBDCFF), lightOnPrimaryContainer = Color(0xFF250059),
        darkPrimary = Color(0xFFD3BBFF), darkOnPrimary = Color(0xFF3E0E8D),
        darkPrimaryContainer = Color(0xFF5629A7), darkOnPrimaryContainer = Color(0xFFEBDCFF),
    ),
    PEACH(
        swatch = Color(0xFFFB8C00),
        lightPrimary = Color(0xFF9A4500), lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFFFDBC7), lightOnPrimaryContainer = Color(0xFF321200),
        darkPrimary = Color(0xFFFFB68A), darkOnPrimary = Color(0xFF532200),
        darkPrimaryContainer = Color(0xFF753400), darkOnPrimaryContainer = Color(0xFFFFDBC7),
    ),
    ROSE(
        swatch = Color(0xFFD81B60),
        lightPrimary = Color(0xFF9F3B61), lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFFFD9E3), lightOnPrimaryContainer = Color(0xFF3E001E),
        darkPrimary = Color(0xFFFFB0C9), darkOnPrimary = Color(0xFF620E33),
        darkPrimaryContainer = Color(0xFF81244A), darkOnPrimaryContainer = Color(0xFFFFD9E3),
    ),
    ;

    companion object {
        fun fromStored(value: String?): VetraSeedColor? =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

@Immutable
data class VetraPalettePreview(
    val primary: Color,
    val primaryContainer: Color,
    val secondary: Color,
    val tertiary: Color,
    val background: Color,
    val surfaceContainerHigh: Color,
)

/**
 * AMOLED pure-black hairline border tokens for cool-teal dark surface separation.
 */
@Immutable
object VetraOledTokens {
    val oledBorderLow: Color = Color(0xFF222B2B)
    val oledBorderHigh: Color = Color(0xFF2A3636)
    val oledBorderWidth: Dp = 0.5.dp
}

val oledBorderLow: Color = VetraOledTokens.oledBorderLow
val oledBorderHigh: Color = VetraOledTokens.oledBorderHigh

fun ColorScheme.withSeedColor(seed: VetraSeedColor, isDark: Boolean): ColorScheme = copy(
    primary = if (isDark) seed.darkPrimary else seed.lightPrimary,
    onPrimary = if (isDark) seed.darkOnPrimary else seed.lightOnPrimary,
    primaryContainer = if (isDark) seed.darkPrimaryContainer else seed.lightPrimaryContainer,
    onPrimaryContainer = if (isDark) seed.darkOnPrimaryContainer else seed.lightOnPrimaryContainer,
)

fun resolveCatppuccinColorScheme(
    flavor: VetraCatppuccinFlavor,
    oledPureBlack: Boolean = false,
    seedColor: VetraSeedColor? = null,
): ColorScheme {
    val base = when (flavor) {
        VetraCatppuccinFlavor.LATTE -> CatppuccinLatteScheme
        VetraCatppuccinFlavor.FRAPPE -> CatppuccinFrappeScheme
        VetraCatppuccinFlavor.MACCHIATO -> CatppuccinMacchiatoScheme
        VetraCatppuccinFlavor.MOCHA -> CatppuccinMochaScheme
    }
    val seeded = seedColor?.let { base.withSeedColor(it, isDark = flavor.isDarkFlavor) } ?: base
    return if (flavor.isDarkFlavor && oledPureBlack) seeded.withOledPureBlack() else seeded
}

fun resolveVetraColorScheme(
    palette: VetraColorPalette,
    isDark: Boolean,
    oledPureBlack: Boolean = false,
    dynamicScheme: ColorScheme? = null,
    seedColor: VetraSeedColor? = null,
    catppuccinFlavor: VetraCatppuccinFlavor? = null,
): ColorScheme {
    if (catppuccinFlavor != null) {
        return resolveCatppuccinColorScheme(catppuccinFlavor, oledPureBlack = oledPureBlack, seedColor = seedColor)
    }
    val base = when (palette) {
        VetraColorPalette.DYNAMIC_MONET -> dynamicScheme ?: if (isDark) VetraTealDarkScheme else VetraTealLightScheme
        VetraColorPalette.VETRA_TEAL -> if (isDark) VetraTealDarkScheme else VetraTealLightScheme
        VetraColorPalette.OBSIDIAN_INDIGO -> if (isDark) ObsidianIndigoDarkScheme else ObsidianIndigoLightScheme
        VetraColorPalette.AMBER_VAULT -> if (isDark) AmberVaultDarkScheme else AmberVaultLightScheme
        VetraColorPalette.ROSE_QUARTZ -> if (isDark) RoseQuartzDarkScheme else RoseQuartzLightScheme
    }
    val seeded = seedColor?.let { base.withSeedColor(it, isDark = isDark) } ?: base
    return if (isDark && oledPureBlack) seeded.withOledPureBlack() else seeded
}

fun VetraColorPalette.previewSwatches(
    isDark: Boolean,
    dynamicScheme: ColorScheme? = null,
    oledPureBlack: Boolean = false,
    seedColor: VetraSeedColor? = null,
    catppuccinFlavor: VetraCatppuccinFlavor? = null,
): VetraPalettePreview = resolveVetraColorScheme(
    palette = this,
    isDark = isDark,
    oledPureBlack = oledPureBlack,
    dynamicScheme = dynamicScheme,
    seedColor = seedColor,
    catppuccinFlavor = catppuccinFlavor,
).toPalettePreview()

fun VetraCatppuccinFlavor.previewSwatches(
    oledPureBlack: Boolean = false,
    seedColor: VetraSeedColor? = null,
): VetraPalettePreview = resolveCatppuccinColorScheme(
    flavor = this,
    oledPureBlack = oledPureBlack,
    seedColor = seedColor,
).toPalettePreview()

private fun ColorScheme.toPalettePreview(): VetraPalettePreview = VetraPalettePreview(
    primary = primary,
    primaryContainer = primaryContainer,
    secondary = secondary,
    tertiary = tertiary,
    background = background,
    surfaceContainerHigh = surfaceContainerHigh,
)

@Immutable
data class VetraExtendedColors(
    val passwordLetter: Color,
    val passwordDigit: Color,
    val passwordSymbol: Color,
    val strengthWeak: Color,
    val strengthFair: Color,
    val strengthGood: Color,
    val strengthStrong: Color,
    val otpWarning: Color,
    val hardwareBadgeContainer: Color,
    val hardwareBadgeContent: Color,
    val diffAdd: Color = strengthStrong,
    val diffDelete: Color = strengthWeak,
    val diffModify: Color = strengthFair,
    val oledCardBorder: Color = VetraOledTokens.oledBorderLow,
    val oledChromeBorder: Color = VetraOledTokens.oledBorderHigh,
)

val LightVetraExtendedColors = VetraExtendedColors(
    passwordLetter = Color(0xFF171D1E),
    passwordDigit = Color(0xFF0057B8),
    passwordSymbol = Color(0xFFC6361D),
    strengthWeak = Color(0xFFBA1A1A),
    strengthFair = Color(0xFFB35C00),
    strengthGood = Color(0xFF006A6A),
    strengthStrong = Color(0xFF146C2E),
    otpWarning = Color(0xFFD84315),
    hardwareBadgeContainer = Color(0xFFD7F2EE),
    hardwareBadgeContent = Color(0xFF004F4F),
    diffAdd = Color(0xFF146C2E),
    diffDelete = Color(0xFFBA1A1A),
    diffModify = Color(0xFFB35C00),
    oledCardBorder = VetraOledTokens.oledBorderLow,
    oledChromeBorder = VetraOledTokens.oledBorderHigh,
)

val DarkVetraExtendedColors = VetraExtendedColors(
    passwordLetter = Color(0xFFE4EAEB),
    passwordDigit = Color(0xFF7CC4FF),
    passwordSymbol = Color(0xFFFF8A65),
    strengthWeak = Color(0xFFFFB4AB),
    strengthFair = Color(0xFFFFB74D),
    strengthGood = Color(0xFF4CDADA),
    strengthStrong = Color(0xFF6DD58C),
    otpWarning = Color(0xFFFF7043),
    hardwareBadgeContainer = Color(0xFF0A3838),
    hardwareBadgeContent = Color(0xFF8EF4F4),
    diffAdd = Color(0xFF6DD58C),
    diffDelete = Color(0xFFFFB4AB),
    diffModify = Color(0xFFFFB74D),
    oledCardBorder = VetraOledTokens.oledBorderLow,
    oledChromeBorder = VetraOledTokens.oledBorderHigh,
)

val LocalVetraExtendedColors = staticCompositionLocalOf { LightVetraExtendedColors }

fun ColorScheme.withOledPureBlack(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceDim = Color(0xFF000000),
    scrim = Color(0xFF000000),
    onBackground = Color(0xFFF3F6FA),
    onSurface = Color(0xFFF3F6FA),
    onSurfaceVariant = Color(0xFFC8D0DC),
    outline = Color(0xFF7B8989),
    outlineVariant = VetraOledTokens.oledBorderLow,
    surfaceContainerLowest = Color(0xFF060909),
    surfaceContainerLow = Color(0xFF0D1111),
    surfaceContainer = Color(0xFF151B1B),
    surfaceContainerHigh = Color(0xFF1E2626),
    surfaceContainerHighest = Color(0xFF273131),
)

internal fun ColorScheme.withAmoledBlack(): ColorScheme = withOledPureBlack()
