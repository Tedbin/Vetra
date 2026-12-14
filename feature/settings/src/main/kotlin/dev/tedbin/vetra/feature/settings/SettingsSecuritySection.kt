package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSectionHeader
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSettingsActionRow
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.Argon2BenchmarkReport
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.contentEqualsConstantTime
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Argon2BenchmarkResult(
    val targetMs: Long,
    val memoryMiB: Int,
    val parallelism: Int,
    val recommendedIterations: Int,
    val estimatedUnlockMs: Long,
    val recommendedPreset: KdfPreset,
)

/** Converts real Rust Argon2id benchmark reports into UI calibration recommendations. */
object Argon2DeviceBenchmarker {
    fun recommendFromMeasuredMs(
        measuredMsPerIteration: Long,
        memoryMiB: Int = 64,
        parallelism: Int = 2,
        targetMs: Long = 1000L,
    ): Argon2BenchmarkResult {
        val safeTarget = targetMs.coerceIn(250L, 5_000L)
        val safeMem = memoryMiB.coerceIn(16, 256)
        val safePar = parallelism.coerceIn(1, 8)
        val perIter = measuredMsPerIteration.coerceAtLeast(1L)
        val iterations = ((safeTarget + perIter / 2L) / perIter).toInt().coerceIn(1, 32)
        val estimated = (iterations.toLong() * perIter).coerceAtLeast(perIter)
        val preset = if (iterations >= 4 && safeMem >= 64) KdfPreset.Argon2idHigh else KdfPreset.Argon2idBalanced
        return Argon2BenchmarkResult(safeTarget, safeMem, safePar, iterations, estimated, preset)
    }

