package dev.tedbin.vetra

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraOledPureBlack
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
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

internal data class SecurityRiskTileItem(
    val metricIndex: Int,
    val label: String,
    val count: Int,
    val accentColor: Color,
)

/**
 * 2-column x 3-row M3E connected tile grid for the 6 security risk categories.
 * Borderless in Light & standard Dark (borders ONLY in OLED pure-black or high-contrast mode).
 */
@Composable
internal fun SecurityRiskTileGrid(
    tiles: List<SecurityRiskTileItem>,
    selectedMetricIndex: Int?,
    onSelectMetric: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = tiles.chunked(2)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing),
    ) {
        rows.forEachIndexed { rowIdx, rowItems ->
            val isFirstRow = rowIdx == 0
            val isLastRow = rowIdx == rows.lastIndex
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing),
            ) {
                rowItems.forEachIndexed { colIdx, item ->
                    val outer = VetraM3eTokens.ConnectedCardOuterRadius
                    val inner = VetraM3eTokens.ConnectedCardInnerRadius
                    val shape = RoundedCornerShape(
                        topStart = if (isFirstRow && colIdx == 0) outer else inner,
                        topEnd = if (isFirstRow && colIdx == 1) outer else inner,
                        bottomStart = if (isLastRow && colIdx == 0) outer else inner,
                        bottomEnd = if (isLastRow && colIdx == 1) outer else inner,
                    )
                    SecurityStatTile(
                        label = item.label,
                        count = item.count,
                        accentColor = item.accentColor,
                        isSelected = selectedMetricIndex == item.metricIndex && item.count > 0,
                        shape = shape,
                        onClick = { onSelectMetric(item.metricIndex) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun SecurityStatTile(
    label: String,
    count: Int,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    shape: RoundedCornerShape = RoundedCornerShape(18.dp),
) {
    val extended = LocalVetraExtendedColors.current
    val scheme = MaterialTheme.colorScheme
    val policy = LocalVetraVisualPolicy.current
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val isLightTheme = scheme.background.luminance() >= 0.5f
    val hasRisk = count > 0
    val containerColor = when {
        hasRisk && isSelected -> accentColor.copy(alpha = 0.16f)
        hasRisk -> VetraM3eTokens.listCardContainerColor()
        else -> extended.strengthStrong.copy(alpha = 0.08f)
    }
    // Borderless in Light & standard Dark (§3.1); borders ONLY in OLED or high-contrast mode.
    val border = when {
        policy.isSolidSurfaceForced -> BorderStroke(1.dp, if (hasRisk) accentColor else scheme.outline)
        oledPureBlack -> BorderStroke(
            width = 0.5.dp,
            color = if (hasRisk && isSelected) accentColor else scheme.outlineVariant.copy(alpha = 0.55f),
        )
        else -> null
    }
    val shadowElevation = policy.cardShadowElevation(
        isLightTheme = isLightTheme,
        isPressed = hasRisk && isSelected,
    )
    val valueColor = if (hasRisk) accentColor else extended.strengthStrong

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        shadowElevation = shadowElevation,
        tonalElevation = 0.dp,
        modifier = modifier
            .heightIn(min = 76.dp)
            .clickable(enabled = hasRisk, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum, zero",
                    ),
                    color = valueColor,
                )
                Icon(
                    imageVector = if (hasRisk) VetraActionIcons.Warning else VetraActionIcons.Check,
                    contentDescription = null,
                    tint = valueColor.copy(alpha = if (hasRisk) 0.9f else 0.72f),
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (hasRisk) scheme.onSurface else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!hasRisk) {
                Text(
                    text = stringResource(R.string.security_risk_clear),
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.strengthStrong.copy(alpha = 0.80f),
                    maxLines = 1,
                )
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
