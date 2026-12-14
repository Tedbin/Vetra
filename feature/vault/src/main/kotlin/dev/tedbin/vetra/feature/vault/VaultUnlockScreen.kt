package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import dev.tedbin.vetra.core.designsystem.*
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.BiometricCompositeKeyStore
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.contentEqualsConstantTime
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import kotlin.math.roundToInt

@Immutable
data class RecentVaultItem(
    val vaultId: String,
    val displayName: String,
    val sourceSummary: String,
    val isSafBacked: Boolean = false,
    val lastOpenedEpochMs: Long = 0L,
)

@Immutable
data class VaultSwitchState(
    val displayedVaultId: String?,
    val displayedVaultName: String,
    val displayedSourceSummary: String?,
    val recentVaults: List<RecentVaultItem> = emptyList(),
    val isSwitching: Boolean = false,
    val switchingTargetVaultId: String? = null,
    val lastError: String? = null,
)

/** Pure state machine for flicker-free recent `.kdbx` vault switching. */
object RecentVaultSwitcherReducer {
    fun normalizeRecent(items: List<RecentVaultItem>, maxItems: Int = 8): List<RecentVaultItem> =
        items.groupBy { it.vaultId }.values
            .map { group -> group.maxBy { it.lastOpenedEpochMs } }
            .sortedByDescending { it.lastOpenedEpochMs }
            .take(maxItems)

    fun startSwitch(state: VaultSwitchState, targetVaultId: String): VaultSwitchState {
        if (state.isSwitching || targetVaultId == state.displayedVaultId) return state
        if (state.recentVaults.none { it.vaultId == targetVaultId }) return state
        return state.copy(isSwitching = true, switchingTargetVaultId = targetVaultId, lastError = null)
    }

    fun completeSwitch(state: VaultSwitchState, activated: RecentVaultItem, nowEpochMs: Long): VaultSwitchState {
        val promoted = activated.copy(lastOpenedEpochMs = nowEpochMs)
        return state.copy(
            displayedVaultId = promoted.vaultId,
            displayedVaultName = promoted.displayName,
            displayedSourceSummary = promoted.sourceSummary,
            recentVaults = normalizeRecent(state.recentVaults + promoted),
            isSwitching = false,
            switchingTargetVaultId = null,
            lastError = null,
        )
    }

    fun failSwitch(state: VaultSwitchState, errorMessage: String): VaultSwitchState =
        state.copy(isSwitching = false, switchingTargetVaultId = null, lastError = errorMessage)
}

internal object VaultUnlockAutoBiometricGate {
    fun shouldAutoTriggerBiometric(
        hasBiometricSlot: Boolean,
        isUnlocking: Boolean,
        showCreateDialog: Boolean,
        hasAttemptedAutoBiometric: Boolean,
        isWindowFocused: Boolean,
        isResumed: Boolean,
    ): Boolean = hasBiometricSlot && !isUnlocking && !showCreateDialog &&
        !hasAttemptedAutoBiometric && isWindowFocused && isResumed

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
    activeVaultId: String? = null,
    recentVaults: List<RecentVaultItem> = emptyList(),
    isSwitchingVault: Boolean = false,
    onSelectRecentVault: (String) -> Unit = {},
    hardwareTier: HardwareKeystoreTier = HardwareKeystoreTier.UNAVAILABLE,
    biometricInvalidated: Boolean = false,
    keyfileNeedsReselect: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // Plain remember (never rememberSaveable) so master password is NEVER saved in Bundles.
    val passwordState = remember { TextFieldState() }
    DisposableEffect(Unit) { onDispose { passwordState.clearText() } }
    var showCreateDialog by remember { mutableStateOf(false) }
    var hasAttemptedAutoBiometric by remember(activeVaultId, activeVaultName, boundSafUriDisplay) { mutableStateOf(false) }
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
    val orderedRecent = remember(recentVaults) { RecentVaultSwitcherReducer.normalizeRecent(recentVaults) }
    val interactionBlocked = isUnlocking || isSwitchingVault
    val hardwareBadge = remember(hardwareTier) { BiometricCompositeKeyStore.hardwareProtectionBadgeLabel(hardwareTier) }
    val showBioInvalidatedHint = biometricInvalidated ||
        (errorMessage?.contains("invalidat", ignoreCase = true) == true) ||
        (errorMessage?.contains("失效", ignoreCase = true) == true)
    val showKeyfileReselectHint = keyfileNeedsReselect ||
        (errorMessage?.contains("keyx", ignoreCase = true) == true) ||
        (errorMessage?.contains("keyfile", ignoreCase = true) == true) ||
        (errorMessage?.contains("密钥文件", ignoreCase = true) == true)

