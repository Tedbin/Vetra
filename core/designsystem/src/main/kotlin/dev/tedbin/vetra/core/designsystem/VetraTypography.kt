package dev.tedbin.vetra.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Monospace secret typography with OpenType tabular figures and slashed zero (`tnum, zero`)
 * to eliminate `0/O` and `1/l/I` ambiguity.
 */
@Immutable
object VetraSecretTypography {
    val otpHero: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = 3.sp,
        fontFeatureSettings = "tnum, zero",
    )

    val otpInline: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 1.sp,
        fontFeatureSettings = "tnum, zero",
    )

    val passwordMono: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum, zero",
    )

    val cardNumberMono: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 2.sp,
        fontFeatureSettings = "tnum, zero",
    )
}

/**
 * Material 3 default typography scale matching Monica Pass `ui/theme/Type.kt`.
 */
val VetraTypography: Typography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
)

/**
 * Formats OTP codes for rapid visual scanning:
 * - 6 digits -> `123 456`
 * - 8 digits -> `1234 5678`
 * - 5-char Steam Guard or other lengths -> returned verbatim (e.g. `R7X9K`).
 */
fun formatOtpCode(rawCode: String): String {
    val clean = rawCode.trim()
    return when {
        clean.length == 6 && clean.all(Char::isDigit) -> "${clean.substring(0, 3)} ${clean.substring(3)}"
        clean.length == 8 && clean.all(Char::isDigit) -> "${clean.substring(0, 4)} ${clean.substring(4)}"
        else -> clean
    }
}

/**
 * Pure helper applying three-color syntax highlighting and optional 4-char visual micro-spacing
 * (`letterSpacing = groupGap` at every [groupSize]-th boundary) without mutating the underlying
 * string, so copy/selection always yields the exact original password.
 */
fun buildGroupedHighlightedPassword(
    password: String,
    extended: VetraExtendedColors,
    groupSize: Int = 4,
    groupGap: TextUnit = 4.sp,
): AnnotatedString = buildAnnotatedString {
    val lastIndex = password.lastIndex
    password.forEachIndexed { index, ch ->
        val color = when {
            ch.isDigit() -> extended.passwordDigit
            ch.isLetter() -> extended.passwordLetter
            else -> extended.passwordSymbol
        }
        val isGroupBoundary = groupSize > 0 && (index + 1) % groupSize == 0 && index < lastIndex
        val style = if (isGroupBoundary) {
            SpanStyle(color = color, letterSpacing = groupGap)
        } else {
            SpanStyle(color = color)
        }
        withStyle(style) {
            append(ch)
        }
    }
}

/**
 * Highlights letters, digits, and symbols using WCAG AA (>= 4.5:1) colors from
 * [LocalVetraExtendedColors]. Computed ephemerally for display only; never persisted.
 */
@Composable
fun rememberHighlightedPassword(password: String): AnnotatedString {
    val extended = LocalVetraExtendedColors.current
    return remember(password, extended) {
        buildGroupedHighlightedPassword(
            password = password,
            extended = extended,
            groupSize = 0,
        )
    }
}

/**
 * Highlights letters, digits, and symbols and adds a visual 4-character micro-spacing rhythm
 * (`4.sp` letter-spacing at every 4th character boundary) without inserting whitespace characters,
 * preserving verbatim copy/selection text.
 */
@Composable
fun rememberGroupedHighlightedPassword(
    password: String,
    groupSize: Int = 4,
    groupGap: TextUnit = 4.sp,
): AnnotatedString {
    val extended = LocalVetraExtendedColors.current
    return remember(password, extended, groupSize, groupGap) {
        buildGroupedHighlightedPassword(
            password = password,
            extended = extended,
            groupSize = groupSize,
            groupGap = groupGap,
        )
    }
}
