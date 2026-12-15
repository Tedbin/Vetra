package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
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
    val visualPolicy = LocalVetraVisualPolicy.current
    val scheme = MaterialTheme.colorScheme
    val isLightTheme = scheme.background.luminance() >= 0.5f
    val cardBorder = visualPolicy.cardBorderStroke(scheme)
    val cardShadow = visualPolicy.cardShadowElevation(isLightTheme = isLightTheme)
    val shakeOffset = remember { Animatable(0f) }
    val orderedRecent = remember(recentVaults) { RecentVaultSwitcherReducer.normalizeRecent(recentVaults) }
    val showQuickSwitcher = shouldShowRecentVaultSwitcher(orderedRecent)
    val activeCoveredBySwitcher = showQuickSwitcher && activeVaultId != null && orderedRecent.any { it.vaultId == activeVaultId }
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
        haptics.confirm()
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
                VetraScreenRecordingBanner(
                    visible = isScreenRecordingActive,
                    message = stringResource(R.string.detail_screen_recording_warning),
                )

                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight)
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VaultUnlockAmbientEmblem()
                            Text(
                                text = "Vetra",
                                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                color = scheme.primary,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                text = stringResource(R.string.unlock_title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                            if (!activeCoveredBySwitcher || hardwareBadge != null) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (!activeCoveredBySwitcher) {
                                        Text(
                                            text = activeVaultName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 220.dp),
                                        )
                                        VetraStatusPill(
                                            text = if (boundSafUriDisplay != null) "SAF" else "LOCAL",
                                            containerColor = scheme.secondaryContainer,
                                            contentColor = scheme.onSecondaryContainer,
                                        )
                                    }
                                    if (hardwareBadge != null) {
                                        VetraStatusPill(
                                            text = hardwareBadge,
                                            containerColor = extendedColors.hardwareBadgeContainer,
                                            contentColor = extendedColors.hardwareBadgeContent,
                                        )
                                    }
                                }
                            }
                        }

                        if (showQuickSwitcher) {
                            RecentVaultQuickSwitcherCard(
                                activeVaultId = activeVaultId,
                                recentVaults = orderedRecent,
                                enabled = !interactionBlocked,
                                onSelectRecentVault = onSelectRecentVault,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        // Monica-aligned canvas-direct unlock form (no heavy elevated outer card)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) },
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (showBioInvalidatedHint) {
                                Text(
                                    text = stringResource(R.string.unlock_biometric_invalidated_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.tertiary,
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
                                    onClick = { haptics.segmentTick(); onPickKeyfile() },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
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
                                    TextButton(
                                        enabled = !interactionBlocked,
                                        onClick = { haptics.segmentTick(); onClearKeyfile() },
                                    ) {
                                        Text(stringResource(R.string.unlock_clear))
                                    }
                                }
                            }

                            if (showKeyfileReselectHint) {
                                OutlinedButton(
                                    enabled = !interactionBlocked,
                                    onClick = { haptics.segmentTick(); onPickKeyfile() },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.unlock_keyfile_reselect_hint))
                                }
                            }

                            if (errorMessage != null) {
                                Text(text = errorMessage, color = scheme.error, style = MaterialTheme.typography.bodySmall)
                            }

                            Button(
                                enabled = !interactionBlocked,
                                onClick = ::submitPassword,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            ) {
                                if (isUnlocking) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = scheme.onPrimary)
                                    Spacer(modifier = Modifier.size(8.dp))
                                }
                                Text(stringResource(if (isUnlocking) R.string.unlock_unlocking else R.string.unlock_action))
                            }

                            if (hasBiometricSlot) {
                                OutlinedButton(
                                    enabled = !interactionBlocked,
                                    onClick = {
                                        haptics.confirm()
                                        onUnlockWithBiometric()
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Fingerprint,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(stringResource(R.string.unlock_biometric_hero))
                                }
                            }
                        }

                        VaultUnlockSecondaryActionsCard(
                            enabled = !interactionBlocked,
                            onPickVaultFile = onPickVaultFile,
                            onCreateNewVaultClick = { showCreateDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        if (isSwitchingVault) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scheme.scrim.copy(alpha = 0.42f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = VetraM3eTokens.modalSurfaceContainerColor(),
                    border = cardBorder,
                    shadowElevation = cardShadow,
                    tonalElevation = 0.dp,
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
