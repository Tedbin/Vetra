package dev.tedbin.vetra

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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

internal data class SecurityIssueRowItem(
    val metricIndex: Int,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val count: Int,
    val accentColor: Color,
)

/**
 * Monica Pass `SecurityIssueGrid` 1:1 port:
 * Vertical list of flat clickable rows (`heightIn(min = 72.dp)`, `40.dp` `12.dp`-rounded tinted
 * icon box, title + subtitle, bold count, trailing chevron).
 */
@Composable
internal fun SecurityIssueGrid(
    items: List<SecurityIssueRowItem>,
    selectedMetricIndex: Int?,
    onSelectMetric: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.security_risk_section_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
        )
        items.forEach { item ->
            SecurityIssueRow(
                item = item,
                isSelected = selectedMetricIndex == item.metricIndex && item.count > 0,
                onClick = { onSelectMetric(item.metricIndex) },
            )
        }
    }
}

@Composable
private fun SecurityIssueRow(
    item: SecurityIssueRowItem,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = LocalVetraExtendedColors.current
    val hasRisk = item.count > 0
    val accent = if (hasRisk) item.accentColor else extended.strengthStrong
    val rowBg = if (isSelected) scheme.surfaceContainerHigh.copy(alpha = 0.65f) else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(rowBg)
            .clickable(enabled = hasRisk, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(accent.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = item.count.toString(),
            style = MaterialTheme.typography.titleMedium.copy(
                fontFeatureSettings = "tnum, zero",
            ),
            fontWeight = FontWeight.Bold,
            color = if (hasRisk) accent else scheme.onSurface,
        )
        Icon(
            imageVector = VetraIcons.ChevronRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
        )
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
                .heightIn(min = 48.dp),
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
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                uuids.take(20).forEach { uuid ->
                    val summary = entryMap[uuid]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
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
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(text = ignoreActionLabel, style = MaterialTheme.typography.labelMedium)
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
