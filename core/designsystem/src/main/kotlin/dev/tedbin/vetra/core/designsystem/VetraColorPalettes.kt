package dev.tedbin.vetra.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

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
)

val LocalVetraExtendedColors = staticCompositionLocalOf { LightVetraExtendedColors }

internal val VetraTealLightScheme = lightColorScheme(
    primary = Color(0xFF006A6A), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9CF1F0), onPrimaryContainer = Color(0xFF002020),
    secondary = Color(0xFF4A6363), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8E7), onSecondaryContainer = Color(0xFF051F1F),
    tertiary = Color(0xFF4B607C), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD3E4FF), onTertiaryContainer = Color(0xFF041C35),
    background = Color(0xFFF4FBF9), onBackground = Color(0xFF161D1D),
    surface = Color(0xFFF4FBF9), onSurface = Color(0xFF161D1D),
    surfaceVariant = Color(0xFFDAE5E4), onSurfaceVariant = Color(0xFF3F4948),
    outline = Color(0xFF6F7979), outlineVariant = Color(0xFFBEC9C8),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFEEF5F3),
    surfaceContainer = Color(0xFFE8EFEE), surfaceContainerHigh = Color(0xFFE3EAE8),
    surfaceContainerHighest = Color(0xFFDDE4E3),
)

internal val VetraTealDarkScheme = darkColorScheme(
    primary = Color(0xFF4CDADA), onPrimary = Color(0xFF003737),
    primaryContainer = Color(0xFF004F4F), onPrimaryContainer = Color(0xFF9CF1F0),
    secondary = Color(0xFFB0CCCB), onSecondary = Color(0xFF1B3534),
    secondaryContainer = Color(0xFF324B4B), onSecondaryContainer = Color(0xFFCCE8E7),
    tertiary = Color(0xFFB3C8E8), onTertiary = Color(0xFF1C314B),
    tertiaryContainer = Color(0xFF334863), onTertiaryContainer = Color(0xFFD3E4FF),
    background = Color(0xFF0E1515), onBackground = Color(0xFFDDE4E3),
    surface = Color(0xFF0E1515), onSurface = Color(0xFFDDE4E3),
    surfaceVariant = Color(0xFF3F4948), onSurfaceVariant = Color(0xFFBEC9C8),
    outline = Color(0xFF889392), outlineVariant = Color(0xFF3F4948),
    surfaceContainerLowest = Color(0xFF090F0F), surfaceContainerLow = Color(0xFF161D1D),
    surfaceContainer = Color(0xFF1A2121), surfaceContainerHigh = Color(0xFF252B2B),
    surfaceContainerHighest = Color(0xFF2F3636),
)

internal val ObsidianIndigoLightScheme = lightColorScheme(
    primary = Color(0xFF3949AB), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDEE0FF), onPrimaryContainer = Color(0xFF00105C),
    secondary = Color(0xFF5A5D72), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFE1F9), onSecondaryContainer = Color(0xFF171A2C),
    tertiary = Color(0xFF77536D), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD7F2), onTertiaryContainer = Color(0xFF2D1228),
    background = Color(0xFFFBF8FF), onBackground = Color(0xFF1B1B21),
    surface = Color(0xFFFBF8FF), onSurface = Color(0xFF1B1B21),
    surfaceVariant = Color(0xFFE3E1EC), onSurfaceVariant = Color(0xFF46464F),
    outline = Color(0xFF767680), outlineVariant = Color(0xFFC7C5D0),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF5F2FA),
    surfaceContainer = Color(0xFFEFEDF4), surfaceContainerHigh = Color(0xFFE9E7EF),
    surfaceContainerHighest = Color(0xFFE3E1E9),
)

internal val ObsidianIndigoDarkScheme = darkColorScheme(
    primary = Color(0xFFBAC3FF), onPrimary = Color(0xFF0D2178),
    primaryContainer = Color(0xFF20338F), onPrimaryContainer = Color(0xFFDEE0FF),
    secondary = Color(0xFFC3C5DD), onSecondary = Color(0xFF2C2F42),
    secondaryContainer = Color(0xFF424659), onSecondaryContainer = Color(0xFFDFE1F9),
    tertiary = Color(0xFFE6BAD8), onTertiary = Color(0xFF44263E),
    tertiaryContainer = Color(0xFF5D3C55), onTertiaryContainer = Color(0xFFFFD7F2),
    background = Color(0xFF121318), onBackground = Color(0xFFE3E1E9),
    surface = Color(0xFF121318), onSurface = Color(0xFFE3E1E9),
    surfaceVariant = Color(0xFF46464F), onSurfaceVariant = Color(0xFFC7C5D0),
    outline = Color(0xFF90909A), outlineVariant = Color(0xFF46464F),
    surfaceContainerLowest = Color(0xFF0D0E13), surfaceContainerLow = Color(0xFF1B1B21),
    surfaceContainer = Color(0xFF1F1F25), surfaceContainerHigh = Color(0xFF292A30),
    surfaceContainerHighest = Color(0xFF34343B),
)

