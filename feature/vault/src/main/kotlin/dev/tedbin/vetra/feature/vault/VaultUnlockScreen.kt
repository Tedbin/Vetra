package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.tedbin.vetra.core.designsystem.VetraAmbientBackdrop
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.contentEqualsConstantTime
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import kotlin.math.roundToInt

internal object VaultUnlockAutoBiometricGate {
    fun shouldAutoTriggerBiometric(
        hasBiometricSlot: Boolean,
        isUnlocking: Boolean,
        showCreateDialog: Boolean,
        hasAttemptedAutoBiometric: Boolean,
        isWindowFocused: Boolean,
        isResumed: Boolean,
    ): Boolean = hasBiometricSlot &&
        !isUnlocking &&
        !showCreateDialog &&
        !hasAttemptedAutoBiometric &&
        isWindowFocused &&
        isResumed

    fun canSubmitPassword(isUnlocking: Boolean): Boolean = !isUnlocking
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultUnlockScreen(
    glassState: VetraGlassState,
    activeVaultName: String,
    boundSafUriDisplay: String?,
    selectedKeyfileName: String?,
    isUnlocking: Boolean,
    errorMessage: String?,
    hasBiometricSlot: Boolean,
    isScreenRecordingActive: Boolean = false,
    onUnlockWithPassword: (CharArray) -> Unit,
    onUnlockWithBiometric: () -> Unit,
    onPickKeyfile: () -> Unit,
    onClearKeyfile: () -> Unit,
    onPickVaultFile: () -> Unit,
    onCreateNewVault: (vaultName: String, passwordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Plain remember (never rememberSaveable) so master password is NEVER saved in Bundles.
    val passwordState = remember { TextFieldState() }
    DisposableEffect(Unit) { onDispose { passwordState.clearText() } }
    var showCreateDialog by remember { mutableStateOf(false) }
    var hasAttemptedAutoBiometric by remember(activeVaultName, boundSafUriDisplay) { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    val haptics = rememberVetraHaptics()
    val reducedMotion = isVetraReducedMotionEnabled
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(
        hasBiometricSlot,
        isUnlocking,
        showCreateDialog,
        hasAttemptedAutoBiometric,
        isWindowFocused,
        isResumed,
    ) {
        if (VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot = hasBiometricSlot,
                isUnlocking = isUnlocking,
                showCreateDialog = showCreateDialog,
                hasAttemptedAutoBiometric = hasAttemptedAutoBiometric,
                isWindowFocused = isWindowFocused,
                isResumed = isResumed,
            )
        ) {
            withFrameNanos { }
            if (!isUnlocking && !showCreateDialog && !hasAttemptedAutoBiometric) {
                hasAttemptedAutoBiometric = true
                onUnlockWithBiometric()
            }
        }
    }

    LaunchedEffect(errorMessage) {
        if (!errorMessage.isNullOrBlank()) {
            haptics.reject()
            if (!reducedMotion) {
                shakeOffset.snapTo(0f)
                val amplitudes = listOf(18f, -18f, 12f, -12f, 6f, -6f, 0f)
                for (target in amplitudes) {
                    shakeOffset.animateTo(
                        targetValue = target,
                        animationSpec = spring(dampingRatio = 0.5f, stiffness = 2400f),
                    )
                }
            }
        }
    }

    fun submitPassword() {
        if (!VaultUnlockAutoBiometricGate.canSubmitPassword(isUnlocking)) return
        val chars = passwordState.text.toZeroizableCharArray()
        passwordState.clearText()
        onUnlockWithPassword(chars)
    }

    VetraAmbientBackdrop(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            Icon(
                imageVector = VetraIcons.Vault,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Text(
                text = "Vetra",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = if (boundSafUriDisplay != null) {
                    stringResource(R.string.unlock_vault_saf, activeVaultName)
                } else {
                    stringResource(R.string.unlock_vault_local, activeVaultName)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            VetraGlassCard(
                glassState = glassState,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(shakeOffset.value.roundToInt(), 0) },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.unlock_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (hasBiometricSlot) {
                        Button(
                            enabled = !isUnlocking,
                            onClick = onUnlockWithBiometric,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(VetraIcons.Key, contentDescription = null)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(stringResource(R.string.unlock_biometric_hero))
                        }
                    }
                    VetraSecurePasswordField(
                        state = passwordState,
                        label = stringResource(R.string.unlock_master_password),
                        enabled = !isUnlocking,
                        isScreenRecordingActive = isScreenRecordingActive,
                        revealLabel = stringResource(R.string.unlock_show),
                        hideLabel = stringResource(R.string.unlock_hide),
                        imeAction = ImeAction.Done,
                        onKeyboardAction = ::submitPassword,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            enabled = !isUnlocking,
                            onClick = onPickKeyfile,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                selectedKeyfileName?.let { stringResource(R.string.unlock_keyfile_selected, it) }
                                    ?: stringResource(R.string.unlock_attach_keyfile),
                            )
                        }
                        if (selectedKeyfileName != null) {
                            TextButton(enabled = !isUnlocking, onClick = onClearKeyfile) {
                                Text(stringResource(R.string.unlock_clear))
                            }
                        }
                    }
                    if (errorMessage != null) {
                        Text(
                            text = errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Button(
                        enabled = !isUnlocking,
                        onClick = ::submitPassword,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isUnlocking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                        }
                        Text(
                            stringResource(
                                if (isUnlocking) R.string.unlock_unlocking else R.string.unlock_action,
                            ),
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(enabled = !isUnlocking, onClick = onPickVaultFile) {
                    Text(stringResource(R.string.unlock_open_external))
                }
                OutlinedButton(enabled = !isUnlocking, onClick = { showCreateDialog = true }) {
                    Text(stringResource(R.string.unlock_create_new))
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateVaultDialog(
            isScreenRecordingActive = isScreenRecordingActive,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, chars, preset ->
                showCreateDialog = false
                onCreateNewVault(name, chars, preset)
            },
        )
    }
}

@Composable
private fun CreateVaultDialog(
    isScreenRecordingActive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (vaultName: String, passwordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
) {
    val defaultVaultName = stringResource(R.string.unlock_default_vault_name)
    val errNameRequired = stringResource(R.string.unlock_err_name_required)
    val errPwRequired = stringResource(R.string.unlock_err_password_required)
    val errPwMismatch = stringResource(R.string.unlock_err_password_mismatch)
    val focusManager = LocalFocusManager.current
    var vaultName by remember { mutableStateOf(defaultVaultName) }
    var selectedPreset by remember { mutableStateOf(KdfPreset.Argon2idBalanced) }
    var localError by remember { mutableStateOf<String?>(null) }
    val pwState = remember { TextFieldState() }
    val confirmState = remember { TextFieldState() }
    DisposableEffect(Unit) { onDispose { pwState.clearText(); confirmState.clearText() } }

    fun submitCreate() {
        val pwSeq = pwState.text
        val confirmSeq = confirmState.text
        when {
            vaultName.isBlank() -> localError = errNameRequired
            pwSeq.isEmpty() -> localError = errPwRequired
            !pwSeq.contentEqualsConstantTime(confirmSeq) -> localError = errPwMismatch
            else -> {
                val chars = pwSeq.toZeroizableCharArray()
                pwState.clearText()
                confirmState.clearText()
                onConfirm(vaultName.trim(), chars, selectedPreset)
            }
        }
    }

    VetraDialog(
        onDismissRequest = {
            pwState.clearText()
            confirmState.clearText()
            onDismiss()
        },
        title = stringResource(R.string.unlock_create_new),
        icon = VetraIcons.Vault,
        confirmButton = {
            Button(onClick = ::submitCreate) { Text(stringResource(R.string.group_create)) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    pwState.clearText()
                    confirmState.clearText()
                    onDismiss()
                },
            ) { Text(stringResource(R.string.group_cancel)) }
        },
    ) {
        OutlinedTextField(
            value = vaultName,
            onValueChange = { vaultName = it },
            label = { Text(stringResource(R.string.edit_title_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        VetraSecurePasswordField(
            state = pwState,
            label = stringResource(R.string.unlock_master_password),
            isScreenRecordingActive = isScreenRecordingActive,
            imeAction = ImeAction.Next,
            onKeyboardAction = { focusManager.moveFocus(FocusDirection.Down) },
        )
        VetraSecurePasswordField(
            state = confirmState,
            label = stringResource(R.string.unlock_confirm_master_password),
            isScreenRecordingActive = isScreenRecordingActive,
            imeAction = ImeAction.Done,
            onKeyboardAction = ::submitCreate,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KdfPreset.entries.forEach { preset ->
                FilterChip(
                    selected = selectedPreset == preset,
                    onClick = { selectedPreset = preset },
                    label = {
                        Text(
                            stringResource(
                                when (preset) {
                                    KdfPreset.Argon2idBalanced -> R.string.unlock_kdf_balanced
                                    KdfPreset.Argon2idHigh -> R.string.unlock_kdf_high
                                    KdfPreset.Argon2dCompat -> R.string.unlock_kdf_compat
                                },
                            ),
                        )
                    },
                )
            }
        }
        if (localError != null) {
            Text(
                text = localError!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
