package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.EntryDetail

/**
 * Lightweight compact Hero card for EntryDetailScreen: `48dp` avatar + title + group pill +
 * inline tags/status badges so primary credentials and bound TOTP stay above the fold.
 * Move-group action is consolidated into the top app bar overflow (`⋮`) menu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryDetailLightweightHeroCard(
    detail: EntryDetail,
    groupName: String,
    isBusy: Boolean,
    isReadOnly: Boolean,
    isInRecycleBin: Boolean,
    onRestoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayTitle = resolveEntryDisplayTitle(detail.summary, stringResource(R.string.vault_entry_untitled))
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VetraEntryAvatar(
                    title = displayTitle,
                    urls = detail.summary.urls,
                    iconKey = detail.summary.iconKey,
                    fallbackIcon = entryKindFallbackIcon(detail.summary.kind),
                    size = 48.dp,
                    cornerRadius = 14.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VetraStatusPill(text = groupName)
                        VetraStatusPill(
                            text = stringResource(entryKindLabelRes(detail.summary.kind)),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        if (detail.summary.hasPasskey) {
                            VetraStatusPill(
                                text = stringResource(R.string.vault_kind_passkey),
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        if (detail.summary.expires && detail.summary.expiryTimeEpochSec != null) {
                            VetraStatusPill(
                                text = stringResource(
                                    R.string.detail_expires_on,
                                    formatEpochTimestamp(detail.summary.expiryTimeEpochSec!!),
                                ),
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        detail.summary.tags.forEach { tag ->
                            VetraStatusPill(
                                text = "#$tag",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (!isReadOnly && isInRecycleBin) {
                Button(
                    enabled = !isBusy,
                    onClick = onRestoreClick,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.vault_restore))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryDetailPasskeyInfoCard(
    entryUuid: String,
    info: PasskeyDetailInfo,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    onToggleRevealProtectedField: (String) -> Unit,
    onQuickCopyProtectedField: (String) -> Unit,
    onCopyWithFeedback: (label: String, secret: String) -> Unit,
) {
    var showAdvanced by remember(entryUuid) { mutableStateOf(false) }
    val cardCount = if (info.advancedFields.isNotEmpty()) 2 else 1

    VetraConnectedCardGroup(title = stringResource(R.string.detail_section_passkey)) {
        VetraConnectedCard(index = 0, count = cardCount) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(VetraIcons.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(text = stringResource(R.string.detail_passkey_rp_id), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        VetraForceLtr { SelectionContainer { Text(text = info.rpId, style = MaterialTheme.typography.bodyLarge) } }
                    }
                    if (info.rpId.isNotBlank()) {
                        IconButton(
                            onClick = { onCopyWithFeedback("RP ID", info.rpId) },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                VetraIcons.Copy,
                                contentDescription = stringResource(R.string.detail_copy),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                if (info.username.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(text = stringResource(R.string.detail_passkey_username), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SelectionContainer { Text(text = info.username, style = MaterialTheme.typography.bodyMedium) }
                        }
                        IconButton(
                            onClick = { onCopyWithFeedback("Username", info.username) },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                VetraIcons.Copy,
                                contentDescription = stringResource(R.string.detail_copy),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                if (info.createdAtEpochSec > 0L) {
                    Text(
                        text = "${stringResource(R.string.detail_passkey_created_at)}: ${formatEpochTimestamp(info.createdAtEpochSec)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VetraStatusPill(text = stringResource(R.string.detail_passkey_storage_vault))
                    VetraStatusPill(text = stringResource(if (info.backupEligible) R.string.detail_passkey_be_syncable else R.string.detail_passkey_be_device_bound))
                    VetraStatusPill(text = stringResource(if (info.backupState) R.string.detail_passkey_bs_synced else R.string.detail_passkey_bs_not_synced))
                    if (info.supportsPrf) VetraStatusPill(text = stringResource(R.string.detail_passkey_prf_supported))
                }
            }
        }
        if (info.advancedFields.isNotEmpty()) {
            VetraConnectedCard(index = 1, count = cardCount) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.detail_passkey_advanced_properties, info.advancedFields.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { showAdvanced = !showAdvanced }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(if (showAdvanced) R.string.detail_collapse else R.string.detail_expand))
                        }
                    }
                    if (showAdvanced) {
                        info.advancedFields.forEach { field ->
                            val revealed = if (isScreenRecordingActive) null else revealedProtectedFields[field.key]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(text = field.key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    when {
                                        field.isProtected && isScreenRecordingActive -> VetraMaskedSecretBox(maskText = "••••••••••••")
                                        field.isProtected -> VetraForceLtr {
                                            Text(
                                                text = revealed ?: "••••••••••••",
                                                style = VetraSecretTypography.passwordMono,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        else -> VetraForceLtr {
                                            SelectionContainer { Text(text = field.plainValue.orEmpty(), style = MaterialTheme.typography.bodySmall) }
                                        }
                                    }
                                }
                                if (field.isProtected) {
                                    IconButton(
                                        enabled = !isScreenRecordingActive,
                                        onClick = { onToggleRevealProtectedField(field.key) },
                                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (revealed != null) VetraActionIcons.VisibilityOff else VetraActionIcons.Visibility,
                                            contentDescription = stringResource(if (revealed == null) R.string.detail_reveal else R.string.detail_hide),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (field.isProtected) {
                                            if (revealed != null) onCopyWithFeedback(field.key, revealed) else onQuickCopyProtectedField(field.key)
                                        } else onCopyWithFeedback(field.key, field.plainValue.orEmpty())
                                    },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(
                                        VetraIcons.Copy,
                                        contentDescription = stringResource(R.string.detail_copy_field, field.key),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
