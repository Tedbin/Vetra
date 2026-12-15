package dev.tedbin.vetra.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private val MonicaErrorLight = Color(0xFFBA1A1A)
private val MonicaOnErrorLight = Color(0xFFFFFFFF)
private val MonicaErrorContainerLight = Color(0xFFFFDAD6)
private val MonicaOnErrorContainerLight = Color(0xFF410002)

private val MonicaErrorDark = Color(0xFFFFB4AB)
private val MonicaOnErrorDark = Color(0xFF690005)
private val MonicaErrorContainerDark = Color(0xFF93000A)
private val MonicaOnErrorContainerDark = Color(0xFFFFDAD6)

/** Monica Pass default Material 3 Purple Light fallback scheme. */
internal val MonicaDefaultLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF6650A4),
    secondary = Color(0xFF625B71),
    tertiary = Color(0xFF7D5260),
    background = Color(0xFFFEF7FF),
    surface = Color(0xFFFEF7FF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F2FA),
    surfaceContainer = Color(0xFFF3EDF7),
    surfaceContainerHigh = Color(0xFFECE6F0),
    surfaceContainerHighest = Color(0xFFE6E0E9),
)

/** Monica Pass default Material 3 Purple Dark fallback scheme. */
internal val MonicaDefaultDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    secondary = Color(0xFFCCC2DC),
    tertiary = Color(0xFFEFB8C8),
    background = Color(0xFF141218),
    surface = Color(0xFF141218),
    surfaceContainerLowest = Color(0xFF0F0D13),
    surfaceContainerLow = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFF211F26),
    surfaceContainerHigh = Color(0xFF2B2930),
    surfaceContainerHighest = Color(0xFF36343B),
)

internal val OceanBlueLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF1565C0), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3F2FD), onPrimaryContainer = Color(0xFF0D47A1),
    secondary = Color(0xFF4FC3F7), onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFFE1F5FE), onSecondaryContainer = Color(0xFF0288D1),
    tertiary = Color(0xFF80DEEA), onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFFE0F7FA), onTertiaryContainer = Color(0xFF00ACC1),
    error = MonicaErrorLight, onError = MonicaOnErrorLight,
    errorContainer = MonicaErrorContainerLight, onErrorContainer = MonicaOnErrorContainerLight,
    background = Color(0xFFF8FBFE), onBackground = Color(0xFF1A202C),
    surface = Color(0xFFF8FBFE), onSurface = Color(0xFF1A202C),
    surfaceVariant = Color(0xFFE1EBF5), onSurfaceVariant = Color(0xFF455A64),
    outline = Color(0xFF90A4AE), outlineVariant = Color(0xFFCFD8DC),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF3F8FD),
    surfaceContainer = Color(0xFFEDF4FA), surfaceContainerHigh = Color(0xFFE5EEF6),
    surfaceContainerHighest = Color(0xFFDDE8F2),
)

internal val OceanBlueDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF90CAF9), onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF004A77), onPrimaryContainer = Color(0xFFCFE6FF),
    secondary = Color(0xFF81D4FA), onSecondary = Color(0xFF003548),
    secondaryContainer = Color(0xFF00496B), onSecondaryContainer = Color(0xFFB3E5FC),
    tertiary = Color(0xFFB2EBF2), onTertiary = Color(0xFF003843),
    tertiaryContainer = Color(0xFF005662), onTertiaryContainer = Color(0xFFE0F7FA),
    error = MonicaErrorDark, onError = MonicaOnErrorDark,
    errorContainer = MonicaErrorContainerDark, onErrorContainer = MonicaOnErrorContainerDark,
    background = Color(0xFF0E1419), onBackground = Color(0xFFE1E2E5),
    surface = Color(0xFF0E1419), onSurface = Color(0xFFE1E2E5),
    surfaceVariant = Color(0xFF41484D), onSurfaceVariant = Color(0xFFC1C7CE),
    outline = Color(0xFF8B9198), outlineVariant = Color(0xFF41484D),
    surfaceContainerLowest = Color(0xFF090E12), surfaceContainerLow = Color(0xFF161D23),
    surfaceContainer = Color(0xFF1A2229), surfaceContainerHigh = Color(0xFF242D34),
    surfaceContainerHighest = Color(0xFF2F3840),
)

