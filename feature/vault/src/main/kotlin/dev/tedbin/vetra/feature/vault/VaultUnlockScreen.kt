package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.tedbin.vetra.core.designsystem.*
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.BiometricCompositeKeyStore
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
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

@Composable
fun VaultUnlockScreen(
    @Suppress("UNUSED_PARAMETER") glassState: VetraGlassState,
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
    val extendedColors = LocalVetraExtendedColors.current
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
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                VetraScreenRecordingBanner(visible = isScreenRecordingActive, message = stringResource(R.string.detail_screen_recording_warning))

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(modifier = Modifier.height(10.dp))
                    VetraCrystalShieldEmblem(size = 64.dp)
                    Text(
                        text = "Vetra",
                        style = MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = activeVaultName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                        VetraStatusPill(
                            text = if (boundSafUriDisplay != null) "SAF" else "LOCAL",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        if (hardwareBadge != null) {
                            VetraStatusPill(
                                text = hardwareBadge,
                                containerColor = extendedColors.hardwareBadgeContainer,
                                contentColor = extendedColors.hardwareBadgeContent,
                            )
                        }
                    }

                    if (orderedRecent.isNotEmpty()) {
                        RecentVaultQuickSwitcherCard(
                            activeVaultId = activeVaultId,
                            recentVaults = orderedRecent,
                            enabled = !interactionBlocked,
                            onSelectRecentVault = onSelectRecentVault,
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(VetraM3eTokens.ConnectedCardOuterRadius),
                        color = VetraM3eTokens.listCardContainerColor(),
                        border = VetraM3eTokens.cardBorderStroke(),
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) },
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (hasBiometricSlot) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .clickable(enabled = !interactionBlocked, role = Role.Button, onClick = onUnlockWithBiometric),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = VetraActionIcons.Fingerprint,
                                                contentDescription = stringResource(R.string.unlock_biometric_hero),
                                                modifier = Modifier.size(32.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(R.string.unlock_biometric_hero),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.unlock_title),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }

                            if (showBioInvalidatedHint) {
                                Text(
                                    text = stringResource(R.string.unlock_biometric_invalidated_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }

                            VetraSecurePasswordField(
                                state = passwordState,
                                label = stringResource(R.string.unlock_master_password),
                                enabled = !interactionBlocked,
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
                                    enabled = !interactionBlocked,
                                    onClick = onPickKeyfile,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(VetraIcons.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = selectedKeyfileName?.let { stringResource(R.string.unlock_keyfile_selected, it) }
                                            ?: stringResource(R.string.unlock_attach_keyfile),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (selectedKeyfileName != null) {
                                    TextButton(enabled = !interactionBlocked, onClick = onClearKeyfile) {
                                        Text(stringResource(R.string.unlock_clear))
                                    }
                                }
                            }

                            if (showKeyfileReselectHint) {
                                OutlinedButton(
                                    enabled = !interactionBlocked,
                                    onClick = onPickKeyfile,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.unlock_keyfile_reselect_hint))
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
                                enabled = !interactionBlocked,
                                onClick = ::submitPassword,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                if (isUnlocking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                }
                                Text(stringResource(if (isUnlocking) R.string.unlock_unlocking else R.string.unlock_action))
                            }
                        }
                    }

                    VaultUnlockSecondaryActionsCard(
                        enabled = !interactionBlocked,
                        onPickVaultFile = onPickVaultFile,
                        onCreateNewVaultClick = { showCreateDialog = true },
                    )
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
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = VetraM3eTokens.modalSurfaceContainerColor(),
                    border = VetraM3eTokens.cardBorderStroke(),
                ) {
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
            onConfirm = { name, chars, preset ->
                showCreateDialog = false
                onCreateNewVault(name, chars, preset)
            },
        )
    }
}
