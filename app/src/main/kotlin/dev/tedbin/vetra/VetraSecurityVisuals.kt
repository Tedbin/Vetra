package dev.tedbin.vetra

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntrySummary

internal const val AUDIT_IGNORE_HTTP_FIELD_KEY = "VETRA_AUDIT_IGNORE_HTTP"

internal fun canIgnoreHttpAuditEntry(isHttpMetric: Boolean, isReadOnlyLegacyKdbx3: Boolean): Boolean =
    isHttpMetric && !isReadOnlyLegacyKdbx3

internal fun filterActiveHttpUuids(
    reportedHttpUuids: List<String>,
    ignoredHttpUuids: Set<String>,
): List<String> = reportedHttpUuids.filterNot { it in ignoredHttpUuids }

internal fun buildIgnoreHttpEntryDraft(detail: EntryDetail): EntryDraft {
    val plainFields = LinkedHashMap<String, String>()
    detail.customFields
        .filter { !it.isProtected }
        .forEach { field -> plainFields[field.key] = field.plainValue.orEmpty() }
    plainFields[AUDIT_IGNORE_HTTP_FIELD_KEY] = "1"
    return EntryDraft(
        groupUuid = detail.summary.groupUuid,
        kind = detail.summary.kind,
        title = detail.summary.title,
        username = detail.username,
        passwordUtf8 = null,
        totpUriUtf8 = null,
        urls = detail.summary.urls,
        tags = detail.summary.tags,
        notes = detail.notes,
        isFavorite = detail.summary.isFavorite,
        iconKey = detail.summary.iconKey,
        plainCustomFields = plainFields,
        preserveUnlistedProtectedFields = true,
        expires = detail.summary.expires,
        expiryTimeEpochSec = detail.summary.expiryTimeEpochSec,
    )
}

@Composable
internal fun SecurityStatTile(
    label: String,
    count: Int,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeColor = if (count > 0) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = count > 0, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = activeColor,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PasswordDistributionCard(
    healthyCount: Int,
    oldCount: Int,
    reusedCount: Int,
    weakCount: Int,
) {
    val extended = LocalVetraExtendedColors.current
    val total = (healthyCount + oldCount + reusedCount + weakCount).coerceAtLeast(1)
    val segments = listOf(
        Triple(stringResource(R.string.security_dist_strong), healthyCount, extended.strengthStrong),
        Triple(stringResource(R.string.security_dist_old), oldCount, MaterialTheme.colorScheme.tertiary),
        Triple(stringResource(R.string.security_dist_reused), reusedCount, extended.strengthFair),
        Triple(stringResource(R.string.security_dist_weak), weakCount, extended.strengthWeak),
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.security_distribution_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                segments.forEach { (_, count, color) ->
                    if (count > 0) {
                        Box(
                            modifier = Modifier
                                .weight(count.toFloat() / total.toFloat())
                                .fillMaxHeight()
                                .background(color),
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                segments.forEach { (label, count, color) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(color, CircleShape),
                        )
                        Text(
                            text = "$label $count",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SecurityMetricRowCard(
    index: Int,
    totalCount: Int,
    label: String,
    uuids: List<String>,
    entryMap: Map<String, EntrySummary>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenEntry: (String) -> Unit,
    onIgnoreEntry: ((String) -> Unit)? = null,
) {
    val hasIssues = uuids.isNotEmpty()
    val ignoreActionLabel = stringResource(R.string.security_audit_ignore_http_action)
    VetraSegmentedCard(
        index = index,
        count = totalCount,
        onClick = if (hasIssues) onToggleExpand else null,
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VetraIconBadge(
                icon = if (hasIssues) VetraActionIcons.Warning else VetraActionIcons.Check,
                size = 36.dp,
                iconSize = 18.dp,
                containerColor = if (hasIssues) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                },
                contentColor = if (hasIssues) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VetraStatusPill(
                    text = uuids.size.toString(),
                    containerColor = if (hasIssues) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = if (hasIssues) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                )
                if (hasIssues) {
                    Icon(
                        imageVector = if (isExpanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        if (isExpanded && hasIssues) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                uuids.take(20).forEach { uuid ->
                    val summary = entryMap[uuid]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenEntry(uuid) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = summary?.let {
                                if (it.subtitle.isNotBlank()) "${it.title} · ${it.subtitle}" else it.title
                            } ?: uuid.take(8),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (onIgnoreEntry != null) {
                            TextButton(
                                onClick = { onIgnoreEntry(uuid) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = ignoreActionLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                        Icon(
                            imageVector = VetraIcons.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
