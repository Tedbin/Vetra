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
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.session.PasswordGeneratorConfig
import dev.tedbin.vetra.core.session.PasswordGenerator
import kotlin.math.roundToInt

/**
 * Inline CSPRNG password generator panel using non-saveable local state.
 * Applies the generated secret directly into the caller's [targetState] and zeroizes
 * the transient CharArray immediately.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordGeneratorPanel(
    targetState: TextFieldState,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var length by remember { mutableIntStateOf(20) }
    var includeUpper by remember { mutableStateOf(true) }
    var includeLower by remember { mutableStateOf(true) }
    var includeDigits by remember { mutableStateOf(true) }
    var includeSymbols by remember { mutableStateOf(true) }
    var excludeAmbiguous by remember { mutableStateOf(true) }
    var preview by remember { mutableStateOf<String?>(null) }

    val options = PasswordGeneratorConfig(
        length = length,
        includeUppercase = includeUpper,
        includeLowercase = includeLower,
        includeDigits = includeDigits,
        includeSymbols = includeSymbols,
        excludeAmbiguous = excludeAmbiguous,
    )
    val entropyBits = remember(options) { PasswordGenerator.estimateEntropyBits(options) }

    fun regenerate(): String {
        val chars = PasswordGenerator.generate(options)
        return try {
            String(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Password Generator ($entropyBits bits)",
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
                    Text(if (expanded) "Hide" else "Generate")
                }
            }

            if (expanded) {
                Text(
                    text = preview ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Length: $length",
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = length.toFloat(),
                    onValueChange = { next ->
                        length = next.roundToInt().coerceIn(8, 64)
                    },
                    onValueChangeFinished = {
                        preview = regenerate()
                    },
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
                            preview = regenerate()
                        },
                        label = { Text("A-Z") },
                    )
                    FilterChip(
                        selected = includeLower,
                        onClick = {
                            if (includeLower && !includeUpper && !includeDigits && !includeSymbols) return@FilterChip
                            includeLower = !includeLower
                            preview = regenerate()
                        },
                        label = { Text("a-z") },
                    )
                    FilterChip(
                        selected = includeDigits,
                        onClick = {
                            if (includeDigits && !includeUpper && !includeLower && !includeSymbols) return@FilterChip
                            includeDigits = !includeDigits
                            preview = regenerate()
                        },
                        label = { Text("0-9") },
                    )
                    FilterChip(
                        selected = includeSymbols,
                        onClick = {
                            if (includeSymbols && !includeUpper && !includeLower && !includeDigits) return@FilterChip
                            includeSymbols = !includeSymbols
                            preview = regenerate()
                        },
                        label = { Text("!@#") },
                    )
                    FilterChip(
                        selected = excludeAmbiguous,
                        onClick = {
                            excludeAmbiguous = !excludeAmbiguous
                            preview = regenerate()
                        },
                        label = { Text("No ambiguous") },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = enabled,
                        onClick = { preview = regenerate() },
                    ) {
                        Text("Regenerate")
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
                        Text("Apply Password")
                    }
                }
            }
        }
    }
}
