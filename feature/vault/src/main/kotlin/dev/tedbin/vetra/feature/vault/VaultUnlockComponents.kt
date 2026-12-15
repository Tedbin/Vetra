package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraOledPureBlack
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraCrystalShieldEmblem
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.contentEqualsConstantTime
import dev.tedbin.vetra.core.session.toZeroizableCharArray

internal fun shouldShowRecentVaultSwitcher(orderedRecent: List<RecentVaultItem>): Boolean =
    orderedRecent.size > 1

@Composable
internal fun VaultUnlockAmbientEmblem(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    val isDark = scheme.background.luminance() < 0.5f
    val isOled = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val primaryGlow = scheme.primary.copy(
        alpha = when {
            policy.isSolidSurfaceForced -> 0f
            isOled -> 0.16f
            isDark -> 0.22f
            else -> 0.16f
        },
    )
    val tertiaryGlow = scheme.tertiary.copy(
        alpha = when {
            policy.isSolidSurfaceForced -> 0f
            isOled -> 0.10f
            isDark -> 0.14f
            else -> 0.11f
        },
    )

    Box(
        modifier = modifier
            .size(104.dp)
            .drawBehind {
                if (primaryGlow.alpha > 0f) {
                    val r = size.minDimension * 0.52f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(primaryGlow, Color.Transparent),
                            center = Offset(size.width * 0.44f, size.height * 0.48f),
                            radius = r,
                        ),
                        radius = r,
                        center = Offset(size.width * 0.44f, size.height * 0.48f),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(tertiaryGlow, Color.Transparent),
                            center = Offset(size.width * 0.60f, size.height * 0.54f),
                            radius = r * 0.85f,
                        ),
                        radius = r * 0.85f,
                        center = Offset(size.width * 0.60f, size.height * 0.54f),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        VetraCrystalShieldEmblem(size = 62.dp)
    }
}

@Composable
internal fun VaultUnlockBiometricHero(
    enabled: Boolean,
    onUnlockWithBiometric: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    val haptics = rememberVetraHaptics()
    val isLightTheme = scheme.background.luminance() >= 0.5f

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(scheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                border = policy.cardBorderStroke(scheme),
                shadowElevation = policy.cardShadowElevation(isLightTheme = isLightTheme),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, role = Role.Button) {
                        haptics.confirm()
                        onUnlockWithBiometric()
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = VetraActionIcons.Fingerprint,
                        contentDescription = stringResource(R.string.unlock_biometric_hero),
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.unlock_biometric_hero),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = scheme.primary,
        )
    }
}

@Composable
internal fun RecentVaultQuickSwitcherCard(
    activeVaultId: String?,
    recentVaults: List<RecentVaultItem>,
    enabled: Boolean,
    onSelectRecentVault: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    val haptics = rememberVetraHaptics()
    val isLightTheme = scheme.background.luminance() >= 0.5f
    val border = policy.cardBorderStroke(scheme)
    val shadowElevation = policy.cardShadowElevation(isLightTheme = isLightTheme)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        recentVaults.forEach { item ->
            val selected = item.vaultId == activeVaultId
            val containerColor = if (selected) scheme.primaryContainer else policy.cardContainerColor(scheme)
            val contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(enabled = enabled && !selected, role = Role.Button) {
                        haptics.segmentTick()
                        onSelectRecentVault(item.vaultId)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = containerColor,
                    contentColor = contentColor,
                    border = border,
                    shadowElevation = if (selected) 0.dp else shadowElevation,
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = VetraIcons.Vault,
                            contentDescription = null,
                            tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                            modifier = Modifier.size(VetraIconSize.InlineStatus),
                        )
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (item.isSafBacked) "SAF" else "LOCAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun VaultUnlockSecondaryActionsCard(
    enabled: Boolean,
    onPickVaultFile: () -> Unit,
    onCreateNewVaultClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UnlockSecondaryActionPill(
            icon = VetraIcons.Folder,
            label = stringResource(R.string.unlock_open_external),
            enabled = enabled,
            onClick = onPickVaultFile,
            modifier = Modifier.weight(1f),
        )
        UnlockSecondaryActionPill(
            icon = VetraIcons.Add,
            label = stringResource(R.string.unlock_create_new),
            enabled = enabled,
            onClick = onCreateNewVaultClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun UnlockSecondaryActionPill(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    val haptics = rememberVetraHaptics()
    val isLightTheme = scheme.background.luminance() >= 0.5f
    val pillRadius = VetraM3eTokens.ConnectedCardOuterRadius - 6.dp

    Surface(
        shape = RoundedCornerShape(pillRadius),
        color = policy.cardContainerColor(scheme),
        contentColor = scheme.onSurfaceVariant,
        border = policy.cardBorderStroke(scheme),
        shadowElevation = policy.cardShadowElevation(isLightTheme = isLightTheme),
        tonalElevation = 0.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(pillRadius))
            .clickable(enabled = enabled, role = Role.Button) {
                haptics.segmentTick()
                onClick()
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CreateVaultDialog(
    isScreenRecordingActive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (vaultName: String, passwordChars: CharArray, kdfPreset: KdfPreset) -> Unit,
) {
    val defaultVaultName = stringResource(R.string.unlock_default_vault_name)
    val errNameRequired = stringResource(R.string.unlock_err_name_required)
    val errPwRequired = stringResource(R.string.unlock_err_password_required)
    val errPwMismatch = stringResource(R.string.unlock_err_password_mismatch)
    val focusManager = LocalFocusManager.current
    val haptics = rememberVetraHaptics()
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
            vaultName.isBlank() -> {
                haptics.reject()
                localError = errNameRequired
            }
            pwSeq.isEmpty() -> {
                haptics.reject()
                localError = errPwRequired
            }
            !pwSeq.contentEqualsConstantTime(confirmSeq) -> {
                haptics.reject()
                localError = errPwMismatch
            }
            else -> {
                haptics.confirm()
                val chars = pwSeq.toZeroizableCharArray()
                pwState.clearText()
                confirmState.clearText()
                onConfirm(vaultName.trim(), chars, selectedPreset)
            }
        }
    }

    VetraDialog(
        onDismissRequest = { pwState.clearText(); confirmState.clearText(); onDismiss() },
        title = stringResource(R.string.unlock_create_new),
        icon = VetraIcons.Vault,
        confirmButton = { Button(onClick = ::submitCreate) { Text(stringResource(R.string.group_create)) } },
        dismissButton = {
            TextButton(onClick = { pwState.clearText(); confirmState.clearText(); onDismiss() }) {
                Text(stringResource(R.string.group_cancel))
            }
        },
    ) {
        OutlinedTextField(
            value = vaultName,
            onValueChange = { vaultName = it },
            label = { Text(stringResource(R.string.edit_title_label)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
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
                    onClick = {
                        haptics.segmentTick()
                        selectedPreset = preset
                    },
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
