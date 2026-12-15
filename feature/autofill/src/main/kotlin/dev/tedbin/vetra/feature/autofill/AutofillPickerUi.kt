package dev.tedbin.vetra.feature.autofill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraCrystalShieldEmblem
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraHapticIntent
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.performReliableVetraHaptic
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun AutofillPickerContent(
    targetDomain: String,
    isUnlocked: Boolean,
    isBusy: Boolean,
    canUseBiometric: Boolean,
    isScreenRecording: Boolean,
    errorMessage: String?,
    searchQuery: String,
    entries: List<EntrySummary>,
    themeMode: VetraThemeMode,
    amoledBlack: Boolean,
    colorPalette: VetraColorPalette,
    onUnlockBiometric: () -> Unit,
    onUnlockPassword: (CharArray) -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectEntry: (EntrySummary) -> Unit,
    onCancel: () -> Unit,
) {
    // Non-saveable TextFieldState so master password never enters Android SavedState.
    val passwordState = remember { TextFieldState() }
    DisposableEffect(Unit) {
        onDispose { passwordState.clearText() }
    }

    VetraTheme(
        themeMode = themeMode,
        amoledBlack = amoledBlack,
        colorPalette = colorPalette,
        glassEnabled = false,
    ) {
        val view = LocalView.current
        val hapticsLevel = LocalVetraHapticsLevel.current
        val visualPolicy = LocalVetraVisualPolicy.current
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(
                        topStart = VetraM3eTokens.ModalSheetTopRadius,
                        topEnd = VetraM3eTokens.ModalSheetTopRadius,
                    ),
                    color = VetraM3eTokens.modalSurfaceContainerColor(),
                    border = visualPolicy.cardBorderStroke(MaterialTheme.colorScheme),
                    tonalElevation = 0.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = VetraSpacing.ScreenHorizontal, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
                    ) {
                        AutofillPickerHeader(targetDomain = targetDomain)
                        VetraScreenRecordingBanner(
                            visible = isScreenRecording,
                            message = stringResource(R.string.autofill_screen_recording_warning),
                        )
                        Text(
                            text = if (!isUnlocked) {
                                stringResource(R.string.autofill_picker_unlock_prompt, targetDomain)
                            } else {
                                stringResource(R.string.autofill_picker_select_prompt, targetDomain)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        errorMessage?.let { err ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = err,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }

                        if (!isUnlocked) {
                            AutofillLockedSection(
                                passwordState = passwordState,
                                isBusy = isBusy,
                                canUseBiometric = canUseBiometric,
                                isScreenRecording = isScreenRecording,
                                onUnlockBiometric = {
                                    performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.CONFIRM)
                                    onUnlockBiometric()
                                },
                                onUnlockPassword = { chars ->
                                    performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.CONFIRM)
                                    onUnlockPassword(chars)
                                },
                            )
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = onSearchChange,
                                label = { Text(stringResource(R.string.autofill_picker_search)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = VetraIcons.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(VetraIconSize.Action),
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (entries.isEmpty()) {
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.autofill_picker_empty),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentPadding = PaddingValues(vertical = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
                                ) {
                                    items(entries, key = { it.uuid }) { entry ->
                                        VetraConnectedCard(
                                            position = ConnectedCardPosition.Single,
                                            enabled = !isBusy,
                                            onClick = {
                                                performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.CONFIRM)
                                                onSelectEntry(entry)
                                            },
                                            border = visualPolicy.cardBorderStroke(MaterialTheme.colorScheme),
                                            shadowElevation = VetraM3eTokens.listCardShadowElevation(),
                                            contentPadding = PaddingValues(
                                                horizontal = VetraSpacing.CardPaddingHorizontal,
                                                vertical = VetraSpacing.CardPaddingVertical,
                                            ),
                                        ) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = entry.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (entry.subtitle.isNotBlank()) {
                                                    val displaySubtitle = if (isScreenRecording) {
                                                        "••••••••"
                                                    } else {
                                                        maskAutofillSubtitle(entry.subtitle)
                                                    }
                                                    VetraForceLtr {
                                                        Text(
                                                            text = displaySubtitle,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                passwordState.clearText()
                                onCancel()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.autofill_picker_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutofillPickerHeader(targetDomain: String) {
    val visualPolicy = LocalVetraVisualPolicy.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VetraCrystalShieldEmblem(
            size = 34.dp,
            primaryColor = MaterialTheme.colorScheme.primary,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.autofill_picker_title),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                border = visualPolicy.cardBorderStroke(MaterialTheme.colorScheme),
            ) {
                VetraForceLtr {
                    Text(
                        text = targetDomain,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AutofillLockedSection(
    passwordState: TextFieldState,
    isBusy: Boolean,
    canUseBiometric: Boolean,
    isScreenRecording: Boolean,
    onUnlockBiometric: () -> Unit,
    onUnlockPassword: (CharArray) -> Unit,
) {
    val submitPassword = {
        val chars = passwordState.text.toZeroizableCharArray()
        passwordState.clearText()
        onUnlockPassword(chars)
    }
    Column(verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap)) {
        if (canUseBiometric) {
            Button(
                enabled = !isBusy,
                onClick = onUnlockBiometric,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = VetraActionIcons.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.autofill_picker_biometric_btn))
            }
        }
        VetraSecurePasswordField(
            state = passwordState,
            label = stringResource(R.string.autofill_picker_master_password),
            enabled = !isBusy,
            isScreenRecordingActive = isScreenRecording,
            imeAction = ImeAction.Done,
            onKeyboardAction = submitPassword,
            revealLabel = stringResource(R.string.autofill_picker_reveal_password),
            hideLabel = stringResource(R.string.autofill_picker_hide_password),
        )
        Button(
            enabled = !isBusy,
            onClick = submitPassword,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(
                stringResource(
                    if (isBusy) R.string.autofill_picker_unlocking else R.string.autofill_picker_unlock_btn,
                ),
            )
        }
    }
}

internal fun maskAutofillSubtitle(raw: String): String {
    val clean = raw.trim()
    if (clean.length <= 2) return "••"
    val atIdx = clean.indexOf('@')
    return if (atIdx > 1 && atIdx < clean.lastIndex) {
        val local = clean.substring(0, atIdx)
        val domain = clean.substring(atIdx)
        val prefix = local.take(if (local.length > 3) 2 else 1)
        "$prefix•••$domain"
    } else {
        "${clean.take(2)}•••${clean.takeLast(1)}"
    }
}
