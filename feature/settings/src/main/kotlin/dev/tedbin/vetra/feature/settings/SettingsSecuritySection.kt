package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.segmentedItemShape
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.contentEqualsConstantTime
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 4.dp, top = 4.dp)
            .semantics { heading() },
    )
}

@Composable
internal fun SettingsSegmentedCard(
    index: Int,
    count: Int,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = segmentedItemShape(index = index, count = count),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
internal fun SettingsSecuritySection(
    state: SettingsUiState,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    onRekeyMasterPassword: (newPasswordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onPickRekeyKeyfile: () -> Unit,
    onClearRekeyKeyfile: () -> Unit,
    onClipboardDelayChanged: (Int) -> Unit,
    onAutoLockTimeoutChanged: (Int) -> Unit,
) {
    var showRekeyForm by remember { mutableStateOf(false) }
    var selectedKdfPreset by remember { mutableStateOf(KdfPreset.Argon2idBalanced) }
    var rekeyValidationError by remember { mutableStateOf<String?>(null) }
    val newPasswordState = remember { TextFieldState() }
    val confirmPasswordState = remember { TextFieldState() }
    val emptyPwError = stringResource(R.string.settings_rekey_empty_error)
    val mismatchPwError = stringResource(R.string.settings_rekey_mismatch_error)

    SettingsSectionHeader(stringResource(R.string.settings_section_security))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingsSegmentedCard(index = 0, count = 3) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_biometric_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = stringResource(R.string.settings_biometric_tier, state.hardwareKeystoreTier.name),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = if (state.hasBiometricEnrolled) {
                        stringResource(R.string.settings_biometric_enrolled, state.activeVaultName)
                    } else {
                        stringResource(R.string.settings_biometric_not_enrolled)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !state.isBusy && state.hardwareKeystoreTier != HardwareKeystoreTier.UNAVAILABLE,
                        onClick = onEnrollBiometric,
                    ) {
                        Text(
                            stringResource(
                                if (state.hasBiometricEnrolled) {
                                    R.string.settings_biometric_reenroll
                                } else {
                                    R.string.settings_biometric_enroll
                                },
                            ),
                        )
                    }
                    if (state.hasBiometricEnrolled) {
                        OutlinedButton(enabled = !state.isBusy, onClick = onDisableBiometric) {
                            Text(stringResource(R.string.settings_biometric_disable))
                        }
                    }
                }
            }
        }

        SettingsSegmentedCard(index = 1, count = 3) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.settings_master_key_title),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        enabled = !state.isBusy && !state.isReadOnlyLegacyKdbx3,
                        onClick = {
                            showRekeyForm = !showRekeyForm
                            rekeyValidationError = null
                            if (!showRekeyForm) {
                                newPasswordState.clearText()
                                confirmPasswordState.clearText()
                            }
                        },
                    ) {
                        Text(
                            stringResource(
                                if (showRekeyForm) R.string.settings_cancel else R.string.settings_change_master_pw,
                            ),
                        )
                    }
                }
                if (state.isReadOnlyLegacyKdbx3) {
                    Text(
                        text = stringResource(R.string.settings_kdbx3_readonly_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (showRekeyForm && !state.isReadOnlyLegacyKdbx3) {
                    VetraSecurePasswordField(
                        state = newPasswordState,
                        label = stringResource(R.string.settings_new_master_pw),
                        enabled = !state.isBusy,
                        isScreenRecordingActive = state.isScreenRecordingActive,
                        showStrengthMeter = true,
                        revealLabel = stringResource(R.string.settings_password_show),
                        hideLabel = stringResource(R.string.settings_password_hide),
                    )
                    VetraSecurePasswordField(
                        state = confirmPasswordState,
                        label = stringResource(R.string.settings_confirm_master_pw),
                        enabled = !state.isBusy,
                        isScreenRecordingActive = state.isScreenRecordingActive,
                        revealLabel = stringResource(R.string.settings_password_show),
                        hideLabel = stringResource(R.string.settings_password_hide),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KdfPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedKdfPreset == preset,
                                onClick = { selectedKdfPreset = preset },
                                label = { Text(preset.name.removePrefix("Argon2")) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !state.isBusy, onClick = onPickRekeyKeyfile) {
                            Text(
                                state.selectedRekeyKeyfileName?.let {
                                    stringResource(R.string.settings_keyfile_selected, it)
                                } ?: stringResource(R.string.settings_attach_keyfile),
                            )
                        }
                        if (state.selectedRekeyKeyfileName != null) {
                            OutlinedButton(enabled = !state.isBusy, onClick = onClearRekeyKeyfile) {
                                Text(stringResource(R.string.settings_clear))
                            }
                        }
                    }
                    Text(
                        text = if (state.selectedRekeyKeyfileName == null) {
                            stringResource(R.string.settings_rekey_no_keyfile_hint)
                        } else {
                            stringResource(R.string.settings_rekey_with_keyfile_hint, state.selectedRekeyKeyfileName)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    rekeyValidationError?.let { err ->
                        Text(text = err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        enabled = !state.isBusy,
                        onClick = {
                            val pwSeq = newPasswordState.text
                            val confirmSeq = confirmPasswordState.text
                            when {
                                pwSeq.isEmpty() -> rekeyValidationError = emptyPwError
                                !pwSeq.contentEqualsConstantTime(confirmSeq) -> rekeyValidationError = mismatchPwError
                                else -> {
                                    val chars = pwSeq.toZeroizableCharArray()
                                    newPasswordState.clearText()
                                    confirmPasswordState.clearText()
                                    rekeyValidationError = null
                                    showRekeyForm = false
                                    onRekeyMasterPassword(chars, selectedKdfPreset)
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.settings_apply_master_key))
                    }
                }
            }
        }

        SettingsSegmentedCard(index = 2, count = 3) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_anti_surveillance_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = stringResource(
                        if (state.isScreenRecordingActive) {
                            R.string.settings_screen_recording_active
                        } else {
                            R.string.settings_screen_recording_armed
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(stringResource(R.string.settings_clipboard_delay), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { sec ->
                        FilterChip(
                            selected = state.clipboardClearDelaySec == sec,
                            onClick = { onClipboardDelayChanged(sec) },
                            label = { Text("${sec}s") },
                        )
                    }
                }
                Text(stringResource(R.string.settings_autolock_timeout), style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        0 to stringResource(R.string.settings_timeout_immediate),
                        30 to "30s",
                        60 to stringResource(R.string.settings_timeout_1m),
                        300 to stringResource(R.string.settings_timeout_5m),
                    ).forEach { (sec, label) ->
                        FilterChip(
                            selected = state.autoLockBackgroundTimeoutSec == sec,
                            onClick = { onAutoLockTimeoutChanged(sec) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
    }
}
