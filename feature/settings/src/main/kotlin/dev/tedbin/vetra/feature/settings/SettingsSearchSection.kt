package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard

@Composable
internal fun SettingsSearchResultsSection(results: List<SettingsSearchEntry>, highlightQuery: String) {
    val scheme = MaterialTheme.colorScheme
    val highlightBg = scheme.primaryContainer
    val highlightFg = scheme.onPrimaryContainer
    if (results.isEmpty()) {
        VetraSegmentedCard(index = 0, count = 1) {
            Text(
                text = stringResource(R.string.m5_t4_settings_search_empty, highlightQuery.trim()),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        return
    }
    val grouped = remember(results) { results.groupBy { it.section } }
    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing)) {
        grouped.forEach { (sectionTitle, sectionItems) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sectionTitle.isNotBlank()) {
                    SettingsSectionHeader(sectionTitle)
                }
                Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                    sectionItems.forEachIndexed { idx, item ->
                        VetraSegmentedCard(index = idx, count = sectionItems.size, onClick = item.onClick) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(VetraIconSize.Standard),
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = buildHighlightedSettingsText(item.title, highlightQuery, highlightBg, highlightFg),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = scheme.onSurface,
                                    )
                                    Text(
                                        text = buildHighlightedSettingsText(item.subtitle, highlightQuery, highlightBg, highlightFg),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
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
            }
        }
    }
}