internal val SunsetOrangeLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFFFF7043), onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFFFFE0D6), onPrimaryContainer = Color(0xFFE64A19),
    secondary = Color(0xFFFFAB40), onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFFFFECCC), onSecondaryContainer = Color(0xFFFF8F00),
    tertiary = Color(0xFFFFCC80), onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFFFFF3E0), onTertiaryContainer = Color(0xFFFFB74D),
    error = MonicaErrorLight, onError = MonicaOnErrorLight,
    errorContainer = MonicaErrorContainerLight, onErrorContainer = MonicaOnErrorContainerLight,
    background = Color(0xFFFFF8F2), onBackground = Color(0xFF2C1A12),
    surface = Color(0xFFFFF8F2), onSurface = Color(0xFF2C1A12),
    surfaceVariant = Color(0xFFF5E6E0), onSurfaceVariant = Color(0xFF8D6E63),
    outline = Color(0xFFBCAAA4), outlineVariant = Color(0xFFD7CCC8),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFF3EB),
    surfaceContainer = Color(0xFFFCEDE4), surfaceContainerHigh = Color(0xFFF6E4DA),
    surfaceContainerHighest = Color(0xFFF0DBD0),
)

internal val SunsetOrangeDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFFFAB91), onPrimary = Color(0xFF5D2000),
    primaryContainer = Color(0xFF8A3000), onPrimaryContainer = Color(0xFFFFDACE),
    secondary = Color(0xFFFFCC80), onSecondary = Color(0xFF4D3200),
    secondaryContainer = Color(0xFF6F4700), onSecondaryContainer = Color(0xFFFFE0B2),
    tertiary = Color(0xFFFFE082), onTertiary = Color(0xFF4A3700),
    tertiaryContainer = Color(0xFF6B5300), onTertiaryContainer = Color(0xFFFFECB3),
    error = MonicaErrorDark, onError = MonicaOnErrorDark,
    errorContainer = MonicaErrorContainerDark, onErrorContainer = MonicaOnErrorContainerDark,
    background = Color(0xFF1A120E), onBackground = Color(0xFFECE0DB),
    surface = Color(0xFF1A120E), onSurface = Color(0xFFECE0DB),
    surfaceVariant = Color(0xFF52443D), onSurfaceVariant = Color(0xFFD6C4BB),
    outline = Color(0xFF9F8E86), outlineVariant = Color(0xFF52443D),
    surfaceContainerLowest = Color(0xFF130C09), surfaceContainerLow = Color(0xFF221A15),
    surfaceContainer = Color(0xFF271E19), surfaceContainerHigh = Color(0xFF322823),
    surfaceContainerHighest = Color(0xFF3D332D),
)

internal val ForestGreenLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF2E7D32), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8F5E9), onPrimaryContainer = Color(0xFF1B5E20),
    secondary = Color(0xFF66BB6A), onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFFE8F5E9), onSecondaryContainer = Color(0xFF388E3C),
    tertiary = Color(0xFF81C784), onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFFF1F8E9), onTertiaryContainer = Color(0xFF4CAF50),
    error = MonicaErrorLight, onError = MonicaOnErrorLight,
    errorContainer = MonicaErrorContainerLight, onErrorContainer = MonicaOnErrorContainerLight,
    background = Color(0xFFF9FBF8), onBackground = Color(0xFF1C251C),
    surface = Color(0xFFF9FBF8), onSurface = Color(0xFF1C251C),
    surfaceVariant = Color(0xFFE6EDE6), onSurfaceVariant = Color(0xFF546854),
    outline = Color(0xFF8CA38C), outlineVariant = Color(0xFFCBD7CB),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF3F7F2),
    surfaceContainer = Color(0xFFEDF2EC), surfaceContainerHigh = Color(0xFFE5ECE4),
    surfaceContainerHighest = Color(0xFFDEE6DD),
)

