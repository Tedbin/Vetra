package dev.tedbin.vetra.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.pow

enum class VetraThemeMode {
    SYSTEM, LIGHT, DARK;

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
    OCEAN_BLUE,
    SUNSET_ORANGE,
    FOREST_GREEN,
    TECH_PURPLE,
    BLACK_MAMBA,
    GREY_STYLE,
    ;

    companion object {
        fun fromStored(value: String?): VetraColorPalette =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: DYNAMIC_MONET
    }
}

enum class VetraCatppuccinFlavor(val isDarkFlavor: Boolean) {
    LATTE(false), FRAPPE(true), MACCHIATO(true), MOCHA(true);

    companion object {
        fun fromStored(value: String?): VetraCatppuccinFlavor? =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

enum class VetraSeedColor(
    val swatch: Color,
    val lightPrimary: Color, val lightOnPrimary: Color,
    val lightPrimaryContainer: Color, val lightOnPrimaryContainer: Color,
    val darkPrimary: Color, val darkOnPrimary: Color,
    val darkPrimaryContainer: Color, val darkOnPrimaryContainer: Color,
) {
    TEAL(
        Color(0xFF00897B),
        Color(0xFF006A6A), Color(0xFFFFFFFF), Color(0xFF9CF1F0), Color(0xFF002020),
        Color(0xFF4CDADA), Color(0xFF003737), Color(0xFF004F4F), Color(0xFF9CF1F0),
    ),
    SAPPHIRE(
        Color(0xFF1E88E5),
        Color(0xFF1B5FA7), Color(0xFFFFFFFF), Color(0xFFD4E3FF), Color(0xFF001C3A),
        Color(0xFFA5C8FF), Color(0xFF00315E), Color(0xFF004785), Color(0xFFD4E3FF),
    ),
    MAUVE(
        Color(0xFF8E24AA),
        Color(0xFF6F43C0), Color(0xFFFFFFFF), Color(0xFFEBDCFF), Color(0xFF250059),
        Color(0xFFD3BBFF), Color(0xFF3E0E8D), Color(0xFF5629A7), Color(0xFFEBDCFF),
    ),
    PEACH(
        Color(0xFFFB8C00),
        Color(0xFF9A4500), Color(0xFFFFFFFF), Color(0xFFFFDBC7), Color(0xFF321200),
        Color(0xFFFFB68A), Color(0xFF532200), Color(0xFF753400), Color(0xFFFFDBC7),
    ),
    ROSE(
        Color(0xFFD81B60),
        Color(0xFF9F3B61), Color(0xFFFFFFFF), Color(0xFFFFD9E3), Color(0xFF3E001E),
        Color(0xFFFFB0C9), Color(0xFF620E33), Color(0xFF81244A), Color(0xFFFFD9E3),
    );

    companion object {
        fun fromStored(value: String?): VetraSeedColor? =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

private data class SeedSecondaryTertiaryRoles(
    val lightSecondary: Color, val lightOnSecondary: Color,
    val lightSecondaryContainer: Color, val lightOnSecondaryContainer: Color,
    val lightTertiary: Color, val lightOnTertiary: Color,
    val lightTertiaryContainer: Color, val lightOnTertiaryContainer: Color,
    val darkSecondary: Color, val darkOnSecondary: Color,
    val darkSecondaryContainer: Color, val darkOnSecondaryContainer: Color,
    val darkTertiary: Color, val darkOnTertiary: Color,
    val darkTertiaryContainer: Color, val darkOnTertiaryContainer: Color,
)

private fun VetraSeedColor.semanticAccents(): SeedSecondaryTertiaryRoles = when (this) {
    VetraSeedColor.TEAL -> SeedSecondaryTertiaryRoles(
        Color(0xFF4A6363), Color(0xFFFFFFFF), Color(0xFFCCE8E7), Color(0xFF051F1F),
        Color(0xFF4B607C), Color(0xFFFFFFFF), Color(0xFFD3E4FF), Color(0xFF041C35),
        Color(0xFFB0CCCB), Color(0xFF1B3534), Color(0xFF324B4B), Color(0xFFCCE8E7),
        Color(0xFFB3C8E8), Color(0xFF1C314B), Color(0xFF334863), Color(0xFFD3E4FF),
    )
    VetraSeedColor.SAPPHIRE -> SeedSecondaryTertiaryRoles(
        Color(0xFF545F71), Color(0xFFFFFFFF), Color(0xFFD8E3F8), Color(0xFF111C2B),
        Color(0xFF6D5677), Color(0xFFFFFFFF), Color(0xFFF6D9FF), Color(0xFF261430),
        Color(0xFFBCC7DC), Color(0xFF263141), Color(0xFF3D4758), Color(0xFFD8E3F8),
        Color(0xFFD9BDE3), Color(0xFF3D2946), Color(0xFF543F5E), Color(0xFFF6D9FF),
    )
    VetraSeedColor.MAUVE -> SeedSecondaryTertiaryRoles(
        Color(0xFF635B70), Color(0xFFFFFFFF), Color(0xFFE9DEF8), Color(0xFF1F182B),
        Color(0xFF7E5260), Color(0xFFFFFFFF), Color(0xFFFFD9E3), Color(0xFF31101D),
        Color(0xFFCDC2DB), Color(0xFF342D40), Color(0xFF4B4358), Color(0xFFE9DEF8),
        Color(0xFFF0B7C8), Color(0xFF4A2532), Color(0xFF643B48), Color(0xFFFFD9E3),
    )
    VetraSeedColor.PEACH -> SeedSecondaryTertiaryRoles(
        Color(0xFF765848), Color(0xFFFFFFFF), Color(0xFFFFDBC7), Color(0xFF2B160A),
        Color(0xFF636032), Color(0xFFFFFFFF), Color(0xFFEAE5AB), Color(0xFF1E1C00),
        Color(0xFFE6BEAA), Color(0xFF432B1D), Color(0xFF5C4132), Color(0xFFFFDBC7),
        Color(0xFFCEC991), Color(0xFF343208), Color(0xFF4B481D), Color(0xFFEAE5AB),
    )
    VetraSeedColor.ROSE -> SeedSecondaryTertiaryRoles(
        Color(0xFF74565F), Color(0xFFFFFFFF), Color(0xFFFFD9E3), Color(0xFF2B151C),
        Color(0xFF7C5635), Color(0xFFFFFFFF), Color(0xFFFFDCC1), Color(0xFF2E1500),
        Color(0xFFE3BDC7), Color(0xFF422931), Color(0xFF5B3F47), Color(0xFFFFD9E3),
        Color(0xFFEFBD94), Color(0xFF48290C), Color(0xFF623F20), Color(0xFFFFDCC1),
    )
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

/** AMOLED pure-black border tokens for dark surface separation. */
@Immutable
object VetraOledTokens {
    val oledBorderLow: Color = Color(0xFF222B2B)
    val oledBorderHigh: Color = Color(0xFF2A3636)
    val oledBorderWidth: Dp = 1.dp
}

val oledBorderLow: Color = VetraOledTokens.oledBorderLow
val oledBorderHigh: Color = VetraOledTokens.oledBorderHigh

/**
 * Derives a complete linked set of primary, secondary, tertiary, inversePrimary, and surfaceTint
 * roles from [seed] so custom seeds never collide with leftover base-palette accents.
 */
fun ColorScheme.withSeedColor(seed: VetraSeedColor, isDark: Boolean): ColorScheme {
    val accents = seed.semanticAccents()
    val resolvedPrimary = if (isDark) seed.darkPrimary else seed.lightPrimary
    val resolvedInversePrimary = if (isDark) seed.lightPrimary else seed.darkPrimary
    return copy(
        primary = resolvedPrimary,
        onPrimary = if (isDark) seed.darkOnPrimary else seed.lightOnPrimary,
        primaryContainer = if (isDark) seed.darkPrimaryContainer else seed.lightPrimaryContainer,
        onPrimaryContainer = if (isDark) seed.darkOnPrimaryContainer else seed.lightOnPrimaryContainer,
        inversePrimary = resolvedInversePrimary,
        surfaceTint = resolvedPrimary,
        secondary = if (isDark) accents.darkSecondary else accents.lightSecondary,
        onSecondary = if (isDark) accents.darkOnSecondary else accents.lightOnSecondary,
        secondaryContainer = if (isDark) accents.darkSecondaryContainer else accents.lightSecondaryContainer,
        onSecondaryContainer = if (isDark) accents.darkOnSecondaryContainer else accents.lightOnSecondaryContainer,
        tertiary = if (isDark) accents.darkTertiary else accents.lightTertiary,
        onTertiary = if (isDark) accents.darkOnTertiary else accents.lightOnTertiary,
        tertiaryContainer = if (isDark) accents.darkTertiaryContainer else accents.lightTertiaryContainer,
        onTertiaryContainer = if (isDark) accents.darkOnTertiaryContainer else accents.lightOnTertiaryContainer,
    )
}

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
    return if (flavor.isDarkFlavor && oledPureBlack) {
        seeded.withOledPureBlack()
    } else {
        seeded.copy(surfaceTint = seeded.primary)
    }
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
        VetraColorPalette.DYNAMIC_MONET -> dynamicScheme ?: if (isDark) MonicaDefaultDarkScheme else MonicaDefaultLightScheme
        VetraColorPalette.VETRA_TEAL -> if (isDark) VetraTealDarkScheme else VetraTealLightScheme
        VetraColorPalette.OBSIDIAN_INDIGO -> if (isDark) ObsidianIndigoDarkScheme else ObsidianIndigoLightScheme
        VetraColorPalette.AMBER_VAULT -> if (isDark) AmberVaultDarkScheme else AmberVaultLightScheme
        VetraColorPalette.ROSE_QUARTZ -> if (isDark) RoseQuartzDarkScheme else RoseQuartzLightScheme
        VetraColorPalette.OCEAN_BLUE -> if (isDark) OceanBlueDarkScheme else OceanBlueLightScheme
        VetraColorPalette.SUNSET_ORANGE -> if (isDark) SunsetOrangeDarkScheme else SunsetOrangeLightScheme
        VetraColorPalette.FOREST_GREEN -> if (isDark) ForestGreenDarkScheme else ForestGreenLightScheme
        VetraColorPalette.TECH_PURPLE -> if (isDark) TechPurpleDarkScheme else TechPurpleLightScheme
        VetraColorPalette.BLACK_MAMBA -> if (isDark) BlackMambaDarkScheme else BlackMambaLightScheme
        VetraColorPalette.GREY_STYLE -> if (isDark) GreyStyleDarkScheme else GreyStyleLightScheme
    }
    val seeded = seedColor?.let { base.withSeedColor(it, isDark = isDark) } ?: base
    return if (isDark && oledPureBlack) {
        seeded.withOledPureBlack()
    } else {
        seeded.copy(surfaceTint = seeded.primary)
    }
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
    passwordLetter = Color(0xFF171D1E), passwordDigit = Color(0xFF0057B8), passwordSymbol = Color(0xFFC6361D),
    strengthWeak = Color(0xFFBA1A1A), strengthFair = Color(0xFFB35C00),
    strengthGood = Color(0xFF006A6A), strengthStrong = Color(0xFF146C2E),
    otpWarning = Color(0xFFD84315),
    hardwareBadgeContainer = Color(0xFFD7F2EE), hardwareBadgeContent = Color(0xFF004F4F),
    diffAdd = Color(0xFF146C2E), diffDelete = Color(0xFFBA1A1A), diffModify = Color(0xFFB35C00),
)

val DarkVetraExtendedColors = VetraExtendedColors(
    passwordLetter = Color(0xFFE4EAEB), passwordDigit = Color(0xFF7CC4FF), passwordSymbol = Color(0xFFFF8A65),
    strengthWeak = Color(0xFFFFB4AB), strengthFair = Color(0xFFFFB74D),
    strengthGood = Color(0xFF4CDADA), strengthStrong = Color(0xFF6DD58C),
    otpWarning = Color(0xFFFF7043),
    hardwareBadgeContainer = Color(0xFF0A3838), hardwareBadgeContent = Color(0xFF8EF4F4),
    diffAdd = Color(0xFF6DD58C), diffDelete = Color(0xFFFFB4AB), diffModify = Color(0xFFFFB74D),
)

val LocalVetraExtendedColors = staticCompositionLocalOf { LightVetraExtendedColors }

/**
 * Applies Monica Pass's neutral CIELAB grayscale OLED pure-black surface ladder
 * (`Theme.kt:913-929`: `#000000` background/surface/surfaceDim, neutral gray `Lowest..Highest`,
 * `inverseSurface = #F2F2F2`).
 */
fun ColorScheme.withOledPureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = labGrayTone(8),
    surfaceContainerLow = labGrayTone(13),
    surfaceContainer = labGrayTone(14),
    surfaceContainerHigh = labGrayTone(15),
    surfaceContainerHighest = labGrayTone(16),
    surfaceBright = labGrayTone(19),
    surfaceVariant = labGrayTone(16),
    inverseSurface = Color(0xFFF2F2F2),
    outlineVariant = labGrayTone(29),
    scrim = Color.Black,
    surfaceTint = primary,
)

internal fun ColorScheme.withAmoledBlack(): ColorScheme = withOledPureBlack()

private fun labGrayTone(lStar: Int): Color {
    val l = lStar.toDouble().coerceIn(0.0, 100.0)
    val y = if (l > 8.0) {
        val fy = (l + 16.0) / 116.0
        fy * fy * fy
    } else {
        l / 903.2962962962963
    }
    val srgb = if (y <= 0.0031308) {
        12.92 * y
    } else {
        1.055 * y.pow(1.0 / 2.4) - 0.055
    }.coerceIn(0.0, 1.0).toFloat()
    return Color(red = srgb, green = srgb, blue = srgb, alpha = 1f)
}