internal val AmberVaultLightScheme = lightColorScheme(
    primary = Color(0xFF8B5000), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCBE), onPrimaryContainer = Color(0xFF2C1600),
    secondary = Color(0xFF725A42), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDCBE), onSecondaryContainer = Color(0xFF291806),
    tertiary = Color(0xFF58633A), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCE8B4), onTertiaryContainer = Color(0xFF161F01),
    background = Color(0xFFFFF8F4), onBackground = Color(0xFF221A14),
    surface = Color(0xFFFFF8F4), onSurface = Color(0xFF221A14),
    surfaceVariant = Color(0xFFF2DFD1), onSurfaceVariant = Color(0xFF51443A),
    outline = Color(0xFF837469), outlineVariant = Color(0xFFD5C3B5),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFF1E7),
    surfaceContainer = Color(0xFFFCEBE0), surfaceContainerHigh = Color(0xFFF6E5DA),
    surfaceContainerHighest = Color(0xFFF0DFD4),
)

internal val AmberVaultDarkScheme = darkColorScheme(
    primary = Color(0xFFFFB870), onPrimary = Color(0xFF4A2800),
    primaryContainer = Color(0xFF693C00), onPrimaryContainer = Color(0xFFFFDCBE),
    secondary = Color(0xFFE1C1A4), onSecondary = Color(0xFF402C18),
    secondaryContainer = Color(0xFF59422C), onSecondaryContainer = Color(0xFFFFDCBE),
    tertiary = Color(0xFFC0CC9A), onTertiary = Color(0xFF2B3410),
    tertiaryContainer = Color(0xFF414B24), onTertiaryContainer = Color(0xFFDCE8B4),
    background = Color(0xFF19120C), onBackground = Color(0xFFF0DFD4),
    surface = Color(0xFF19120C), onSurface = Color(0xFFF0DFD4),
    surfaceVariant = Color(0xFF51443A), onSurfaceVariant = Color(0xFFD5C3B5),
    outline = Color(0xFF9E8E81), outlineVariant = Color(0xFF51443A),
    surfaceContainerLowest = Color(0xFF140D07), surfaceContainerLow = Color(0xFF221A14),
    surfaceContainer = Color(0xFF261E18), surfaceContainerHigh = Color(0xFF312822),
    surfaceContainerHighest = Color(0xFF3C332C),
)

internal val RoseQuartzLightScheme = lightColorScheme(
    primary = Color(0xFF984061), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E2), onPrimaryContainer = Color(0xFF3E001D),
    secondary = Color(0xFF74565F), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD9E2), onSecondaryContainer = Color(0xFF2B151C),
    tertiary = Color(0xFF7C5635), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDCC1), onTertiaryContainer = Color(0xFF2E1500),
    background = Color(0xFFFFF8F8), onBackground = Color(0xFF22191C),
    surface = Color(0xFFFFF8F8), onSurface = Color(0xFF22191C),
    surfaceVariant = Color(0xFFF2DDE1), onSurfaceVariant = Color(0xFF514347),
    outline = Color(0xFF837377), outlineVariant = Color(0xFFD5C2C6),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFF0F2),
    surfaceContainer = Color(0xFFFAEAED), surfaceContainerHigh = Color(0xFFF5E4E7),
    surfaceContainerHighest = Color(0xFFEFDFE1),
)

internal val RoseQuartzDarkScheme = darkColorScheme(
    primary = Color(0xFFFFB0C8), onPrimary = Color(0xFF5E1133),
    primaryContainer = Color(0xFF7B2949), onPrimaryContainer = Color(0xFFFFD9E2),
    secondary = Color(0xFFE3BDC6), onSecondary = Color(0xFF422931),
    secondaryContainer = Color(0xFF5B3F47), onSecondaryContainer = Color(0xFFFFD9E2),
    tertiary = Color(0xFFEFBD94), onTertiary = Color(0xFF48290C),
    tertiaryContainer = Color(0xFF623F20), onTertiaryContainer = Color(0xFFFFDCC1),
    background = Color(0xFF191113), onBackground = Color(0xFFEFDFE1),
    surface = Color(0xFF191113), onSurface = Color(0xFFEFDFE1),
    surfaceVariant = Color(0xFF514347), onSurfaceVariant = Color(0xFFD5C2C6),
    outline = Color(0xFF9E8C90), outlineVariant = Color(0xFF514347),
    surfaceContainerLowest = Color(0xFF140C0E), surfaceContainerLow = Color(0xFF22191C),
    surfaceContainer = Color(0xFF261D20), surfaceContainerHigh = Color(0xFF31282A),
    surfaceContainerHighest = Color(0xFF3C3235),
)