    fun fromNativeReport(
        report: Argon2BenchmarkReport,
        targetMs: Long = 1000L,
    ): Argon2BenchmarkResult {
        val memMiB = (report.memoryBytes / (1024L * 1024L)).toInt().coerceIn(16, 256)
        val iterations = report.recommendedIterations.toInt().coerceIn(1, 32)
        val preset = if (iterations >= 4 && memMiB >= 64) KdfPreset.Argon2idHigh else KdfPreset.Argon2idBalanced
        return Argon2BenchmarkResult(
            targetMs = targetMs.coerceIn(250L, 5_000L),
            memoryMiB = memMiB,
            parallelism = report.parallelism.coerceIn(1, 8),
            recommendedIterations = iterations,
            estimatedUnlockMs = report.estimatedUnlockMs.coerceAtLeast(1L),
            recommendedPreset = preset,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsSecuritySection(
    state: SettingsUiState,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    onRekeyMasterPassword: (newPasswordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onScreenCaptureProtectionChanged: (Boolean) -> Unit,
    onPickRekeyKeyfile: () -> Unit,
    onClearRekeyKeyfile: () -> Unit,
    onClipboardDelayChanged: (Int) -> Unit,
    onAutoLockTimeoutChanged: (Int) -> Unit,
    onRunArgon2Benchmark: (suspend (memoryMiB: Int, parallelism: Int, targetMs: Long) -> Argon2BenchmarkResult)? = null,
    onGenerateXmlV2Keyx: (() -> Unit)? = null,
) {
    var showRekeySheet by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val ext = LocalVetraExtendedColors.current
    val canTapEnroll = !state.isBusy && state.biometricHardwareAvailable
    val hasHwKeystore = state.hardwareKeystoreTier != HardwareKeystoreTier.UNAVAILABLE
    val tierColor = if (hasHwKeystore) ext.hardwareBadgeContainer else cs.surfaceVariant
    val tierContentColor = if (hasHwKeystore) ext.hardwareBadgeContent else cs.onSurfaceVariant

    VetraSectionHeader(stringResource(R.string.settings_section_security))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        VetraSegmentedCard(index = 0, count = 4) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    VetraIconBadge(icon = VetraActionIcons.Fingerprint)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.settings_biometric_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = when {
                                state.hasBiometricEnrolled -> stringResource(R.string.settings_biometric_enrolled, state.activeVaultName)
                                state.biometricHardwareAvailable && !state.biometricSystemEnrolled -> stringResource(R.string.settings_biometric_system_unenrolled)
                                else -> stringResource(R.string.settings_biometric_not_enrolled)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    val tierLabel = when (state.hardwareKeystoreTier) {
                        HardwareKeystoreTier.STRONG_BOX -> stringResource(R.string.settings_biometric_tier_strongbox)
                        HardwareKeystoreTier.TEE -> stringResource(R.string.settings_biometric_tier_tee)
                        HardwareKeystoreTier.UNAVAILABLE -> stringResource(R.string.settings_biometric_tier_unavailable)
                    }
                    VetraStatusPill(text = tierLabel, containerColor = tierColor, contentColor = tierContentColor)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = canTapEnroll, onClick = onEnrollBiometric) {
                        Text(
                            stringResource(
                                when {
                                    state.hasBiometricEnrolled -> R.string.settings_biometric_reenroll
                                    !state.biometricSystemEnrolled && state.biometricHardwareAvailable -> R.string.settings_biometric_open_system
                                    else -> R.string.settings_biometric_enroll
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

        val captureEnabled = state.screenCaptureProtectionEnabled
        VetraSegmentedCard(index = 1, count = 4, onClick = { onScreenCaptureProtectionChanged(!captureEnabled) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraIconBadge(
                        icon = VetraIcons.Security,
                        containerColor = if (captureEnabled) cs.primaryContainer.copy(alpha = 0.72f) else cs.errorContainer,
                        contentColor = if (captureEnabled) cs.onPrimaryContainer else cs.error,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.settings_screen_capture_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(if (captureEnabled) R.string.settings_screen_capture_on_desc else R.string.settings_screen_capture_off_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (captureEnabled) cs.onSurfaceVariant else cs.error,
                        )
                    }
                    Switch(checked = captureEnabled, onCheckedChange = onScreenCaptureProtectionChanged)
                }
                if (captureEnabled && state.isScreenRecordingActive) {
                    VetraStatusPill(
                        text = stringResource(R.string.settings_screen_recording_active),
                        containerColor = cs.errorContainer,
                        contentColor = cs.onErrorContainer,
                    )
                }
            }
        }

        VetraSegmentedCard(index = 2, count = 4) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VetraIconBadge(icon = VetraIcons.Vault)
                    Text(stringResource(R.string.settings_anti_surveillance_title), style = MaterialTheme.typography.titleSmall)
                }
                Text(stringResource(R.string.settings_clipboard_delay), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { sec ->
                        FilterChip(
                            selected = state.clipboardClearDelaySec == sec,
                            onClick = { onClipboardDelayChanged(sec) },
                            label = { Text(stringResource(R.string.settings_seconds_format, sec)) },
                        )
                    }
                }
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                Text(stringResource(R.string.settings_autolock_timeout), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        0 to stringResource(R.string.settings_timeout_immediate),
                        30 to stringResource(R.string.settings_seconds_format, 30),
                        60 to stringResource(R.string.settings_timeout_1m),
                        300 to stringResource(R.string.settings_timeout_5m),
                    ).forEach { (sec, label) ->
                        FilterChip(selected = state.autoLockBackgroundTimeoutSec == sec, onClick = { onAutoLockTimeoutChanged(sec) }, label = { Text(label) })
                    }
                }
            }
        }

        VetraSegmentedCard(index = 3, count = 4, onClick = if (!state.isBusy && !state.isReadOnlyLegacyKdbx3) ({ showRekeySheet = true }) else null) {
            VetraSettingsActionRow(
                icon = VetraIcons.Key,
                title = stringResource(R.string.settings_master_key_title),
                subtitle = stringResource(if (state.isReadOnlyLegacyKdbx3) R.string.settings_kdbx3_readonly_hint else R.string.settings_master_key_sheet_desc),
            )
        }
    }

    if (showRekeySheet && !state.isReadOnlyLegacyKdbx3) {
        MasterKeyRekeySheet(
            state = state,
            onPickRekeyKeyfile = onPickRekeyKeyfile,
            onClearRekeyKeyfile = onClearRekeyKeyfile,
            onRunArgon2Benchmark = onRunArgon2Benchmark,
            onGenerateXmlV2Keyx = onGenerateXmlV2Keyx,
            onRekeyMasterPassword = { chars, preset -> showRekeySheet = false; onRekeyMasterPassword(chars, preset) },
            onDismiss = { showRekeySheet = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MasterKeyRekeySheet(
    state: SettingsUiState,
    onPickRekeyKeyfile: () -> Unit,
    onClearRekeyKeyfile: () -> Unit,
    onRunArgon2Benchmark: (suspend (memoryMiB: Int, parallelism: Int, targetMs: Long) -> Argon2BenchmarkResult)?,
    onGenerateXmlV2Keyx: (() -> Unit)?,
    onRekeyMasterPassword: (newPasswordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selectedKdfPreset by remember { mutableStateOf(KdfPreset.Argon2idBalanced) }
    var benchmarkResult by remember { mutableStateOf<Argon2BenchmarkResult?>(null) }
    var isBenchmarking by remember { mutableStateOf(false) }
    var rekeyValidationError by remember { mutableStateOf<String?>(null) }
    val newPasswordState = remember { TextFieldState() }
    val confirmPasswordState = remember { TextFieldState() }
    val emptyPwError = stringResource(R.string.settings_rekey_empty_error)
    val mismatchPwError = stringResource(R.string.settings_rekey_mismatch_error)

    DisposableEffect(Unit) {
        onDispose { newPasswordState.clearText(); confirmPasswordState.clearText() }
    }

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_master_key_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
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
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KdfPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = selectedKdfPreset == preset,
                        onClick = { selectedKdfPreset = preset },
                        label = {
                            Text(
                                stringResource(
                                    when (preset) {
                                        KdfPreset.Argon2idBalanced -> R.string.settings_kdf_balanced
                                        KdfPreset.Argon2idHigh -> R.string.settings_kdf_high
                                        KdfPreset.Argon2dCompat -> R.string.settings_kdf_compat
                                    },
                                ),
                            )
                        },
                    )
                }
            }
            Text(
                text = stringResource(
                    when (selectedKdfPreset) {
                        KdfPreset.Argon2idBalanced -> R.string.settings_argon2_preset_balanced_desc
                        KdfPreset.Argon2idHigh -> R.string.settings_argon2_preset_high_desc
                        KdfPreset.Argon2dCompat -> R.string.settings_argon2_preset_compat_desc
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onRunArgon2Benchmark != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !state.isBusy && !isBenchmarking,
                        onClick = {
                            isBenchmarking = true
                            scope.launch {
                                val result = runCatching { withContext(Dispatchers.Default) { onRunArgon2Benchmark(64, 2, 1000L) } }.getOrNull()
                                if (result != null) {
                                    benchmarkResult = result
                                    selectedKdfPreset = result.recommendedPreset
                                }
                                isBenchmarking = false
                            }
                        },
                    ) {
                        Text(stringResource(if (isBenchmarking) R.string.settings_argon2_benchmark_running else R.string.settings_argon2_benchmark_action))
                    }
                    benchmarkResult?.let { res ->
                        VetraStatusPill(
                            text = stringResource(R.string.settings_argon2_benchmark_result, res.memoryMiB, res.recommendedIterations, res.estimatedUnlockMs),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !state.isBusy, onClick = onPickRekeyKeyfile) {
                    Text(
                        text = state.selectedRekeyKeyfileName?.let { stringResource(R.string.settings_keyfile_selected, it) }
                            ?: stringResource(R.string.settings_attach_keyfile),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onGenerateXmlV2Keyx != null) {
                    OutlinedButton(enabled = !state.isBusy, onClick = onGenerateXmlV2Keyx) {
                        Text(stringResource(R.string.settings_generate_keyx_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (state.selectedRekeyKeyfileName != null) {
                    OutlinedButton(enabled = !state.isBusy, onClick = onClearRekeyKeyfile) { Text(stringResource(R.string.settings_clear)) }
                }
            }
            Text(
                text = if (state.selectedRekeyKeyfileName == null) stringResource(R.string.settings_rekey_no_keyfile_hint)
                else stringResource(R.string.settings_rekey_with_keyfile_hint, state.selectedRekeyKeyfileName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            rekeyValidationError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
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
                            onRekeyMasterPassword(chars, selectedKdfPreset)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.settings_apply_master_key)) }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
