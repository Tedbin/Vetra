package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberHighlightedPassword
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.session.PassphraseGeneratorConfig
import dev.tedbin.vetra.core.session.PasswordGenerator
import dev.tedbin.vetra.core.session.PasswordGeneratorConfig
import kotlin.math.roundToInt

private enum class GeneratorPreset {
    STRONG,
    MEMORABLE,
    PIN,
}

/**
 * Standalone reusable CSPRNG password & passphrase generator modal bottom sheet.
 * Includes live preview, animated strength bar, estimated crack time, quick presets,
 * length/character sliders, and ephemeral session history.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeneratorSheet(
    targetState: TextFieldState? = null,
    isScreenRecordingActive: Boolean = false,
    onApplyPassword: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val extended = LocalVetraExtendedColors.current

    var activePreset by remember { mutableStateOf(GeneratorPreset.STRONG) }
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

    var preview by remember { mutableStateOf("") }
    val sessionHistory = remember { mutableStateListOf<String>() }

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

    fun regenerate(isPassphrase: Boolean = passphraseMode, recordHistory: Boolean = true) {
        val chars = if (isPassphrase) {
            PasswordGenerator.generatePassphrase(currentPassphraseConfig())
        } else {
            PasswordGenerator.generate(currentRandomConfig())
        }
        val next = try {
            String(chars)
        } finally {
            chars.fill('\u0000')
        }
        if (recordHistory && preview.isNotEmpty() && preview != next) {
            sessionHistory.remove(preview)
            sessionHistory.add(0, preview)
            while (sessionHistory.size > 5) {
                sessionHistory.removeAt(sessionHistory.lastIndex)
            }
        }
        preview = next
    }

    LaunchedEffect(Unit) {
        regenerate(isPassphrase = false, recordHistory = false)
    }

    DisposableEffect(Unit) {
        onDispose {
            preview = ""
            sessionHistory.clear()
        }
    }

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
    val crackTimeRes = when {
        entropyBits < 36 -> R.string.gen_crack_instant
        entropyBits < 56 -> R.string.gen_crack_hours
        entropyBits < 78 -> R.string.gen_crack_years
        else -> R.string.gen_crack_centuries
    }
    val targetFraction = (entropyBits / 100f).coerceIn(0.12f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(if (reducedMotion) 0 else VetraMotionTokens.SHARED_AXIS_DURATION_MS),
        label = "gen_strength_fraction",
    )
    val targetBarColor = when (strengthTier) {
        0 -> extended.strengthWeak
        1 -> extended.strengthFair
        2 -> extended.strengthGood
        else -> extended.strengthStrong
    }
    val animatedBarColor by animateColorAsState(
        targetValue = targetBarColor,
        animationSpec = tween(if (reducedMotion) 0 else VetraMotionTokens.SHARED_AXIS_DURATION_MS),
        label = "gen_strength_color",
    )

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(VetraExtraIcons.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = stringResource(R.string.gen_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                VetraPasswordStrengthBadge(
                    label = stringResource(strengthLabelRes),
                    tier = strengthTier,
                )
            }

            // Live generated preview card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (isScreenRecordingActive) {
                                Text("••••••••••••••••", style = VetraSecretTypography.passwordMono)
                            } else {
                                Text(
                                    text = rememberHighlightedPassword(preview),
                                    style = VetraSecretTypography.passwordMono,
                                )
                            }
                        }
                        FilledTonalIconButton(
                            onClick = {
                                haptics.segmentTick()
                                regenerate()
                            },
                        ) {
                            Icon(
                                imageVector = VetraActionIcons.Refresh,
                                contentDescription = stringResource(R.string.gen_regenerate),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    // Animated strength progress bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(animatedBarColor),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.gen_crack_time_label, stringResource(crackTimeRes)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "$entropyBits bits",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Quick presets
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activePreset == GeneratorPreset.STRONG,
                    onClick = {
                        haptics.segmentTick()
                        activePreset = GeneratorPreset.STRONG
                        passphraseMode = false
                        length = 20
                        includeUpper = true; includeLower = true; includeDigits = true; includeSymbols = true
                        regenerate(isPassphrase = false)
                    },
                    label = { Text(stringResource(R.string.gen_preset_strong)) },
                )
                FilterChip(
                    selected = activePreset == GeneratorPreset.MEMORABLE,
                    onClick = {
                        haptics.segmentTick()
                        activePreset = GeneratorPreset.MEMORABLE
                        passphraseMode = true
                        wordCount = 5; capitalizeWords = true; includeNumber = true
                        regenerate(isPassphrase = true)
                    },
                    label = { Text(stringResource(R.string.gen_preset_memorable)) },
                )
                FilterChip(
                    selected = activePreset == GeneratorPreset.PIN,
                    onClick = {
                        haptics.segmentTick()
                        activePreset = GeneratorPreset.PIN
                        passphraseMode = false
                        length = 6
                        includeUpper = false; includeLower = false; includeDigits = true; includeSymbols = false
                        regenerate(isPassphrase = false)
                    },
                    label = { Text(stringResource(R.string.gen_preset_pin)) },
                )
            }

            if (passphraseMode) {
                Text(stringResource(R.string.gen_words_count, wordCount), style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = wordCount.toFloat(),
                    onValueChange = { wordCount = it.roundToInt().coerceIn(3, 10) },
                    onValueChangeFinished = { regenerate(isPassphrase = true) },
                    valueRange = 3f..10f,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = capitalizeWords,
                        onClick = { capitalizeWords = !capitalizeWords; regenerate(isPassphrase = true) },
                        label = { Text(stringResource(R.string.gen_capitalize)) },
                    )
                    FilterChip(
                        selected = includeNumber,
                        onClick = { includeNumber = !includeNumber; regenerate(isPassphrase = true) },
                        label = { Text(stringResource(R.string.gen_include_number)) },
                    )
                }
            } else {
                Text(stringResource(R.string.gen_length, length), style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = length.toFloat(),
                    onValueChange = { length = it.roundToInt().coerceIn(4, 64) },
                    onValueChangeFinished = { regenerate(isPassphrase = false) },
                    valueRange = 4f..64f,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        Triple("A-Z", includeUpper) { if (!includeUpper || includeLower || includeDigits || includeSymbols) { includeUpper = !includeUpper; regenerate(false) } },
                        Triple("a-z", includeLower) { if (!includeLower || includeUpper || includeDigits || includeSymbols) { includeLower = !includeLower; regenerate(false) } },
                        Triple("0-9", includeDigits) { if (!includeDigits || includeUpper || includeLower || includeSymbols) { includeDigits = !includeDigits; regenerate(false) } },
                        Triple("!@#", includeSymbols) { if (!includeSymbols || includeUpper || includeLower || includeDigits) { includeSymbols = !includeSymbols; regenerate(false) } },
                    ).forEach { (lbl, sel, toggle) ->
                        FilterChip(selected = sel, onClick = toggle, label = { Text(lbl) })
                    }
                    FilterChip(
                        selected = excludeAmbiguous,
                        onClick = { excludeAmbiguous = !excludeAmbiguous; regenerate(isPassphrase = false) },
                        label = { Text("No 0O1lI") },
                    )
                }
            }

            if (sessionHistory.isNotEmpty() && !isScreenRecordingActive) {
                Text(
                    text = stringResource(R.string.gen_history_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    sessionHistory.forEach { old ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptics.segmentTick()
                                    preview = old
                                },
                        ) {
                            Text(
                                text = old,
                                style = VetraSecretTypography.passwordMono,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.edit_cancel)) }
                Button(
                    enabled = preview.isNotEmpty(),
                    onClick = {
                        haptics.confirm()
                        targetState?.setTextAndPlaceCursorAtEnd(preview)
                        onApplyPassword?.invoke(preview)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.gen_apply)) }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
