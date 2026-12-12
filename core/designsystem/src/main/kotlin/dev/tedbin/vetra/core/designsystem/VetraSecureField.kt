package dev.tedbin.vetra.core.designsystem

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Secure password field v2 backed by [BasicSecureTextField] with [InterceptPlatformTextInput]
 * forcing `IME_FLAG_NO_PERSONALIZED_LEARNING` and `IME_FLAG_NO_EXTRACT_UI`.
 *
 * Security invariants:
 * - Never persists plaintext into `rememberSaveable`.
 * - Forces obfuscated mode whenever [isScreenRecordingActive] is `true`.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VetraSecurePasswordField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    isScreenRecordingActive: Boolean = false,
    showStrengthMeter: Boolean = false,
    showVisibilityToggle: Boolean = true,
    revealLabel: String = "Show",
    hideLabel: String = "Hide",
    trailingAction: (@Composable () -> Unit)? = null,
) {
    var isFocused by remember { mutableStateOf(false) }
    var isRevealed by remember { mutableStateOf(false) }

    LaunchedEffect(isScreenRecordingActive) {
        if (isScreenRecordingActive) isRevealed = false
    }

    val effectiveRevealed = isRevealed && !isScreenRecordingActive
    val scheme = MaterialTheme.colorScheme
    val extended = LocalVetraExtendedColors.current
    val borderColor = when {
        !errorText.isNullOrBlank() -> scheme.error
        isFocused -> scheme.primary
        else -> scheme.outlineVariant
    }
    val borderWidth = if (isFocused || !errorText.isNullOrBlank()) 1.5.dp else 1.dp
    val textStyle = VetraSecretTypography.passwordMono.copy(color = scheme.onSurface)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (!errorText.isNullOrBlank()) scheme.error else scheme.onSurfaceVariant,
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = scheme.surfaceContainerLowest,
            border = BorderStroke(borderWidth, borderColor),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 10.dp),
                ) {
                    if (state.text.isEmpty() && !placeholder.isNullOrBlank()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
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
                            textObfuscationMode = when {
                                isScreenRecordingActive -> TextObfuscationMode.Hidden
                                effectiveRevealed -> TextObfuscationMode.Visible
                                else -> TextObfuscationMode.RevealLastTyped
                            },
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isFocused = it.isFocused }
                                .semantics {
                                    if (!label.isNullOrBlank()) {
                                        contentDescription = label
                                    }
                                },
                        )
                    }
                }
                if (showVisibilityToggle) {
                    TextButton(
                        onClick = { isRevealed = !isRevealed },
                        enabled = enabled && !isScreenRecordingActive,
                    ) {
                        Text(
                            text = if (effectiveRevealed) hideLabel else revealLabel,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                if (trailingAction != null) {
                    trailingAction()
                }
            }
        }

        if (showStrengthMeter && state.text.isNotEmpty()) {
            val tier = estimateStrengthTier(state.text)
            val activeColor = when (tier) {
                1 -> extended.strengthWeak
                2 -> extended.strengthFair
                3 -> extended.strengthGood
                else -> extended.strengthStrong
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (bar in 1..4) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (bar <= tier) activeColor else scheme.surfaceContainerHighest,
                            ),
                    )
                }
            }
        }

        if (!errorText.isNullOrBlank()) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
            )
        }
    }
}

private fun estimateStrengthTier(chars: CharSequence): Int {
    if (chars.length < 8) return 1
    var classes = 0
    if (chars.any(Char::isLowerCase)) classes++
    if (chars.any(Char::isUpperCase)) classes++
    if (chars.any(Char::isDigit)) classes++
    if (chars.any { !it.isLetterOrDigit() }) classes++
    return when {
        chars.length >= 16 && classes >= 3 -> 4
        chars.length >= 12 && classes >= 3 -> 3
        chars.length >= 10 && classes >= 2 -> 2
        else -> 1
    }
}