internal val ForestGreenDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFA5D6A7), onPrimary = Color(0xFF003300),
    primaryContainer = Color(0xFF14531A), onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Color(0xFF81C784), onSecondary = Color(0xFF003916),
    secondaryContainer = Color(0xFF005222), onSecondaryContainer = Color(0xFFA5D6A7),
    tertiary = Color(0xFFA5D6A7), onTertiary = Color(0xFF003910),
    tertiaryContainer = Color(0xFF1B5E20), onTertiaryContainer = Color(0xFFC8E6C9),
    error = MonicaErrorDark, onError = MonicaOnErrorDark,
    errorContainer = MonicaErrorContainerDark, onErrorContainer = MonicaOnErrorContainerDark,
    background = Color(0xFF121512), onBackground = Color(0xFFE2E3DF),
    surface = Color(0xFF121512), onSurface = Color(0xFFE2E3DF),
    surfaceVariant = Color(0xFF424940), onSurfaceVariant = Color(0xFFC2C9BE),
    outline = Color(0xFF8C9388), outlineVariant = Color(0xFF424940),
    surfaceContainerLowest = Color(0xFF0C0F0C), surfaceContainerLow = Color(0xFF1A1E1A),
    surfaceContainer = Color(0xFF1E231E), surfaceContainerHigh = Color(0xFF282D28),
    surfaceContainerHighest = Color(0xFF333833),
)

internal val TechPurpleLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF7B1FA2), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF3E5F5), onPrimaryContainer = Color(0xFF4A148C),
    secondary = Color(0xFFBA68C8), onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFFF3E5F5), onSecondaryContainer = Color(0xFF8E24AA),
    tertiary = Color(0xFFCE93D8), onTertiary = Color(0xFF000000),
    tertiaryContainer = Color(0xFFFCE4FF), onTertiaryContainer = Color(0xFFAB47BC),
    error = MonicaErrorLight, onError = MonicaOnErrorLight,
    errorContainer = MonicaErrorContainerLight, onErrorContainer = MonicaOnErrorContainerLight,
    background = Color(0xFFFCF8FD), onBackground = Color(0xFF1F1A21),
    surface = Color(0xFFFCF8FD), onSurface = Color(0xFF1F1A21),
    surfaceVariant = Color(0xFFEDE7F6), onSurfaceVariant = Color(0xFF5D5B60),
    outline = Color(0xFF9E9EA0), outlineVariant = Color(0xFFD1D1D6),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF7F1FA),
    surfaceContainer = Color(0xFFF2EBF6), surfaceContainerHigh = Color(0xFFECE3F1),
    surfaceContainerHighest = Color(0xFFE5DBEC),
)

internal val TechPurpleDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFCE93D8), onPrimary = Color(0xFF3E0052),
    primaryContainer = Color(0xFF5E0073), onPrimaryContainer = Color(0xFFFAD4FF),
    secondary = Color(0xFFD8B2E0), onSecondary = Color(0xFF3E0052),
    secondaryContainer = Color(0xFF5E0073), onSecondaryContainer = Color(0xFFF0D5FF),
    tertiary = Color(0xFFE1BEE7), onTertiary = Color(0xFF3E0052),
    tertiaryContainer = Color(0xFF5E0073), onTertiaryContainer = Color(0xFFF3E5F5),
    error = MonicaErrorDark, onError = MonicaOnErrorDark,
    errorContainer = MonicaErrorContainerDark, onErrorContainer = MonicaOnErrorContainerDark,
    background = Color(0xFF141218), onBackground = Color(0xFFE7E0E8),
    surface = Color(0xFF141218), onSurface = Color(0xFFE7E0E8),
    surfaceVariant = Color(0xFF49454E), onSurfaceVariant = Color(0xFFCBC4CF),
    outline = Color(0xFF948E99), outlineVariant = Color(0xFF49454E),
    surfaceContainerLowest = Color(0xFF0F0D13), surfaceContainerLow = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFF211F26), surfaceContainerHigh = Color(0xFF2B2930),
    surfaceContainerHighest = Color(0xFF36343B),
)

