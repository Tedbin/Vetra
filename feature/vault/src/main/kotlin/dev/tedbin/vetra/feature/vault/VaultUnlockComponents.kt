package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraSettingsActionRow
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.session.contentEqualsConstantTime
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun RecentVaultQuickSwitcherCard(
    activeVaultId: String?,
    recentVaults: List<RecentVaultItem>,
    enabled: Boolean,
    onSelectRecentVault: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        recentVaults.forEach { item ->
            val selected = item.vaultId == activeVaultId
            val scheme = MaterialTheme.colorScheme
            val containerColor = if (selected) scheme.primaryContainer else VetraM3eTokens.listCardContainerColor()
            val contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface
            val border = if (selected) {
                BorderStroke(1.dp, scheme.primary.copy(alpha = 0.55f))
            } else {
                VetraM3eTokens.cardBorderStroke() ?: BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.6f))
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(enabled = enabled && !selected, role = Role.Button) {
                        onSelectRecentVault(item.vaultId)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = containerColor,
                    contentColor = contentColor,
                    border = border,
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
                        modifier = Modifier.size(14.dp),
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
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing),
    ) {
        VetraConnectedCard(
            position = ConnectedCardPosition.First,
            enabled = enabled,
            onClick = onPickVaultFile,
        ) {
            VetraSettingsActionRow(
                icon = VetraIcons.Folder,
                title = stringResource(R.string.unlock_open_external),
            )
        }
        VetraConnectedCard(
            position = ConnectedCardPosition.Last,
            enabled = enabled,
            onClick = onCreateNewVaultClick,
        ) {
            VetraSettingsActionRow(
                icon = VetraIcons.Add,
                title = stringResource(R.string.unlock_create_new),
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
