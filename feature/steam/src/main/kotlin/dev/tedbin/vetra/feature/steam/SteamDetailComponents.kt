package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.model.SteamGuardMetadata

/**
 * Monica Pass `SteamDetailTopBar`: floating `28.dp` frosted glass header card displaying the
 * selected account name, back button, and overflow actions (session tokens, export `.maFile`,
 * align time, refresh confirmations).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SteamDetailTopBar(
    title: String,
    isBusy: Boolean,
    onBack: () -> Unit,
    onOpenSessionTokens: () -> Unit,
    onExportMaFile: () -> Unit,
    onAlignTime: () -> Unit,
    onRefreshConfirmations: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
            shape = RoundedCornerShape(28.dp),
            color = monicaFrostedCardColors(),
            border = monicaFrostedCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = VetraIcons.Back,
                            contentDescription = stringResource(R.string.steam_back_to_accounts),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.MoreVert,
                                contentDescription = stringResource(R.string.steam_more_actions),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(VetraIconSize.Action),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.steam_tokens), maxLines = 1) },
                                leadingIcon = { Icon(VetraIcons.Key, contentDescription = null) },
                                enabled = !isBusy,
                                onClick = { menuExpanded = false; onOpenSessionTokens() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.steam_export_mafile), maxLines = 1) },
                                leadingIcon = { Icon(VetraActionIcons.Upload, contentDescription = null) },
                                enabled = !isBusy,
                                onClick = { menuExpanded = false; onExportMaFile() },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.steam_align_time), maxLines = 1) },
                                leadingIcon = { Icon(VetraActionIcons.Sync, contentDescription = null) },
                                enabled = !isBusy,
                                onClick = { menuExpanded = false; onAlignTime() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.steam_menu_refresh_confirmations), maxLines = 1) },
                                leadingIcon = { Icon(VetraIcons.Security, contentDescription = null) },
                                enabled = !isBusy,
                                onClick = { menuExpanded = false; onRefreshConfirmations() },
                            )
                        }
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }
    }
}

/**
 * Monica Pass `SteamAccountCredentialCard`: `16.dp` frosted card bundling Steam account name,
 * Device ID, and Revocation Code (with reveal confirmation + copy icon buttons).
 */
@Composable
internal fun SteamAccountCredentialCard(
    account: SteamGuardMetadata,
    revealedRecoveryCode: String?,
    isScreenRecordingActive: Boolean,
    onCopyValue: (String) -> Unit,
    onRequestRevealRecoveryCode: () -> Unit,
    onHideRecoveryCode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MonicaItemCard(
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.steam_credentials_section),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            SteamDetailInfoRow(
                label = stringResource(R.string.steam_account_label),
                value = account.accountName.ifBlank { account.steamId },
                onCopy = onCopyValue,
            )
            SteamDetailInfoRow(
                label = stringResource(R.string.steam_device_label),
                value = account.deviceId,
                onCopy = onCopyValue,
            )
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    maskText = "R•••••",
                    label = stringResource(R.string.steam_recovery_code_label),
                    accessibilityDescription = stringResource(R.string.steam_masked_recovery_desc),
                )
            } else {
                SteamSensitiveInfoRow(
                    label = stringResource(R.string.steam_recovery_code_label),
                    revealedValue = revealedRecoveryCode,
                    onToggleVisibility = {
                        if (!revealedRecoveryCode.isNullOrBlank()) {
                            onHideRecoveryCode()
                        } else {
                            onRequestRevealRecoveryCode()
                        }
                    },
                    onCopy = { code -> onCopyValue(code) },
                )
            }
        }
    }
}

@Composable
private fun SteamDetailInfoRow(
    label: String,
    value: String,
    onCopy: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VetraForceLtr {
                Text(
                    text = value.ifBlank { stringResource(R.string.steam_empty_field) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value.isNotBlank()) {
            IconButton(
                onClick = { onCopy(value) },
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = VetraIcons.Copy,
                    contentDescription = stringResource(R.string.steam_copy_value),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
        }
    }
}

@Composable
private fun SteamSensitiveInfoRow(
    label: String,
    revealedValue: String?,
    onToggleVisibility: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val visibleCode = revealedValue?.takeIf { it.isNotBlank() }
    val isVisible = visibleCode != null
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VetraForceLtr {
                Text(
                    text = visibleCode ?: stringResource(R.string.steam_recovery_masked),
                    style = VetraSecretTypography.passwordMono,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(
            onClick = onToggleVisibility,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(
                imageVector = if (isVisible) VetraActionIcons.VisibilityOff else VetraActionIcons.Visibility,
                contentDescription = stringResource(
                    if (isVisible) R.string.steam_recovery_hide else R.string.steam_recovery_reveal,
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(VetraIconSize.Action),
            )
        }
        if (visibleCode != null) {
            IconButton(
                onClick = { onCopy(visibleCode) },
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = VetraIcons.Copy,
                    contentDescription = stringResource(R.string.steam_copy_value),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
        }
    }
}