internal val CatppuccinLatteScheme = lightColorScheme(
    primary = Color(0xFF1E66F5), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E5FF), onPrimaryContainer = Color(0xFF001A49),
    secondary = Color(0xFF8839EF), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEDD9FF), onSecondaryContainer = Color(0xFF2A0054),
    tertiary = Color(0xFF179299), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC5F2F5), onTertiaryContainer = Color(0xFF002022),
    background = Color(0xFFEFF1F5), onBackground = Color(0xFF4C4F69),
    surface = Color(0xFFEFF1F5), onSurface = Color(0xFF4C4F69),
    surfaceVariant = Color(0xFFDCE0E8), onSurfaceVariant = Color(0xFF5C5F77),
    outline = Color(0xFF8C8FA1), outlineVariant = Color(0xFFBCC0CC),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFE6E9EF),
    surfaceContainer = Color(0xFFDCE0E8), surfaceContainerHigh = Color(0xFFCCD0DA),
    surfaceContainerHighest = Color(0xFFBCC0CC),
)

private fun catppuccinDarkScheme(
    primary: Color, onPrimary: Color, primaryContainer: Color,
    secondary: Color, tertiary: Color,
    crust: Color, mantle: Color, base: Color, surface0: Color, surface1: Color, surface2: Color,
    text: Color, subtext: Color, overlay: Color,
): ColorScheme = darkColorScheme(
    primary = primary, onPrimary = onPrimary,
    primaryContainer = primaryContainer, onPrimaryContainer = text,
    secondary = secondary, onSecondary = crust,
    secondaryContainer = surface1, onSecondaryContainer = text,
    tertiary = tertiary, onTertiary = crust,
    tertiaryContainer = surface1, onTertiaryContainer = text,
    background = base, onBackground = text,
    surface = base, onSurface = text,
    surfaceVariant = surface0, onSurfaceVariant = subtext,
    outline = overlay, outlineVariant = surface1,
    surfaceContainerLowest = crust, surfaceContainerLow = mantle,
    surfaceContainer = surface0, surfaceContainerHigh = surface1,
    surfaceContainerHighest = surface2,
)

internal val CatppuccinFrappeScheme = catppuccinDarkScheme(
    primary = Color(0xFF8CAAEE), onPrimary = Color(0xFF1E2233), primaryContainer = Color(0xFF3B4B75),
    secondary = Color(0xFFCA9EE6), tertiary = Color(0xFF81C8BE),
    crust = Color(0xFF232634), mantle = Color(0xFF292C3C), base = Color(0xFF303446),
    surface0 = Color(0xFF414559), surface1 = Color(0xFF51576D), surface2 = Color(0xFF626880),
    text = Color(0xFFC6D0F5), subtext = Color(0xFFA5ADCE), overlay = Color(0xFF737994),
)

internal val CatppuccinMacchiatoScheme = catppuccinDarkScheme(
    primary = Color(0xFF8AADF4), onPrimary = Color(0xFF181926), primaryContainer = Color(0xFF364875),
    secondary = Color(0xFFC6A0F6), tertiary = Color(0xFF8BD5CA),
    crust = Color(0xFF181926), mantle = Color(0xFF1E2030), base = Color(0xFF24273A),
    surface0 = Color(0xFF363A4F), surface1 = Color(0xFF494D64), surface2 = Color(0xFF5B6078),
    text = Color(0xFFCAD3F5), subtext = Color(0xFFA5ADCB), overlay = Color(0xFF6E738D),
)

internal val CatppuccinMochaScheme = catppuccinDarkScheme(
    primary = Color(0xFF89B4FA), onPrimary = Color(0xFF11111B), primaryContainer = Color(0xFF2D4373),
    secondary = Color(0xFFCBA6F7), tertiary = Color(0xFF94E2D5),
    crust = Color(0xFF11111B), mantle = Color(0xFF181825), base = Color(0xFF1E1E2E),
    surface0 = Color(0xFF313244), surface1 = Color(0xFF45475A), surface2 = Color(0xFF585B70),
    text = Color(0xFFCDD6F4), subtext = Color(0xFFA6ADC8), overlay = Color(0xFF6C7086),
)

fun ColorScheme.withOledPureBlack(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceDim = Color(0xFF000000),
    scrim = Color(0xFF000000),
    onBackground = Color(0xFFF3F6FA),
    onSurface = Color(0xFFF3F6FA),
    onSurfaceVariant = Color(0xFFC8D0DC),
    outline = Color(0xFF7B8596),
    outlineVariant = Color(0xFF343D4B),
    surfaceContainerLowest = Color(0xFF080A0E),
    surfaceContainerLow = Color(0xFF11141B),
    surfaceContainer = Color(0xFF171C25),
    surfaceContainerHigh = Color(0xFF1F2530),
    surfaceContainerHighest = Color(0xFF28303E),
)

internal fun ColorScheme.withAmoledBlack(): ColorScheme = withOledPureBlack()
