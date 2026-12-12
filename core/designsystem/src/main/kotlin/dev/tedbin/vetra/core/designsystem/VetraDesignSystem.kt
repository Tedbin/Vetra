package dev.tedbin.vetra.core.designsystem

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.util.function.Consumer

/**
 * Runtime environment policy governing LiquidGlass / Haze degradation.
 * Whenever power-save, disabled cross-window blur, high-contrast text, or reduced-motion
 * is active, [isGlassAllowed] returns `false` and all glass containers fall back to
 * high-contrast opaque M3E surfaces.
 */
@Immutable
data class VetraVisualPolicy(
    val isPowerSaveMode: Boolean = false,
    val isCrossWindowBlurEnabled: Boolean = true,
    val isHighContrastEnabled: Boolean = false,
    val isReducedMotionEnabled: Boolean = false,
) {
    val isGlassAllowed: Boolean
        get() = !isPowerSaveMode &&
            isCrossWindowBlurEnabled &&
            !isHighContrastEnabled &&
            !isReducedMotionEnabled
}

val LocalVetraVisualPolicy = compositionLocalOf { VetraVisualPolicy() }

/**
 * Evaluates current Android 15+ power-save, blur, high-contrast, and reduced-motion flags.
 */
fun evaluateVetraVisualPolicy(context: Context): VetraVisualPolicy {
    val powerSave = runCatching {
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    }.getOrDefault(false)

    val crossWindowBlur = runCatching {
        context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
    }.getOrDefault(false)

    val animatorScale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)

    val highContrast = runCatching {
        Settings.Secure.getInt(
            context.contentResolver,
            "high_text_contrast_enabled",
            0,
        ) == 1
    }.getOrDefault(false)

    return VetraVisualPolicy(
        isPowerSaveMode = powerSave,
        isCrossWindowBlurEnabled = crossWindowBlur,
        isHighContrastEnabled = highContrast,
        isReducedMotionEnabled = animatorScale == 0f,
    )
}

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
    dynamicColor: Boolean = true,
    visualPolicyOverride: VetraVisualPolicy? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var livePolicy by remember(context) { mutableStateOf(evaluateVetraVisualPolicy(context)) }

    DisposableEffect(context, visualPolicyOverride) {
        if (visualPolicyOverride != null) {
            onDispose { }
        } else {
            val powerSaveReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    livePolicy = evaluateVetraVisualPolicy(context)
                }
            }
            val blurListener = Consumer<Boolean> { blurEnabled ->
                livePolicy = evaluateVetraVisualPolicy(context).copy(
                    isCrossWindowBlurEnabled = blurEnabled,
                )
            }
            val wm = context.getSystemService(WindowManager::class.java)
            runCatching {
                context.registerReceiver(
                    powerSaveReceiver,
                    IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED,
                )
            }
            runCatching {
                wm?.addCrossWindowBlurEnabledListener(context.mainExecutor, blurListener)
            }
            onDispose {
                runCatching { context.unregisterReceiver(powerSaveReceiver) }
                runCatching { wm?.removeCrossWindowBlurEnabledListener(blurListener) }
            }
        }
    }

    val policy = visualPolicyOverride ?: livePolicy
    val colors = when {
        dynamicColor && darkTheme -> dynamicDarkColorScheme(context)
        dynamicColor && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }
    CompositionLocalProvider(LocalVetraVisualPolicy provides policy) {
        MaterialTheme(colorScheme = colors, content = content)
    }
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
    glassEnabled: Boolean = LocalVetraVisualPolicy.current.isGlassAllowed,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val effectiveGlass = glassEnabled && LocalVetraVisualPolicy.current.isGlassAllowed
    val shape = RoundedCornerShape(20.dp)
    if (effectiveGlass) {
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
 * Secure password field backed by [BasicSecureTextField] with [InterceptPlatformTextInput]
 * forcing `IME_FLAG_NO_PERSONALIZED_LEARNING` and `IME_FLAG_NO_EXTRACT_UI` so third-party
 * keyboards never cache or learn master passwords / entry secrets.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VetraSecurePasswordField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String? = null,
    enabled: Boolean = true,
) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val textStyle = MaterialTheme.typography.bodyLarge.merge(TextStyle(color = textColor))

    Column(modifier = modifier.fillMaxWidth()) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 1.dp,
        ) {
            InterceptPlatformTextInput(
                interceptor = { request, nextHandler ->
                    val hardenedRequest = PlatformTextInputMethodRequest { outAttributes ->
                        val connection: InputConnection = request.createInputConnection(outAttributes)
                        outAttributes.imeOptions = outAttributes.imeOptions or
                            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
                            EditorInfo.IME_FLAG_NO_EXTRACT_UI
                        connection
                    }
                    nextHandler.startInputMethod(hardenedRequest)
                },
            ) {
                BasicSecureTextField(
                    state = state,
                    enabled = enabled,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            if (!label.isNullOrBlank()) {
                                contentDescription = label
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                )
            }
        }
    }
}
