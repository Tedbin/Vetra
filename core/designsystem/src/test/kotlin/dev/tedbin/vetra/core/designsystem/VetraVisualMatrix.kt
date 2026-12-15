package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue

internal data class VetraVisualScenario(
    val id: String,
    val widthDp: Dp = 412.dp,
    val darkTheme: Boolean = false,
    val oledPureBlack: Boolean = false,
    val uiScale: VetraUiScale = VetraUiScale.STANDARD,
    val fontScale: Float = 1.0f,
    val layoutDirection: LayoutDirection = LayoutDirection.Ltr,
)

internal object VetraVisualMatrix {
    val coreScenarios: List<VetraVisualScenario> = listOf(
        VetraVisualScenario(
            id = "light_phone",
            widthDp = 412.dp,
            darkTheme = false,
        ),
        VetraVisualScenario(
            id = "dark_phone",
            widthDp = 412.dp,
            darkTheme = true,
        ),
        VetraVisualScenario(
            id = "oled_black",
            widthDp = 412.dp,
            darkTheme = true,
            oledPureBlack = true,
        ),
        VetraVisualScenario(
            id = "narrow_360dp_110",
            widthDp = 360.dp,
            darkTheme = false,
            uiScale = VetraUiScale.LARGE,
            fontScale = 1.1f,
        ),
        VetraVisualScenario(
            id = "rtl_light",
            widthDp = 412.dp,
            darkTheme = false,
            layoutDirection = LayoutDirection.Rtl,
        ),
    )
}

@Composable
internal fun VetraVisualTestHost(
    scenario: VetraVisualScenario,
    rootTag: String = "visual_root",
    content: @Composable () -> Unit,
) {
    val baseDensity = LocalDensity.current
    val testDensity = Density(
        density = baseDensity.density,
        fontScale = scenario.fontScale,
    )
    CompositionLocalProvider(
        LocalDensity provides testDensity,
        LocalLayoutDirection provides scenario.layoutDirection,
    ) {
        VetraTheme(
            darkTheme = scenario.darkTheme,
            oledPureBlack = scenario.oledPureBlack,
            colorPalette = VetraColorPalette.VETRA_TEAL,
            uiScale = scenario.uiScale,
            reduceMotion = true,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier
                    .width(scenario.widthDp)
                    .testTag(rootTag),
            ) {
                Box(modifier = Modifier.width(scenario.widthDp)) {
                    content()
                }
            }
        }
    }
}

internal fun SemanticsNodeInteraction.assertNonZeroBounds(label: String) {
    val bounds = getUnclippedBoundsInRoot()
    val width = bounds.right - bounds.left
    val height = bounds.bottom - bounds.top
    assertTrue("$label width must be > 0.dp (actual=$width)", width > 0.dp)
    assertTrue("$label height must be > 0.dp (actual=$height)", height > 0.dp)
}

internal fun assertNoOverlap(
    first: SemanticsNodeInteraction,
    second: SemanticsNodeInteraction,
    label: String,
) {
    val a = first.getUnclippedBoundsInRoot()
    val b = second.getUnclippedBoundsInRoot()
    val separatedHorizontally = a.right <= b.left || b.right <= a.left
    val separatedVertically = a.bottom <= b.top || b.bottom <= a.top
    assertTrue(
        "$label must not overlap: first=$a, second=$b",
        separatedHorizontally || separatedVertically,
    )
}
