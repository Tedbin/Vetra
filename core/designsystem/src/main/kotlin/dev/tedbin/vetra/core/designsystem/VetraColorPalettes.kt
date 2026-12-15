package dev.tedbin.vetra.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

enum class VetraThemeMode {
    SYSTEM, LIGHT, DARK;

    companion object {
        fun fromStored(value: String?): VetraThemeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

enum class VetraColorPalette {
    DYNAMIC_MONET, VETRA_TEAL, OBSIDIAN_INDIGO, AMBER_VAULT, ROSE_QUARTZ;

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
    return if (flavor.isDarkFlavor) {
        if (oledPureBlack) seeded.withOledPureBlack() else seeded.enforceDarkMonotonicLadder()
    } else {
        seeded.enforceLightCanvasContrast()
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
        VetraColorPalette.DYNAMIC_MONET -> dynamicScheme ?: if (isDark) VetraTealDarkScheme else VetraTealLightScheme
        VetraColorPalette.VETRA_TEAL -> if (isDark) VetraTealDarkScheme else VetraTealLightScheme
        VetraColorPalette.OBSIDIAN_INDIGO -> if (isDark) ObsidianIndigoDarkScheme else ObsidianIndigoLightScheme
        VetraColorPalette.AMBER_VAULT -> if (isDark) AmberVaultDarkScheme else AmberVaultLightScheme
        VetraColorPalette.ROSE_QUARTZ -> if (isDark) RoseQuartzDarkScheme else RoseQuartzLightScheme
    }
    val seeded = seedColor?.let { base.withSeedColor(it, isDark = isDark) } ?: base
    return if (isDark) {
        if (oledPureBlack) seeded.withOledPureBlack() else seeded.enforceDarkMonotonicLadder()
    } else {
        seeded.enforceLightCanvasContrast()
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
 * Applies true-black (`#000000`) OLED canvas and a strictly monotonic, hue-matched surface
 * container ladder (`background < surfaceContainerLowest < ... < surfaceContainerHighest`).
 */
fun ColorScheme.withOledPureBlack(): ColorScheme {
    val (hue, sourceSat) = primary.extractHueAndSaturation()
    val tintSat = if (sourceSat < 0.05f) 0f else 0.14f
    val outlineSat = if (sourceSat < 0.05f) 0f else 0.16f
    val fgSat = if (sourceSat < 0.05f) 0f else 0.10f
    return copy(
        background = Color(0xFF000000), surface = Color(0xFF000000),
        surfaceDim = Color(0xFF000000), scrim = Color(0xFF000000), surfaceTint = primary,
        onBackground = hslToColor(hue, fgSat, 0.95f), onSurface = hslToColor(hue, fgSat, 0.95f),
        onSurfaceVariant = hslToColor(hue, fgSat, 0.78f),
        inverseSurface = hslToColor(hue, fgSat, 0.92f), inverseOnSurface = hslToColor(hue, tintSat, 0.12f),
        outline = hslToColor(hue, outlineSat, 0.54f), outlineVariant = hslToColor(hue, outlineSat, 0.28f),
        surfaceContainerLowest = hslToColor(hue, tintSat, 0.035f),
        surfaceContainerLow = hslToColor(hue, tintSat, 0.065f),
        surfaceContainer = hslToColor(hue, tintSat, 0.100f),
        surfaceContainerHigh = hslToColor(hue, tintSat, 0.140f),
        surfaceContainerHighest = hslToColor(hue, tintSat, 0.185f),
        surfaceBright = hslToColor(hue, tintSat, 0.230f),
    )
}

internal fun ColorScheme.withAmoledBlack(): ColorScheme = withOledPureBlack()

/**
 * Guarantees Light mode (including Dynamic Monet) separates pure/near-white foreground cards
 * (`surfaceContainerLowest`) from a distinctly tinted canvas without inverting `surfaceContainerLow`
 * against `surfaceContainer`.
 */
internal fun ColorScheme.enforceLightCanvasContrast(): ColorScheme {
    val cardSurface = if (surfaceContainerLowest.luminance() >= 0.96f) surfaceContainerLowest else Color(0xFFFFFFFF)
    if (cardSurface.luminance() - background.luminance() >= 0.045f) {
        val lowSurface = if (surfaceContainerLow.luminance() > surfaceContainer.luminance()) {
            surfaceContainerLow
        } else {
            lerp(cardSurface, surfaceContainer, 0.45f)
        }
        return copy(surfaceContainerLowest = cardSurface, surfaceContainerLow = lowSurface, surfaceTint = primary)
    }
    val tintedCanvas = if (cardSurface.luminance() - surfaceContainer.luminance() >= 0.045f) {
        surfaceContainer
    } else {
        lerp(background, surfaceVariant, 0.45f)
    }
    return copy(
        background = tintedCanvas, surface = tintedCanvas,
        surfaceContainerLowest = cardSurface,
        surfaceContainerLow = lerp(cardSurface, tintedCanvas, 0.35f),
        surfaceTint = primary,
    )
}

/**
 * Strictly enforces the Dark mode monotonic M3 surface container luminance ladder
 * (`background < surfaceContainerLowest < ... < surfaceContainerHighest`) with zero inversion.
 */
internal fun ColorScheme.enforceDarkMonotonicLadder(): ColorScheme {
    val ladder = listOf(
        background.luminance(), surfaceContainerLowest.luminance(), surfaceContainerLow.luminance(),
        surfaceContainer.luminance(), surfaceContainerHigh.luminance(), surfaceContainerHighest.luminance(),
    )
    if ((0 until ladder.lastIndex).all { ladder[it] < ladder[it + 1] }) return copy(surfaceTint = primary)
    val (hue, sourceSat) = primary.extractHueAndSaturation()
    val tintSat = if (sourceSat < 0.05f) 0f else 0.14f
    val canvas = hslToColor(hue, tintSat, 0.055f)
    return copy(
        background = canvas, surface = canvas, surfaceDim = canvas, surfaceTint = primary,
        surfaceContainerLowest = hslToColor(hue, tintSat, 0.080f),
        surfaceContainerLow = hslToColor(hue, tintSat, 0.110f),
        surfaceContainer = hslToColor(hue, tintSat, 0.145f),
        surfaceContainerHigh = hslToColor(hue, tintSat, 0.185f),
        surfaceContainerHighest = hslToColor(hue, tintSat, 0.230f),
        surfaceBright = hslToColor(hue, tintSat, 0.270f),
    )
}

private fun Color.extractHueAndSaturation(): Pair<Float, Float> {
    val maxC = maxOf(red, green, blue)
    val minC = minOf(red, green, blue)
    val delta = maxC - minC
    val l = (maxC + minC) * 0.5f
    if (delta < 1e-5f) return 0f to 0f
    val s = delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-5f)
    val rawHue = when (maxC) {
        red -> ((green - blue) / delta) % 6f
        green -> ((blue - red) / delta) + 2f
        else -> ((red - green) / delta) + 4f
    }
    return (((rawHue * 60f) + 360f) % 360f) to s.coerceIn(0f, 1f)
}

private fun hslToColor(hue: Float, saturation: Float, lightness: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c * 0.5f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color((r1 + m).coerceIn(0f, 1f), (g1 + m).coerceIn(0f, 1f), (b1 + m).coerceIn(0f, 1f), 1f)
}
