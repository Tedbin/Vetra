package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VetraM3eTokensTest {

    @Test
    fun connectedCardPositionResolvesSingleFirstMiddleAndLast() {
        assertEquals(ConnectedCardPosition.Single, ConnectedCardPosition.fromIndex(0, 1))
        assertEquals(ConnectedCardPosition.Single, ConnectedCardPosition.fromIndex(0, 0))
        assertEquals(ConnectedCardPosition.First, ConnectedCardPosition.fromIndex(0, 3))
        assertEquals(ConnectedCardPosition.Middle, ConnectedCardPosition.fromIndex(1, 3))
        assertEquals(ConnectedCardPosition.Last, ConnectedCardPosition.fromIndex(2, 3))
    }

    @Test
    fun connectedCardShapeUsesLargeOuterAndSmallInnerRadii() {
        assertEquals(
            RoundedCornerShape(24.dp),
            connectedCardShape(ConnectedCardPosition.Single),
        )
        assertEquals(
            RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
            connectedCardShape(ConnectedCardPosition.First),
        )
        assertEquals(
            RoundedCornerShape(4.dp),
            connectedCardShape(ConnectedCardPosition.Middle),
        )
        assertEquals(
            RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            connectedCardShape(ConnectedCardPosition.Last),
        )
        assertEquals(
            connectedCardShape(index = 1, count = 4),
            segmentedItemShape(index = 1, count = 4),
        )
    }

    @Test
    fun m3eLayoutTokensMatchDesignSpec() {
        assertEquals(8.dp, VetraM3eTokens.ListHorizontalPadding)
        assertEquals(2.dp, VetraM3eTokens.ConnectedCardSpacing)
        assertEquals(24.dp, VetraM3eTokens.ConnectedCardOuterRadius)
        assertEquals(4.dp, VetraM3eTokens.ConnectedCardInnerRadius)
        assertEquals(28.dp, VetraM3eTokens.ModalSheetTopRadius)
    }

    @Test
    fun oledPureBlackAppliesTrueBlackCanvasAndMonotonicSurfaceTiersForAllPalettes() {
        VetraColorPalette.entries.forEach { palette ->
            val scheme = resolveVetraColorScheme(
                palette = palette,
                isDark = true,
                oledPureBlack = true,
            )
            assertEquals(Color.Black, scheme.background)
            assertEquals(Color.Black, scheme.surface)
            assertEquals(Color.Black, scheme.surfaceDim)
            assertEquals(Color.Black, scheme.scrim)

            val tierLuminances = listOf(
                scheme.surfaceContainerLowest.luminance(),
                scheme.surfaceContainerLow.luminance(),
                scheme.surfaceContainer.luminance(),
                scheme.surfaceContainerHigh.luminance(),
                scheme.surfaceContainerHighest.luminance(),
            )
            for (index in 0 until tierLuminances.lastIndex) {
                assertTrue(
                    "Expected strictly increasing luminance for $palette tier $index: $tierLuminances",
                    tierLuminances[index] < tierLuminances[index + 1],
                )
            }

            val tokens = VetraM3eTokens.resolveSurfaceTokens(scheme)
            assertEquals(Color.Black, tokens.canvas)
            assertNotEquals(tokens.listCard, tokens.modalSurface)
            assertTrue(tokens.listCard.luminance() < tokens.modalSurface.luminance())
            assertTrue(tokens.modalSurface.luminance() < tokens.modalCard.luminance())
        }
    }

    @Test
    fun oledPureBlackDoesNotMutateLightTheme() {
        VetraColorPalette.entries.forEach { palette ->
            val normalLight = resolveVetraColorScheme(
                palette = palette,
                isDark = false,
                oledPureBlack = false,
            )
            val oledFlagLight = resolveVetraColorScheme(
                palette = palette,
                isDark = false,
                oledPureBlack = true,
            )
            assertEquals(normalLight.background, oledFlagLight.background)
            assertNotEquals(Color.Black, oledFlagLight.background)
            assertTrue(oledFlagLight.background.luminance() > 0.7f)
        }
    }

    @Test
    fun previewSwatchesReflectOledPureBlackCanvasInDarkMode() {
        val preview = VetraColorPalette.OBSIDIAN_INDIGO.previewSwatches(
            isDark = true,
            oledPureBlack = true,
        )
        assertEquals(Color.Black, preview.background)
        assertTrue(preview.surfaceContainerHigh.luminance() > preview.background.luminance())
    }
}