    LaunchedEffect(hasBiometricSlot, interactionBlocked, showCreateDialog, hasAttemptedAutoBiometric, isWindowFocused, isResumed) {
        if (VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot, interactionBlocked, showCreateDialog, hasAttemptedAutoBiometric, isWindowFocused, isResumed,
            )
        ) {
            withFrameNanos { }
            if (!interactionBlocked && !showCreateDialog && !hasAttemptedAutoBiometric) {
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
                for (target in listOf(18f, -18f, 12f, -12f, 6f, -6f, 0f)) {
                    shakeOffset.animateTo(target, spring(dampingRatio = 0.5f, stiffness = 2400f))
                }
            }
        }
    }

    fun submitPassword() {
        if (!VaultUnlockAutoBiometricGate.canSubmitPassword(interactionBlocked)) return
        val chars = passwordState.text.toZeroizableCharArray()
        passwordState.clearText()
        onUnlockWithPassword(chars)
    }

    Box(modifier = modifier.fillMaxSize()) {
        VetraAmbientBackdrop(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding().displayCutoutPadding().navigationBarsPadding().imePadding()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                Icon(VetraIcons.Vault, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                Text("Vetra", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                if (hardwareBadge != null) {
                    VetraStatusPill(
                        text = hardwareBadge,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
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
                    modifier = Modifier.fillMaxWidth().offset { IntOffset(shakeOffset.value.roundToInt(), 0) },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.unlock_title), style = MaterialTheme.typography.titleMedium)
                        if (hasBiometricSlot) {
                            Button(enabled = !interactionBlocked, onClick = onUnlockWithBiometric, modifier = Modifier.fillMaxWidth()) {
                                Icon(VetraIcons.Key, contentDescription = null)
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(stringResource(R.string.unlock_biometric_hero))
                            }
                        }
                        if (showBioInvalidatedHint) {
                            Text(
                                text = stringResource(R.string.unlock_biometric_invalidated_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        VetraSecurePasswordField(
                            state = passwordState, label = stringResource(R.string.unlock_master_password),
                            enabled = !interactionBlocked, isScreenRecordingActive = isScreenRecordingActive,
                            revealLabel = stringResource(R.string.unlock_show), hideLabel = stringResource(R.string.unlock_hide),
                            imeAction = ImeAction.Done, onKeyboardAction = ::submitPassword,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(enabled = !interactionBlocked, onClick = onPickKeyfile, modifier = Modifier.weight(1f)) {
                                Text(
                                    selectedKeyfileName?.let { stringResource(R.string.unlock_keyfile_selected, it) }
                                        ?: stringResource(R.string.unlock_attach_keyfile),
                                )
                            }
                            if (selectedKeyfileName != null) {
                                TextButton(enabled = !interactionBlocked, onClick = onClearKeyfile) { Text(stringResource(R.string.unlock_clear)) }
                            }
                        }
                        if (showKeyfileReselectHint) {
                            OutlinedButton(enabled = !interactionBlocked, onClick = onPickKeyfile, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.unlock_keyfile_reselect_hint))
                            }
                        }
                        if (errorMessage != null) {
                            Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(enabled = !interactionBlocked, onClick = ::submitPassword, modifier = Modifier.fillMaxWidth()) {
                            if (isUnlocking) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.size(8.dp))
                            }
                            Text(stringResource(if (isUnlocking) R.string.unlock_unlocking else R.string.unlock_action))
                        }
                    }
                }

                if (orderedRecent.isNotEmpty()) {
                    RecentVaultQuickSwitcherCard(activeVaultId, orderedRecent, !interactionBlocked, onSelectRecentVault)
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !interactionBlocked, onClick = onPickVaultFile) {
                        Text(stringResource(R.string.unlock_open_external))
                    }
                    OutlinedButton(enabled = !interactionBlocked, onClick = { showCreateDialog = true }) {
                        Text(stringResource(R.string.unlock_create_new))
                    }
                }
            }
        }

        if (isSwitchingVault) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.42f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
                contentAlignment = Alignment.Center,
            ) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text(stringResource(R.string.unlock_unlocking), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateVaultDialog(
            isScreenRecordingActive = isScreenRecordingActive,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, chars, preset -> showCreateDialog = false; onCreateNewVault(name, chars, preset) },
        )
    }
}

@Composable
private fun RecentVaultQuickSwitcherCard(
    activeVaultId: String?,
    recentVaults: List<RecentVaultItem>,
    enabled: Boolean,
    onSelectRecentVault: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.padding(12.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            recentVaults.forEach { item ->
                val selected = item.vaultId == activeVaultId
                FilterChip(
                    selected = selected,
                    enabled = enabled && !selected,
                    onClick = { onSelectRecentVault(item.vaultId) },
                    label = { Text(item.displayName) },
                )
            }
        }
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
                pwState.clearText(); confirmState.clearText()
                onConfirm(vaultName.trim(), chars, selectedPreset)
            }
        }
    }

    VetraDialog(
        onDismissRequest = { pwState.clearText(); confirmState.clearText(); onDismiss() },
        title = stringResource(R.string.unlock_create_new),
        icon = VetraIcons.Vault,
        confirmButton = { Button(onClick = ::submitCreate) { Text(stringResource(R.string.group_create)) } },
        dismissButton = { TextButton(onClick = { pwState.clearText(); confirmState.clearText(); onDismiss() }) { Text(stringResource(R.string.group_cancel)) } },
    ) {
        OutlinedTextField(
            value = vaultName, onValueChange = { vaultName = it },
            label = { Text(stringResource(R.string.edit_title_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        VetraSecurePasswordField(
            state = pwState, label = stringResource(R.string.unlock_master_password),
            isScreenRecordingActive = isScreenRecordingActive, imeAction = ImeAction.Next,
            onKeyboardAction = { focusManager.moveFocus(FocusDirection.Down) },
        )
        VetraSecurePasswordField(
            state = confirmState, label = stringResource(R.string.unlock_confirm_master_password),
            isScreenRecordingActive = isScreenRecordingActive, imeAction = ImeAction.Done, onKeyboardAction = ::submitCreate,
        )
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        localError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
