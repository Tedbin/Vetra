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

/**
 * Semantic extended color tokens for password syntax highlighting (WCAG AA >= 4.5:1),
 * 4-tier strength indicators, TOTP final-5s warning, and hardware security badges.
 */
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
    primary = Color(0xFF006A6A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9CF1F0),
    onPrimaryContainer = Color(0xFF002020),
    secondary = Color(0xFF4A6363),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8E7),
    onSecondaryContainer = Color(0xFF051F1F),
    tertiary = Color(0xFF4B607C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD3E4FF),
    onTertiaryContainer = Color(0xFF041C35),
    background = Color(0xFFF4FBF9),
    onBackground = Color(0xFF161D1D),
    surface = Color(0xFFF4FBF9),
    onSurface = Color(0xFF161D1D),
    surfaceVariant = Color(0xFFDAE5E4),
    onSurfaceVariant = Color(0xFF3F4948),
    outline = Color(0xFF6F7979),
    outlineVariant = Color(0xFFBEC9C8),
)

internal val VetraTealDarkScheme = darkColorScheme(
    primary = Color(0xFF4CDADA),
    onPrimary = Color(0xFF003737),
    primaryContainer = Color(0xFF004F4F),
    onPrimaryContainer = Color(0xFF9CF1F0),
    secondary = Color(0xFFB0CCCB),
    onSecondary = Color(0xFF1B3534),
    secondaryContainer = Color(0xFF324B4B),
    onSecondaryContainer = Color(0xFFCCE8E7),
    tertiary = Color(0xFFB3C8E8),
    onTertiary = Color(0xFF1C314B),
    tertiaryContainer = Color(0xFF334863),
    onTertiaryContainer = Color(0xFFD3E4FF),
    background = Color(0xFF0E1515),
    onBackground = Color(0xFFDDE4E3),
    surface = Color(0xFF0E1515),
    onSurface = Color(0xFFDDE4E3),
    surfaceVariant = Color(0xFF3F4948),
    onSurfaceVariant = Color(0xFFBEC9C8),
    outline = Color(0xFF889392),
    outlineVariant = Color(0xFF3F4948),
)

internal val ObsidianIndigoLightScheme = lightColorScheme(
    primary = Color(0xFF3949AB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDEE0FF),
    onPrimaryContainer = Color(0xFF00105C),
    secondary = Color(0xFF5A5D72),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFE1F9),
    onSecondaryContainer = Color(0xFF171A2C),
    tertiary = Color(0xFF77536D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD7F2),
    onTertiaryContainer = Color(0xFF2D1228),
)

internal val ObsidianIndigoDarkScheme = darkColorScheme(
    primary = Color(0xFFBAC3FF),
    onPrimary = Color(0xFF0D2178),
    primaryContainer = Color(0xFF20338F),
    onPrimaryContainer = Color(0xFFDEE0FF),
    secondary = Color(0xFFC3C5DD),
    onSecondary = Color(0xFF2C2F42),
    secondaryContainer = Color(0xFF424659),
    onSecondaryContainer = Color(0xFFDFE1F9),
    tertiary = Color(0xFFE6BAD8),
    onTertiary = Color(0xFF44263E),
    tertiaryContainer = Color(0xFF5D3C55),
    onTertiaryContainer = Color(0xFFFFD7F2),
)

internal val AmberVaultLightScheme = lightColorScheme(
    primary = Color(0xFF8B5000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCBE),
    onPrimaryContainer = Color(0xFF2C1600),
    secondary = Color(0xFF725A42),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDCBE),
    onSecondaryContainer = Color(0xFF291806),
    tertiary = Color(0xFF58633A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCE8B4),
    onTertiaryContainer = Color(0xFF161F01),
)

internal val AmberVaultDarkScheme = darkColorScheme(
    primary = Color(0xFFFFB870),
    onPrimary = Color(0xFF4A2800),
    primaryContainer = Color(0xFF693C00),
    onPrimaryContainer = Color(0xFFFFDCBE),
    secondary = Color(0xFFE1C1A4),
    onSecondary = Color(0xFF402C18),
    secondaryContainer = Color(0xFF59422C),
    onSecondaryContainer = Color(0xFFFFDCBE),
    tertiary = Color(0xFFC0CC9A),
    onTertiary = Color(0xFF2B3410),
    tertiaryContainer = Color(0xFF414B24),
    onTertiaryContainer = Color(0xFFDCE8B4),
)

internal val RoseQuartzLightScheme = lightColorScheme(
    primary = Color(0xFF984061),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E2),
    onPrimaryContainer = Color(0xFF3E001D),
    secondary = Color(0xFF74565F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD9E2),
    onSecondaryContainer = Color(0xFF2B151C),
    tertiary = Color(0xFF7C5635),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDCC1),
    onTertiaryContainer = Color(0xFF2E1500),
)

internal val RoseQuartzDarkScheme = darkColorScheme(
    primary = Color(0xFFFFB0C8),
    onPrimary = Color(0xFF5E1133),
    primaryContainer = Color(0xFF7B2949),
    onPrimaryContainer = Color(0xFFFFD9E2),
    secondary = Color(0xFFE3BDC6),
    onSecondary = Color(0xFF422931),
    secondaryContainer = Color(0xFF5B3F47),
    onSecondaryContainer = Color(0xFFFFD9E2),
    tertiary = Color(0xFFEFBD94),
    onTertiary = Color(0xFF48290C),
    tertiaryContainer = Color(0xFF623F20),
    onTertiaryContainer = Color(0xFFFFDCC1),
)

/**
 * Applies true AMOLED pure-black background while preserving 3-tier card container hierarchy
 * (`#0B0E13` -> `#12161E` -> `#1A202B`) for crisp depth on OLED panels.
 */
internal fun ColorScheme.withAmoledBlack(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0E13),
    surfaceContainer = Color(0xFF12161E),
    surfaceContainerHigh = Color(0xFF1A202B),
    surfaceContainerHighest = Color(0xFF232B38),
)
