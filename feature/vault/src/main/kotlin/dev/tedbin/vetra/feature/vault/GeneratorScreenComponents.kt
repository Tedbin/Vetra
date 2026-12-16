package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.designsystem.rememberHighlightedPassword
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics

/**
 * M3E Split Button mode selector matching Monica Pass:
 * Left pill segment (`primaryContainer`) regenerates; right chevron segment opens mode dropdown.
 */
@Composable
internal fun GeneratorModeSplitButton(
    selectedMode: GeneratorMode,
    onRegenerate: () -> Unit,
    onSelectMode: (GeneratorMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onRegenerate,
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 4.dp, bottomEnd = 4.dp),
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
            ) {
                Row(
                    modifier = Modifier.heightIn(min = 44.dp).padding(start = 16.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.generator_regenerate), modifier = Modifier.size(18.dp))
                    Text(stringResource(selectedMode.labelRes), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            Surface(
                onClick = { menuExpanded = true },
                shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 20.dp, bottomEnd = 20.dp),
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
            ) {
                Box(modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ExpandMore, contentDescription = stringResource(R.string.generator_select_mode), modifier = Modifier.size(20.dp))
                }
            }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            GeneratorMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                DropdownMenuItem(
                    text = { Text(stringResource(mode.labelRes), fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                    trailingIcon = if (isSelected) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp)) }
                    } else null,
                    onClick = {
                        menuExpanded = false
                        onSelectMode(mode)
                    },
                )
            }
        }
    }
}

@Composable
internal fun GeneratorResultCard(
    mode: GeneratorMode,
    primaryValue: String,
    onCopy: () -> Unit,
    onSaveToVault: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val report = remember(primaryValue) { PasswordEntropyEstimator.estimate(primaryValue) }
    val (tier, strengthLabelRes) = when (report.level) {
        PasswordStrengthLevel.VERY_WEAK -> 0 to R.string.gen_strength_very_weak
        PasswordStrengthLevel.WEAK -> 1 to R.string.gen_strength_weak
        PasswordStrengthLevel.FAIR -> 2 to R.string.gen_strength_fair
        PasswordStrengthLevel.STRONG -> 3 to R.string.gen_strength_strong
        PasswordStrengthLevel.VERY_STRONG -> 4 to R.string.gen_strength_very_strong
    }
    val useColorized = mode in setOf(GeneratorMode.PASSWORD, GeneratorMode.PASSPHRASE, GeneratorMode.PIN, GeneratorMode.SYMBOL)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(VetraIcons.Key, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                    Text(
                        text = stringResource(mode.generatedTitleRes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onSaveToVault != null) {
                        IconButton(onClick = onSaveToVault, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                            Icon(
                                imageVector = VetraIcons.Add,
                                contentDescription = stringResource(R.string.generator_save_to_vault),
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Surface(
                        onClick = onCopy,
                        shape = RoundedCornerShape(20.dp),
                        color = scheme.surface.copy(alpha = 0.85f),
                        contentColor = scheme.onSurface,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(stringResource(R.string.detail_copy), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onCopy)
                    .padding(vertical = 4.dp),
            ) {
                VetraForceLtr {
                    if (useColorized) {
                        Text(
                            text = rememberHighlightedPassword(primaryValue),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 20.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = scheme.onPrimaryContainer,
                        )
                    } else {
                        Text(
                            text = primaryValue,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 18.sp),
                            color = scheme.onPrimaryContainer,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.generator_strength_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                    )
                    Text(
                        text = stringResource(R.string.generator_length_chars, primaryValue.length),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onPrimaryContainer,
                    )
                }
                if (useColorized) {
                    Surface(shape = RoundedCornerShape(12.dp), color = scheme.surface.copy(alpha = 0.90f)) {
                        VetraPasswordStrengthBadge(tier = tier, label = stringResource(strengthLabelRes))
                    }
                }
            }
        }
    }
}

@Composable
internal fun GeneratorSettingsCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

@Composable
internal fun GeneratorCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Checkbox) {
                haptics.segmentTick()
                onCheckedChange(!checked)
            }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        )
    }
}

@Composable
internal fun GeneratorCopyableKeyBlock(
    title: String,
    value: String,
    onCopy: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                IconButton(onClick = { onCopy(value) }, modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp)) {
                    Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), tint = scheme.primary, modifier = Modifier.size(18.dp))
                }
            }
            VetraForceLtr {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = scheme.onSurface,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun GeneratorHistorySheet(
    history: List<GeneratorHistoryItem>,
    onCopyItem: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.generator_history_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Icon(VetraActionIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(stringResource(R.string.generator_history_clear), modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            if (history.isEmpty()) {
                Text(
                    text = stringResource(R.string.generator_history_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(history, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth().clickable { onCopyItem(item.value) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(item.mode.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    VetraForceLtr {
                                        Text(
                                            text = item.value,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.group_done)) }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