internal val BlackMambaLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF552583), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF8B5FBF), onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFFDB927), onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFFFFE082), onSecondaryContainer = Color(0xFF5D4037),
    tertiary = Color(0xFF2A2A2A), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF4A4A4A), onTertiaryContainer = Color(0xFFE0E0E0),
    error = MonicaErrorLight, onError = MonicaOnErrorLight,
    errorContainer = MonicaErrorContainerLight, onErrorContainer = MonicaOnErrorContainerLight,
    background = Color(0xFFFFFFFF), onBackground = Color(0xFF1A1A1A),
    surface = Color(0xFFFFF8E1), onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFF5F5F5), onSurfaceVariant = Color(0xFF424242),
    outline = Color(0xFFBDBDBD), outlineVariant = Color(0xFFE0E0E0),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFAF6EE),
    surfaceContainer = Color(0xFFF4EFE4), surfaceContainerHigh = Color(0xFFEEE8DA),
    surfaceContainerHighest = Color(0xFFE7E0D0),
)

internal val BlackMambaDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF8B5FBF), onPrimary = Color(0xFF1A0033),
    primaryContainer = Color(0xFF552583), onPrimaryContainer = Color(0xFFE1BEE7),
    secondary = Color(0xFFFDB927), onSecondary = Color(0xFF3E2723),
    secondaryContainer = Color(0xFFD4A517), onSecondaryContainer = Color(0xFFFFF8E1),
    tertiary = Color(0xFF4A4A4A), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF2A2A2A), onTertiaryContainer = Color(0xFFE0E0E0),
    error = MonicaErrorDark, onError = MonicaOnErrorDark,
    errorContainer = MonicaErrorContainerDark, onErrorContainer = MonicaOnErrorContainerDark,
    background = Color(0xFF121212), onBackground = Color(0xFFE0E0E0),
    surface = Color(0xFF1A1A1A), onSurface = Color(0xFFE0E0E0),
    surfaceVariant = Color(0xFF2A2A2A), onSurfaceVariant = Color(0xFFBDBDBD),
    outline = Color(0xFF616161), outlineVariant = Color(0xFF424242),
    surfaceContainerLowest = Color(0xFF0D0D0D), surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF202020), surfaceContainerHigh = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF353535),
)

internal val GreyStyleLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF616161), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9E9E9E), onPrimaryContainer = Color(0xFF212121),
    secondary = Color(0xFFE0E0E0), onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFFF5F5F5), onSecondaryContainer = Color(0xFF424242),
    tertiary = Color(0xFF37474F), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF546E7A), onTertiaryContainer = Color(0xFFFFFFFF),
    error = MonicaErrorLight, onError = MonicaOnErrorLight,
    errorContainer = MonicaErrorContainerLight, onErrorContainer = MonicaOnErrorContainerLight,
    background = Color(0xFFFFFFFF), onBackground = Color(0xFF263238),
    surface = Color(0xFFFAFAFA), onSurface = Color(0xFF263238),
    surfaceVariant = Color(0xFFEEEEEE), onSurfaceVariant = Color(0xFF455A64),
    outline = Color(0xFFB0BEC5), outlineVariant = Color(0xFFCFD8DC),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF1F1F1), surfaceContainerHigh = Color(0xFFEAEAEA),
    surfaceContainerHighest = Color(0xFFE2E2E2),
)

internal val GreyStyleDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF9E9E9E), onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF616161), onPrimaryContainer = Color(0xFFE0E0E0),
    secondary = Color(0xFF757575), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF424242), onSecondaryContainer = Color(0xFFE0E0E0),
    tertiary = Color(0xFF546E7A), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF37474F), onTertiaryContainer = Color(0xFFCFD8DC),
    error = MonicaErrorDark, onError = MonicaOnErrorDark,
    errorContainer = MonicaErrorContainerDark, onErrorContainer = MonicaOnErrorContainerDark,
    background = Color(0xFF121212), onBackground = Color(0xFFE0E0E0),
    surface = Color(0xFF1A1A1A), onSurface = Color(0xFFE0E0E0),
    surfaceVariant = Color(0xFF263238), onSurfaceVariant = Color(0xFFB0BEC5),
    outline = Color(0xFF546E7A), outlineVariant = Color(0xFF37474F),
    surfaceContainerLowest = Color(0xFF0D0D0D), surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF202020), surfaceContainerHigh = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF353535),
)
