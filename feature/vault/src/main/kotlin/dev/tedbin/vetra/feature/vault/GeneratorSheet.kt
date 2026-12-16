package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.designsystem.rememberHighlightedPassword
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import kotlin.math.roundToInt

/**
 * Unified embedded CSPRNG generator modal bottom sheet used inside entry editors.
 * Supports Password (with min-count rules), Passphrase (with separator), PIN, and
 * Username / Local RFC 5233 `+` Email Alias, sharing non-secret preferences with [GeneratorScreen].
 */
@Composable
fun GeneratorSheet(
    targetState: TextFieldState? = null,
    isScreenRecordingActive: Boolean = false,
    onApplyPassword: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val extended = LocalVetraExtendedColors.current

    var prefs by remember { mutableStateOf(GeneratorPreferencesStore.load(context)) }
    var sheetMode by remember {
        mutableStateOf(
            when (prefs.selectedMode) {
                GeneratorMode.PASSPHRASE -> SheetGeneratorMode.PASSPHRASE
                GeneratorMode.PIN -> SheetGeneratorMode.PIN
                GeneratorMode.USERNAME_ALIAS -> SheetGeneratorMode.USERNAME_ALIAS
                else -> SheetGeneratorMode.PASSWORD
            },
        )
    }

    var previewChars by remember { mutableStateOf(CharArray(0)) }
    val previewText = remember(previewChars) { String(previewChars) }
    val sessionHistory = remember { mutableStateListOf<String>() }

    fun generateCharsFor(mode: SheetGeneratorMode, state: GeneratorPrefsState): CharArray = when (mode) {
        SheetGeneratorMode.PASSWORD -> generatePasswordCharsWithMinRules(
            length = state.pwLength,
            includeUppercase = state.pwUpper,
            includeLowercase = state.pwLower,
            includeDigits = state.pwDigits,
            includeSymbols = state.pwSymbols,
            excludeSimilar = state.pwExcludeSimilar,
            excludeAmbiguous = state.pwExcludeAmbiguous,
            minUppercase = state.pwMinUpper,
            minLowercase = state.pwMinLower,
            minDigits = state.pwMinDigits,
            minSymbols = state.pwMinSymbols,
            customSymbols = state.pwCustomSymbols,
            excludedSymbols = state.pwExcludedSymbols,
        )

        SheetGeneratorMode.PASSPHRASE -> generatePassphraseValue(
            wordCount = state.phraseWords,
            separator = state.phraseSeparator,
            capitalize = state.phraseCapitalize,
            includeNumber = state.phraseIncludeNumber,
            fixedWord = state.phraseFixedWord,
        ).toCharArray()

        SheetGeneratorMode.PIN -> generatePinValue(state.pinLength).toCharArray()

        SheetGeneratorMode.USERNAME_ALIAS -> generateUsernameOrAliasValue(
            subMode = state.aliasSubMode,
            usernameLength = state.usernameLength,
            usernameIncludeDigits = state.usernameIncludeDigits,
            usernameCapitalize = state.usernameCapitalize,
            usernamePrefix = state.usernamePrefix,
            baseEmail = state.aliasBaseEmail,
            aliasTagLength = state.aliasTagLength,
        ).toCharArray()
    }

    fun regenerate(
        mode: SheetGeneratorMode = sheetMode,
        state: GeneratorPrefsState = prefs,
        recordHistory: Boolean = true,
    ) {
        val prev = String(previewChars)
        val nextChars = generateCharsFor(mode, state)
        val nextStr = String(nextChars)
        if (recordHistory && prev.isNotEmpty() && prev != nextStr) {
            sessionHistory.remove(prev)
            sessionHistory.add(0, prev)
            while (sessionHistory.size > 5) sessionHistory.removeAt(sessionHistory.lastIndex)
        }
        previewChars.fill('\u0000')
        previewChars = nextChars
    }

    fun updatePrefs(next: GeneratorPrefsState, shouldRegenerate: Boolean) {
        prefs = next
        GeneratorPreferencesStore.save(context, next)
        if (shouldRegenerate) regenerate(mode = sheetMode, state = next)
    }

    LaunchedEffect(Unit) { regenerate(recordHistory = false) }
    DisposableEffect(Unit) {
        onDispose {
            previewChars.fill('\u0000')
            previewChars = CharArray(0)
            sessionHistory.clear()
        }
    }

    val entropyReport = remember(previewText) { PasswordEntropyEstimator.estimate(previewText) }
    val entropyBits = entropyReport.entropyBits.roundToInt()
    val (strengthTier, strengthLabelRes) = when (entropyReport.level) {
        PasswordStrengthLevel.VERY_WEAK -> 0 to R.string.gen_strength_very_weak
        PasswordStrengthLevel.WEAK -> 1 to R.string.gen_strength_weak
        PasswordStrengthLevel.FAIR -> 2 to R.string.gen_strength_fair
        PasswordStrengthLevel.STRONG -> 3 to R.string.gen_strength_strong
        PasswordStrengthLevel.VERY_STRONG -> 4 to R.string.gen_strength_very_strong
    }
    val animatedFraction by animateFloatAsState(
        targetValue = (entropyBits / 100f).coerceIn(0.12f, 1f),
        animationSpec = tween(if (reducedMotion) 0 else VetraMotionTokens.SHARED_AXIS_DURATION_MS),
        label = "gen_strength_fraction",
    )
    val animatedBarColor by animateColorAsState(
        targetValue = when (strengthTier) {
            0 -> extended.strengthWeak
            1 -> extended.strengthFair
            2 -> extended.strengthGood
            else -> extended.strengthStrong
        },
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
                VetraPasswordStrengthBadge(label = stringResource(strengthLabelRes), tier = strengthTier)
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = monicaFrostedCardColors(),
                border = monicaFrostedCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (isScreenRecordingActive) {
                                Text(
                                    text = stringResource(R.string.gen_monica_masked_preview),
                                    style = VetraSecretTypography.passwordMono,
                                )
                            } else {
                                VetraForceLtr {
                                    Text(
                                        text = rememberHighlightedPassword(previewText),
                                        style = VetraSecretTypography.passwordMono,
                                    )
                                }
                            }
                        }
                        FilledTonalIconButton(
                            onClick = { haptics.segmentTick(); regenerate() },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = VetraActionIcons.Sync,
                                contentDescription = stringResource(R.string.gen_regenerate),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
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
                            text = stringResource(R.string.gen_crack_time_estimate, entropyReport.crackTimeLabel),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.gen_monica_entropy_bits, entropyBits),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SheetGeneratorMode.entries.forEach { mode ->
                    FilterChip(
                        selected = sheetMode == mode,
                        onClick = {
                            haptics.segmentTick()
                            sheetMode = mode
                            regenerate(mode = mode)
                        },
                        label = { Text(stringResource(mode.labelRes)) },
                    )
                }
            }

            GeneratorSheetModeControls(
                sheetMode = sheetMode,
                prefs = prefs,
                onUpdatePrefs = ::updatePrefs,
            )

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
                                .heightIn(min = 48.dp)
                                .clickable {
                                    haptics.segmentTick()
                                    previewChars.fill('\u0000')
                                    previewChars = old.toCharArray()
                                },
                        ) {
                            Text(
                                text = old,
                                style = VetraSecretTypography.passwordMono,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.edit_cancel)) }
                Button(
                    enabled = previewText.isNotEmpty(),
                    onClick = {
                        haptics.confirm()
                        targetState?.setTextAndPlaceCursorAtEnd(previewText)
                        onApplyPassword?.invoke(previewText)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.gen_apply)) }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
