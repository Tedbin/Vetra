package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
    val useColorized = mode in setOf(
        GeneratorMode.PASSWORD,
        GeneratorMode.PASSPHRASE,
        GeneratorMode.PIN,
        GeneratorMode.SYMBOL,
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(mode.labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                )
                if (useColorized) {
                    VetraPasswordStrengthBadge(
                        tier = tier,
                        label = stringResource(strengthLabelRes),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = scheme.surfaceContainerLowest.copy(alpha = 0.85f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCopy),
            ) {
                VetraForceLtr {
                    if (useColorized) {
                        Text(
                            text = rememberHighlightedPassword(primaryValue),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 20.sp,
                                lineHeight = 28.sp,
                            ),
                            modifier = Modifier.padding(14.dp),
                        )
                    } else {
                        Text(
                            text = primaryValue,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 18.sp,
                            ),
                            color = scheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onCopy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp),
                ) {
                    Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(R.string.detail_copy),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                if (onSaveToVault != null) {
                    FilledTonalButton(
                        onClick = onSaveToVault,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp),
                    ) {
                        Icon(VetraIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.generator_save_to_vault),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                )
                IconButton(
                    onClick = { onCopy(value) },
                    modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp),
                ) {
                    Icon(
                        imageVector = VetraIcons.Copy,
                        contentDescription = stringResource(R.string.detail_copy),
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.generator_history_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Icon(VetraActionIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = stringResource(R.string.generator_history_clear),
                            modifier = Modifier.padding(start = 4.dp),
                        )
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
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(history, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onCopyItem(item.value) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.group_done))
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
