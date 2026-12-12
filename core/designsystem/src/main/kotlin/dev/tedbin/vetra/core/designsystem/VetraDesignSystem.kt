package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Opaque wrapper hiding Haze implementation details from downstream modules so
 * :core:designsystem can always fall back cleanly to pure M3E surfaces.
 */
@Stable
class VetraGlassState internal constructor(
    internal val hazeState: HazeState,
)

@Composable
fun VetraTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun rememberVetraGlassState(): VetraGlassState {
    val hazeState = rememberHazeState()
    return remember(hazeState) { VetraGlassState(hazeState) }
}

fun Modifier.vetraGlassBackground(glassState: VetraGlassState): Modifier =
    this.hazeSource(glassState.hazeState)

/**
 * LiquidGlass container with deterministic opaque M3E Surface fallback for power-save,
 * high-contrast, reduced-motion, or disabled cross-window blur environments.
 */
@Composable
fun VetraGlassCard(
    glassState: VetraGlassState,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    if (glassEnabled) {
        Box(
            modifier = modifier
                .clip(shape)
                .hazeGlass(
                    input = HazeInput.Sources(glassState.hazeState),
                    style = GlassStyle.regular.then {
                        tint(Color.White.copy(alpha = 0.14f))
                        shape(shape)
                    },
                )
                .padding(16.dp),
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp,
        ) {
            Box(modifier = Modifier.padding(16.dp), content = content)
        }
    }
}

/**
 * Secure password field backed by BasicSecureTextField (IME incognito interceptor added in M2).
 */
@Composable
fun VetraSecurePasswordField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        BasicSecureTextField(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}
