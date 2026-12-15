package dev.tedbin.vetra.feature.dedup

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraStatusPill

/**
 * Monica Pass `CompactSetupPanel`-style connected `24.dp/4.dp` summary header with `40.dp`
 * `secondaryContainer` `14.dp`-rounded icon badges.
 */
@Composable
internal fun DedupCompactSetupHeader(
    duplicateClusterCount: Int,
    reusedClusterCount: Int,
    isReadOnly: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing),
    ) {
        DedupSetupRow(
            index = 0,
            count = 3,
            icon = VetraActionIcons.Sync,
            title = stringResource(R.string.dedup_setup_duplicates_title),
            value = stringResource(R.string.dedup_setup_duplicates_value, duplicateClusterCount),
        )
        DedupSetupRow(
            index = 1,
            count = 3,
            icon = VetraActionIcons.Warning,
            title = stringResource(R.string.dedup_setup_reused_title),
            value = stringResource(R.string.dedup_setup_reused_value, reusedClusterCount),
        )
        DedupSetupRow(
            index = 2,
            count = 3,
            icon = VetraIcons.Security,
            title = stringResource(R.string.dedup_setup_mode_title),
            value = stringResource(if (isReadOnly) R.string.dedup_setup_mode_readonly else R.string.dedup_setup_mode_writable),
        )
    }
}

@Composable
private fun DedupSetupRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    value: String,
) {
    val scheme = MaterialTheme.colorScheme
    VetraConnectedCard(index = index, count = count) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.onSecondaryContainer,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Monica Pass `MergeSummaryPanel`-style `primaryContainer` `28.dp` summary banner with hero count
 * and 3 compact metric pill columns.
 */
@Composable
internal fun DedupSummaryBanner(
    totalClusters: Int,
    mergeableCount: Int,
    reusedCount: Int,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = if (totalClusters > 0) {
                    stringResource(R.string.dedup_summary_hero_title, totalClusters)
                } else {
                    stringResource(R.string.dedup_summary_hero_clean)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = scheme.onPrimaryContainer,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DedupSummaryPill(
                    label = stringResource(R.string.dedup_summary_clusters),
                    value = totalClusters.toString(),
                    modifier = Modifier.weight(1f),
                )
                DedupSummaryPill(
                    label = stringResource(R.string.dedup_summary_mergeable),
                    value = mergeableCount.toString(),
                    modifier = Modifier.weight(1f),
                )
                DedupSummaryPill(
                    label = stringResource(R.string.dedup_summary_reused),
                    value = reusedCount.toString(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DedupSummaryPill(label: String, value: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.surface.copy(alpha = 0.65f),
        contentColor = scheme.onSurface,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun DedupBannerCard(text: String, containerColor: Color, contentColor: Color) {
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        containerColor = containerColor,
        contentColor = contentColor,
        modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
    ) { Text(text = text, style = MaterialTheme.typography.bodySmall) }
}

@Composable
internal fun DedupClusterSection(
    clusters: List<DuplicateCluster>,
    isBusy: Boolean,
    isReadOnly: Boolean,
    onOpenEntry: (String) -> Unit,
    onPreviewMerge: (clusterId: String, primaryUuid: String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
    ) {
        clusters.forEach { cluster ->
            val isReused = cluster.reason == DuplicateReason.REUSED_PASSWORD
            VetraConnectedCard(position = ConnectedCardPosition.Single) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            VetraForceLtr {
                                Text(
                                    text = cluster.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = stringResource(
                                    if (isReused) R.string.dedup_reused_desc else R.string.dedup_duplicate_desc,
                                    cluster.entries.size,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        VetraStatusPill(
                            text = "${cluster.entries.size}",
                            containerColor = if (isReused) scheme.errorContainer else scheme.secondaryContainer,
                            contentColor = if (isReused) scheme.onErrorContainer else scheme.onSecondaryContainer,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            cluster.entries.forEachIndexed { idx, entry ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        thickness = 0.5.dp,
                                        color = scheme.outlineVariant.copy(alpha = 0.5f),
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenEntry(entry.uuid) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        VetraForceLtr {
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = scheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (entry.subtitle.isNotBlank()) {
                                            VetraForceLtr {
                                                Text(
                                                    text = entry.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = scheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    Icon(
                                        imageVector = VetraIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(VetraIconSize.Action),
                                    )
                                }
                            }
                        }
                    }
                    if (!isReused && cluster.entries.size > 1) {
                        Button(
                            enabled = !isBusy && !isReadOnly,
                            onClick = { onPreviewMerge(cluster.id, cluster.entries.first().uuid) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.dedup_merge_action)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DedupMergeWizardDialog(
    plan: DedupMergePlan,
    isBusy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = stringResource(R.string.dedup_wizard_title),
        icon = VetraIcons.Vault,
        confirmButton = {
            Button(enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp), onClick = onConfirm) {
                Text(stringResource(R.string.dedup_wizard_confirm))
            }
        },
        dismissButton = {
            TextButton(enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp), onClick = onDismiss) {
                Text(stringResource(R.string.dedup_wizard_cancel))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VetraForceLtr {
                Text(stringResource(R.string.dedup_wizard_primary, plan.primaryEntryTitle), style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = stringResource(R.string.dedup_wizard_history_archive, plan.secondaryUuidsWithDistinctPasswords.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    R.string.dedup_wizard_fields_summary,
                    plan.mergedCustomFieldKeys.size,
                    plan.mergedAttachmentNames.size,
                    plan.mergedUrls.size,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
