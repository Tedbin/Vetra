package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.rememberGroupedHighlightedPassword
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.session.PassphraseGeneratorConfig
import dev.tedbin.vetra.core.session.PasswordGenerator
import dev.tedbin.vetra.core.session.PasswordGeneratorConfig
import java.nio.CharBuffer

private enum class DialogGeneratorMode { RANDOM, PASSPHRASE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryPasswordGeneratorDialog(
    targetState: TextFieldState,
    isScreenRecordingActive: Boolean,
    onDismiss: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    var mode by remember { mutableStateOf(DialogGeneratorMode.RANDOM) }
    var length by remember { mutableIntStateOf(20) }
    var useUpper by remember { mutableStateOf(true) }
    var useLower by remember { mutableStateOf(true) }
    var useDigits by remember { mutableStateOf(true) }
    var useSymbols by remember { mutableStateOf(true) }
    var excludeAmbiguous by remember { mutableStateOf(true) }

    var wordCount by remember { mutableIntStateOf(5) }
    var separator by remember { mutableStateOf("-") }
    var capitalize by remember { mutableStateOf(true) }
    var includeNumber by remember { mutableStateOf(true) }

    var generatedChars by remember {
        mutableStateOf(PasswordGenerator.generate(PasswordGeneratorConfig()))
    }

    fun regenerate() {
        val next = when (mode) {
            DialogGeneratorMode.RANDOM -> {
                val cfg = PasswordGeneratorConfig(
                    length = length,
                    includeUppercase = useUpper,
                    includeLowercase = useLower || (!useUpper && !useDigits && !useSymbols),
                    includeDigits = useDigits,
                    includeSymbols = useSymbols,
                    excludeAmbiguous = excludeAmbiguous,
                )
                PasswordGenerator.generate(cfg)
            }
            DialogGeneratorMode.PASSPHRASE -> PasswordGenerator.generatePassphrase(
                PassphraseGeneratorConfig(
                    wordCount = wordCount,
                    separator = separator,
                    capitalize = capitalize,
                    includeNumber = includeNumber,
                ),
            )
        }
        generatedChars.fill('\u0000')
        generatedChars = next
    }

    DisposableEffect(Unit) {
        onDispose { generatedChars.fill('\u0000') }
    }

    val entropyReport = remember(generatedChars) {
        PasswordEntropyEstimator.estimate(CharBuffer.wrap(generatedChars))
    }
    val strengthColor = when (entropyReport.level) {
        PasswordStrengthLevel.VERY_WEAK, PasswordStrengthLevel.WEAK -> MaterialTheme.colorScheme.error
        PasswordStrengthLevel.FAIR -> MaterialTheme.colorScheme.tertiary
        PasswordStrengthLevel.STRONG, PasswordStrengthLevel.VERY_STRONG -> MaterialTheme.colorScheme.primary
    }
    val strengthLabel = when (entropyReport.level) {
        PasswordStrengthLevel.VERY_WEAK -> stringResource(R.string.gen_strength_very_weak)
        PasswordStrengthLevel.WEAK -> stringResource(R.string.gen_strength_weak)
        PasswordStrengthLevel.FAIR -> stringResource(R.string.gen_strength_fair)
        PasswordStrengthLevel.STRONG -> stringResource(R.string.gen_strength_strong)
        PasswordStrengthLevel.VERY_STRONG -> stringResource(R.string.gen_strength_very_strong)
    }

    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.gen_dialog_title),
        icon = VetraExtraIcons.AutoAwesome,
        confirmButton = {
            Button(
                onClick = {
                    haptics.confirm()
                    targetState.setTextAndPlaceCursorAtEnd(String(generatedChars))
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.gen_apply_action)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.edit_cancel)) }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == DialogGeneratorMode.RANDOM,
                    onClick = { haptics.segmentTick(); mode = DialogGeneratorMode.RANDOM; regenerate() },
                    label = { Text(stringResource(R.string.gen_mode_random)) },
                )
                FilterChip(
                    selected = mode == DialogGeneratorMode.PASSPHRASE,
                    onClick = { haptics.segmentTick(); mode = DialogGeneratorMode.PASSPHRASE; regenerate() },
                    label = { Text(stringResource(R.string.gen_mode_passphrase)) },
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = VetraM3eTokens.cardBorderStroke(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        if (isScreenRecordingActive) {
                            VetraMaskedSecretBox(
                                modifier = Modifier.weight(1f),
                                maskText = "••••••••••••••••",
                            )
                        } else {
                            Text(
                                text = rememberGroupedHighlightedPassword(String(generatedChars)),
                                style = VetraSecretTypography.passwordMono,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    IconButton(onClick = { haptics.segmentTick(); regenerate() }) {
                        Icon(
                            imageVector = VetraExtraIcons.AutoAwesome,
                            contentDescription = stringResource(R.string.gen_regenerate_action),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = { (entropyReport.score + 1) / 5f },
                    color = strengthColor,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "$strengthLabel · ${"%.0f".format(entropyReport.entropyBits)} bits",
                        style = MaterialTheme.typography.labelSmall,
                        color = strengthColor,
                    )
                    Text(
                        text = stringResource(R.string.gen_crack_time_estimate, entropyReport.crackTimeLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (mode == DialogGeneratorMode.RANDOM) {
                Text(
                    text = stringResource(R.string.gen_length_label, length),
                    style = MaterialTheme.typography.labelMedium,
                )
                @Suppress("DEPRECATION")
                Slider(
                    value = length.toFloat(),
                    onValueChange = { length = it.toInt(); regenerate() },
                    valueRange = 8f..64f,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = useUpper, onClick = { useUpper = !useUpper; regenerate() }, label = { Text("A-Z") })
                    FilterChip(selected = useLower, onClick = { useLower = !useLower; regenerate() }, label = { Text("a-z") })
                    FilterChip(selected = useDigits, onClick = { useDigits = !useDigits; regenerate() }, label = { Text("0-9") })
                    FilterChip(selected = useSymbols, onClick = { useSymbols = !useSymbols; regenerate() }, label = { Text("!@#") })
                    FilterChip(
                        selected = excludeAmbiguous,
                        onClick = { excludeAmbiguous = !excludeAmbiguous; regenerate() },
                        label = { Text(stringResource(R.string.gen_exclude_ambiguous)) },
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.gen_word_count_label, wordCount),
                    style = MaterialTheme.typography.labelMedium,
                )
                @Suppress("DEPRECATION")
                Slider(
                    value = wordCount.toFloat(),
                    onValueChange = { wordCount = it.toInt(); regenerate() },
                    valueRange = 3f..10f,
                    steps = 6,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("-", ".", "_", " ").forEach { sep ->
                        FilterChip(
                            selected = separator == sep,
                            onClick = { separator = sep; regenerate() },
                            label = { Text(if (sep == " ") stringResource(R.string.gen_sep_space) else sep) },
                        )
                    }
                    FilterChip(
                        selected = capitalize,
                        onClick = { capitalize = !capitalize; regenerate() },
                        label = { Text(stringResource(R.string.gen_capitalize_words)) },
                    )
                    FilterChip(
                        selected = includeNumber,
                        onClick = { includeNumber = !includeNumber; regenerate() },
                        label = { Text(stringResource(R.string.gen_include_number)) },
                    )
                }
            }
        }
    }
}
