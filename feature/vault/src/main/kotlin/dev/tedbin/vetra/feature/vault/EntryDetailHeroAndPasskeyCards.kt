package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraConnectedGroupHeader
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraGroupedSection
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.EntryDetail

/**
 * Left-aligned frameless 1Password 8 Entry Detail Hero: renders directly on canvas with
 * a `54.dp` `10.dp`-rounded [VetraEntryAvatar], bold display title, concise subtitle/category,
 * and at most one salient status badge. Secondary metadata is sunk into [EntryDetailMetadataFooter].
 */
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
    val kindLabel = stringResource(entryKindLabelRes(detail.summary.kind))
    val subtitle = remember(detail.summary.subtitle, groupName, kindLabel) {
        detail.summary.subtitle.trim().ifBlank { "$groupName · $kindLabel" }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VetraEntryAvatar(
                title = displayTitle,
                urls = detail.summary.urls,
                iconKey = detail.summary.iconKey,
                fallbackIcon = entryKindFallbackIcon(detail.summary.kind),
                size = 54.dp,
                cornerRadius = 10.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when {
                    detail.summary.expires && detail.summary.expiryTimeEpochSec != null -> {
                        VetraStatusPill(
                            text = stringResource(
                                R.string.detail_expires_on,
                                formatEpochTimestamp(detail.summary.expiryTimeEpochSec!!),
                            ),
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    detail.summary.hasPasskey -> {
                        VetraStatusPill(
                            text = stringResource(R.string.vault_kind_passkey),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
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

/**
 * Muted sunk metadata footer at the bottom of the Entry Detail scroll view:
 * keeps group path, category, tags, timestamps, and entry UUID cleanly accessible
 * without adding visual weight to the primary credentials flow.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryDetailMetadataFooter(
    detail: EntryDetail,
    groupName: String,
    onCopyUuid: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val kindLabel = stringResource(entryKindLabelRes(detail.summary.kind))
    val updatedText = remember(detail.summary.updatedAtEpochSec) {
        detail.summary.updatedAtEpochSec.takeIf { it > 0L }?.let(::formatEpochTimestamp)
    }
    val createdText = remember(detail.createdAtEpochSec) {
        detail.createdAtEpochSec.takeIf { it > 0L }?.let(::formatEpochTimestamp)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.edit_section_organization),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .semantics { heading() },
        )
        VetraGroupedSection {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = VetraIcons.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "$groupName · $kindLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (detail.summary.tags.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = VetraExtraIcons.Tag,
                            contentDescription = stringResource(R.string.detail_tags),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp).size(16.dp),
                        )
                        FlowRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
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

                if (updatedText != null || createdText != null) {
                    val timestampSummary = listOfNotNull(updatedText, createdText)
                        .distinct()
                        .joinToString("  ·  ")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = VetraExtraIcons.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = timestampSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            VetraHairlineDivider(startIndent = 16.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCopyUuid(detail.summary.uuid) }
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = VetraIcons.Key,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                VetraForceLtr {
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(
                            text = detail.summary.uuid,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = { onCopyUuid(detail.summary.uuid) },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = VetraIcons.Copy,
                        contentDescription = stringResource(R.string.detail_copy),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        VetraConnectedGroupHeader(title = stringResource(R.string.detail_section_passkey))
        VetraGroupedSection {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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

            if (info.advancedFields.isNotEmpty()) {
                VetraHairlineDivider(startIndent = 16.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
                                            imageVector = if (revealed != null) VetraIcons.VisibilityOff else VetraIcons.VisibilityOn,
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
