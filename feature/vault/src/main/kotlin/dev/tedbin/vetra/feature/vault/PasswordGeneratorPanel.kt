package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.rememberHighlightedPassword
import dev.tedbin.vetra.core.session.PassphraseGeneratorConfig
import dev.tedbin.vetra.core.session.PasswordGenerator
import dev.tedbin.vetra.core.session.PasswordGeneratorConfig
import kotlin.math.roundToInt

/**
 * Inline CSPRNG password & diceware passphrase generator panel using non-saveable local state.
 * Applies the generated secret directly into the caller's [targetState] and zeroizes
 * the transient CharArray immediately.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordGeneratorPanel(
    targetState: TextFieldState,
    enabled: Boolean = true,
    isScreenRecordingActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var passphraseMode by remember { mutableStateOf(false) }
    var length by remember { mutableIntStateOf(20) }
    var includeUpper by remember { mutableStateOf(true) }
    var includeLower by remember { mutableStateOf(true) }
    var includeDigits by remember { mutableStateOf(true) }
    var includeSymbols by remember { mutableStateOf(true) }
    var excludeAmbiguous by remember { mutableStateOf(true) }

    var wordCount by remember { mutableIntStateOf(5) }
    var capitalizeWords by remember { mutableStateOf(true) }
    var includeNumber by remember { mutableStateOf(true) }
    var preview by remember { mutableStateOf<String?>(null) }

    fun currentRandomConfig(
        nextLength: Int = length,
        nextUpper: Boolean = includeUpper,
        nextLower: Boolean = includeLower,
        nextDigits: Boolean = includeDigits,
        nextSymbols: Boolean = includeSymbols,
        nextExcludeAmbiguous: Boolean = excludeAmbiguous,
    ) = PasswordGeneratorConfig(
        length = nextLength,
        includeUppercase = nextUpper,
        includeLowercase = nextLower,
        includeDigits = nextDigits,
        includeSymbols = nextSymbols,
        excludeAmbiguous = nextExcludeAmbiguous,
    )

    fun currentPassphraseConfig(
        nextWords: Int = wordCount,
        nextCap: Boolean = capitalizeWords,
        nextNum: Boolean = includeNumber,
    ) = PassphraseGeneratorConfig(
        wordCount = nextWords,
        separator = "-",
        capitalize = nextCap,
        includeNumber = nextNum,
    )

    val entropyBits = remember(
        passphraseMode, length, includeUpper, includeLower, includeDigits, includeSymbols,
        excludeAmbiguous, wordCount, capitalizeWords, includeNumber,
    ) {
        if (passphraseMode) {
            PasswordGenerator.estimatePassphraseEntropyBits(currentPassphraseConfig())
        } else {
            PasswordGenerator.estimateEntropyBits(currentRandomConfig())
        }
    }

    fun regenerate(isPassphrase: Boolean = passphraseMode): String {
        val chars = if (isPassphrase) {
            PasswordGenerator.generatePassphrase(currentPassphraseConfig())
        } else {
            PasswordGenerator.generate(currentRandomConfig())
        }
        return try {
            String(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.gen_title, entropyBits),
                    style = MaterialTheme.typography.titleSmall,
                )
                OutlinedButton(
                    enabled = enabled,
                    onClick = {
                        expanded = !expanded
                        if (expanded && preview == null) {
                            preview = regenerate()
                        }
                    },
                ) {
                    Text(stringResource(if (expanded) R.string.detail_hide else R.string.gen_generate))
                }
            }

            if (expanded) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !passphraseMode,
                        onClick = {
                            passphraseMode = false
                            preview = regenerate(isPassphrase = false)
                        },
                        label = { Text(stringResource(R.string.gen_mode_random)) },
                    )
                    FilterChip(
                        selected = passphraseMode,
                        onClick = {
                            passphraseMode = true
                            preview = regenerate(isPassphrase = true)
                        },
                        label = { Text(stringResource(R.string.gen_mode_passphrase)) },
                    )
                }

                if (isScreenRecordingActive) {
                    Text("••••••••••••", style = VetraSecretTypography.passwordMono)
                } else {
                    Text(
                        text = rememberHighlightedPassword(preview.orEmpty()),
                        style = VetraSecretTypography.passwordMono,
                    )
                }

                if (passphraseMode) {
                    Text(
                        text = stringResource(R.string.gen_words_count, wordCount),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Slider(
                        value = wordCount.toFloat(),
                        onValueChange = { wordCount = it.roundToInt().coerceIn(3, 10) },
                        onValueChangeFinished = { preview = regenerate(isPassphrase = true) },
                        valueRange = 3f..10f,
                        enabled = enabled,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = capitalizeWords,
                            onClick = {
                                capitalizeWords = !capitalizeWords
                                preview = regenerate(isPassphrase = true)
                            },
                            label = { Text(stringResource(R.string.gen_capitalize)) },
                        )
                        FilterChip(
                            selected = includeNumber,
                            onClick = {
                                includeNumber = !includeNumber
                                preview = regenerate(isPassphrase = true)
                            },
                            label = { Text(stringResource(R.string.gen_include_number)) },
                        )
                    }
                } else {
                    Text(text = stringResource(R.string.gen_length, length), style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = length.toFloat(),
                        onValueChange = { length = it.roundToInt().coerceIn(8, 64) },
                        onValueChangeFinished = { preview = regenerate(isPassphrase = false) },
                        valueRange = 8f..64f,
                        enabled = enabled,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = includeUpper,
                            onClick = {
                                if (includeUpper && !includeLower && !includeDigits && !includeSymbols) return@FilterChip
                                includeUpper = !includeUpper
                                preview = regenerate(isPassphrase = false)
                            },
                            label = { Text("A-Z") },
                        )
                        FilterChip(
                            selected = includeLower,
                            onClick = {
                                if (includeLower && !includeUpper && !includeDigits && !includeSymbols) return@FilterChip
                                includeLower = !includeLower
                                preview = regenerate(isPassphrase = false)
                            },
                            label = { Text("a-z") },
                        )
                        FilterChip(
                            selected = includeDigits,
                            onClick = {
                                if (includeDigits && !includeUpper && !includeLower && !includeSymbols) return@FilterChip
                                includeDigits = !includeDigits
                                preview = regenerate(isPassphrase = false)
                            },
                            label = { Text("0-9") },
                        )
                        FilterChip(
                            selected = includeSymbols,
                            onClick = {
                                if (includeSymbols && !includeUpper && !includeLower && !includeDigits) return@FilterChip
                                includeSymbols = !includeSymbols
                                preview = regenerate(isPassphrase = false)
                            },
                            label = { Text("!@#") },
                        )
                        FilterChip(
                            selected = excludeAmbiguous,
                            onClick = {
                                excludeAmbiguous = !excludeAmbiguous
                                preview = regenerate(isPassphrase = false)
                            },
                            label = { Text("No 0O1lI") },
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = enabled, onClick = { preview = regenerate() }) {
                        Text(stringResource(R.string.gen_regenerate))
                    }
                    Button(
                        enabled = enabled && !preview.isNullOrEmpty(),
                        onClick = {
                            preview?.let { generated ->
                                targetState.setTextAndPlaceCursorAtEnd(generated)
                                preview = null
                                expanded = false
                            }
                        },
                    ) {
                        Text(stringResource(R.string.gen_apply))
                    }
                }
            }
        }
    }
}
