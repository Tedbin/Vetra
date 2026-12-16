package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.designsystem.rememberHighlightedPassword
import dev.tedbin.vetra.core.session.PassphraseGeneratorConfig
import dev.tedbin.vetra.core.session.PasswordGenerator
import dev.tedbin.vetra.core.session.PasswordGeneratorConfig

/**
 * Inline CSPRNG password & diceware passphrase generator panel using non-saveable local state.
 * Applies the generated secret directly into the caller's [targetState] and zeroizes
 * the transient CharArray immediately.
 */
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

    fun currentRandomConfig() = PasswordGeneratorConfig(
        length = length,
        includeUppercase = includeUpper,
        includeLowercase = includeLower,
        includeDigits = includeDigits,
        includeSymbols = includeSymbols,
        excludeAmbiguous = excludeAmbiguous,
    )

    fun currentPassphraseConfig() = PassphraseGeneratorConfig(
        wordCount = wordCount,
        separator = "-",
        capitalize = capitalizeWords,
        includeNumber = includeNumber,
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

    val strengthTier = when {
        entropyBits < 40 -> 0
        entropyBits < 60 -> 1
        entropyBits < 82 -> 2
        else -> 3
    }
    val strengthLabelRes = when (strengthTier) {
        0 -> R.string.strength_weak
        1 -> R.string.strength_fair
        2 -> R.string.strength_good
        else -> R.string.strength_strong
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

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.gen_title, entropyBits),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    VetraPasswordStrengthBadge(label = stringResource(strengthLabelRes), tier = strengthTier)
                }
                OutlinedButton(
                    enabled = enabled,
                    onClick = {
                        expanded = !expanded
                        if (expanded && preview == null) preview = regenerate()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (expanded) R.string.detail_hide else R.string.gen_generate))
                }
            }

            if (expanded) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !passphraseMode,
                        onClick = { passphraseMode = false; preview = regenerate(isPassphrase = false) },
                        label = { Text(stringResource(R.string.gen_mode_random)) },
                    )
                    FilterChip(
                        selected = passphraseMode,
                        onClick = { passphraseMode = true; preview = regenerate(isPassphrase = true) },
                        label = { Text(stringResource(R.string.gen_mode_passphrase)) },
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = monicaFrostedCardBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isScreenRecordingActive) {
                        Text(
                            text = stringResource(R.string.gen_monica_masked_preview),
                            style = VetraSecretTypography.passwordMono,
                            modifier = Modifier.padding(12.dp),
                        )
                    } else {
                        Text(
                            text = rememberHighlightedPassword(preview.orEmpty()),
                            style = VetraSecretTypography.passwordMono,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (passphraseMode) {
                    MonicaIntegerSliderWithInput(
                        label = stringResource(R.string.gen_words_count, wordCount),
                        value = wordCount,
                        valueRange = 3..10,
                        enabled = enabled,
                        onValueChange = { wordCount = it },
                        onValueChangeFinished = { preview = regenerate(isPassphrase = true) },
                    )
                    MonicaGeneratorToggleRow(
                        badge = "Aa",
                        title = stringResource(R.string.gen_capitalize),
                        checked = capitalizeWords,
                        enabled = enabled,
                        onCheckedChange = { capitalizeWords = it; preview = regenerate(isPassphrase = true) },
                    )
                    MonicaGeneratorToggleRow(
                        badge = "09",
                        title = stringResource(R.string.gen_include_number),
                        checked = includeNumber,
                        enabled = enabled,
                        onCheckedChange = { includeNumber = it; preview = regenerate(isPassphrase = true) },
                    )
                } else {
                    MonicaIntegerSliderWithInput(
                        label = stringResource(R.string.gen_length, length),
                        value = length,
                        valueRange = 8..64,
                        enabled = enabled,
                        onValueChange = { length = it },
                        onValueChangeFinished = { preview = regenerate(isPassphrase = false) },
                    )
                    MonicaGeneratorToggleRow(
                        badge = "AZ",
                        title = stringResource(R.string.gen_monica_toggle_upper),
                        checked = includeUpper,
                        enabled = enabled,
                        onCheckedChange = { next ->
                            if (next || includeLower || includeDigits || includeSymbols) {
                                includeUpper = next; preview = regenerate(false)
                            }
                        },
                    )
                    MonicaGeneratorToggleRow(
                        badge = "az",
                        title = stringResource(R.string.gen_monica_toggle_lower),
                        checked = includeLower,
                        enabled = enabled,
                        onCheckedChange = { next ->
                            if (next || includeUpper || includeDigits || includeSymbols) {
                                includeLower = next; preview = regenerate(false)
                            }
                        },
                    )
                    MonicaGeneratorToggleRow(
                        badge = "09",
                        title = stringResource(R.string.gen_monica_toggle_digits),
                        checked = includeDigits,
                        enabled = enabled,
                        onCheckedChange = { next ->
                            if (next || includeUpper || includeLower || includeSymbols) {
                                includeDigits = next; preview = regenerate(false)
                            }
                        },
                    )
                    MonicaGeneratorToggleRow(
                        badge = "#!",
                        title = stringResource(R.string.gen_monica_toggle_symbols),
                        checked = includeSymbols,
                        enabled = enabled,
                        onCheckedChange = { next ->
                            if (next || includeUpper || includeLower || includeDigits) {
                                includeSymbols = next; preview = regenerate(false)
                            }
                        },
                    )
                    MonicaGeneratorToggleRow(
                        badge = "0O",
                        title = stringResource(R.string.gen_monica_exclude_similar),
                        checked = excludeAmbiguous,
                        enabled = enabled,
                        onCheckedChange = { excludeAmbiguous = it; preview = regenerate(false) },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = enabled,
                        onClick = { preview = regenerate() },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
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
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.gen_apply))
                    }
                }
            }
        }
    }
}
