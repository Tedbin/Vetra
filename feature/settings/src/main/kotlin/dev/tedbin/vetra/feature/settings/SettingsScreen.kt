package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraHapticIntent
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.performReliableVetraHaptic
import java.net.URLDecoder
import java.util.Locale

const val DIAGNOSTIC_LOG_CAPACITY_BYTES: Int = 524_288

fun formatDiagnosticByteSize(bytes: Int): String {
    val safe = bytes.coerceAtLeast(0)
    return when {
        safe < 1024 -> "$safe B"
        safe < 1024 * 1024 -> {
            if (safe % 1024 == 0) "${safe / 1024} KB"
            else String.format(Locale.US, "%.1f KB", safe / 1024.0)
        }
        else -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
    }
}

fun formatDiagnosticSizeSummary(
    usedBytes: Int,
    capacityBytes: Int = DIAGNOSTIC_LOG_CAPACITY_BYTES,
): String = "${formatDiagnosticByteSize(usedBytes)} / ${formatDiagnosticByteSize(capacityBytes)}"

/**
 * Decodes an Android SAF `content://` URI and formats it into a human-readable directory
 * hierarchy such as `Primary / Documents / vault.kdbx`.
 */
fun formatReadableSafUri(
    rawUri: String?,
    primaryStorageLabel: String = "Primary storage",
    downloadsLabel: String = "Downloads",
): String? {
    val trimmed = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val decoded = runCatching {
        URLDecoder.decode(trimmed.replace("+", "%2B"), Charsets.UTF_8.name())
    }.getOrDefault(trimmed)

    if (!decoded.startsWith("content://", ignoreCase = true)) {
        val parts = decoded.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.size > 1) parts.joinToString(" / ") else decoded
    }

    val withoutScheme = decoded.substringAfter("://")
    val authority = withoutScheme.substringBefore('/', "")
    val path = withoutScheme.substringAfter('/', "")
    val docPayload = when {
        "/document/" in "/$path" -> "/$path".substringAfterLast("/document/")
        "/tree/" in "/$path" -> "/$path".substringAfterLast("/tree/")
        else -> path
    }.trim('/')

    if (docPayload.isEmpty()) return authority.ifBlank { decoded }

    if (docPayload.startsWith("raw:", ignoreCase = true)) {
        val rawPath = docPayload.substringAfter(':')
            .removePrefix("/storage/emulated/0")
            .removePrefix("/sdcard")
        val segments = rawPath.split('/').filter { it.isNotBlank() }
        return (listOf(primaryStorageLabel) + segments).joinToString(" / ")
    }

    if (':' in docPayload) {
        val volume = docPayload.substringBefore(':').trim()
        val relPath = docPayload.substringAfter(':').trim('/')
        val relSegments = relPath.split('/').filter { it.isNotBlank() }
        val prefix = when {
            volume.equals("primary", ignoreCase = true) -> listOf(primaryStorageLabel)
            volume.equals("home", ignoreCase = true) -> listOf(primaryStorageLabel, "Documents")
            authority.contains("downloads", ignoreCase = true) -> listOf(downloadsLabel)
            volume.isNotEmpty() -> listOf(volume)
            else -> emptyList()
        }
        val combined = prefix + relSegments
        if (combined.isNotEmpty()) return combined.joinToString(" / ")
    }

    val fallbackSegments = docPayload.split('/').filter { it.isNotBlank() }
    val providerPrefix = if (authority.contains("downloads", ignoreCase = true)) listOf(downloadsLabel) else emptyList()
    return (providerPrefix + fallbackSegments).joinToString(" / ").ifBlank { decoded }
}

@Immutable
data class SettingsRecentVaultItem(
    val vaultId: String,
    val displayName: String,
    val sourceSummary: String,
    val isSafBacked: Boolean = false,
    val lastOpenedEpochMs: Long = 0L,
)

/**
 * Pure helper for normalizing recent vaults list and gating switch taps in Settings.
 */
object SettingsRecentVaultPolicy {
    fun orderedRecentVaults(
        items: List<SettingsRecentVaultItem>,
        maxItems: Int = 8,
    ): List<SettingsRecentVaultItem> = items
        .groupBy { it.vaultId }
        .values
        .map { group -> group.maxBy { it.lastOpenedEpochMs } }
        .sortedByDescending { it.lastOpenedEpochMs }
        .take(maxItems)

    fun canSwitchTo(
        activeVaultId: String?,
        targetVaultId: String,
        isSwitchingVault: Boolean,
    ): Boolean = !isSwitchingVault && targetVaultId.isNotBlank() && targetVaultId != activeVaultId
}

@Composable
internal fun SettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .padding(start = 8.dp, top = 4.dp, bottom = 2.dp)
            .semantics { heading() },
    )
}

@Composable
internal fun <T> SettingsSingleChoicePickerSheet(
    title: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val hapticsLevel = LocalVetraHapticsLevel.current
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                options.forEachIndexed { idx, (value, label) ->
                    val isSelected = value == selectedValue
                    VetraSegmentedCard(
                        index = idx,
                        count = options.size,
                        onClick = {
                            performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                            onSelect(value)
                            onDismiss()
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                                    onSelect(value)
                                    onDismiss()
                                },
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun SettingsSearchResultsSection(results: List<SettingsSearchEntry>, highlightQuery: String) {
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    if (results.isEmpty()) {
        VetraSegmentedCard(index = 0, count = 1) {
            Text(
                text = stringResource(R.string.m5_t4_settings_search_empty, highlightQuery.trim()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
        results.forEachIndexed { idx, item ->
            VetraSegmentedCard(index = idx, count = results.size, onClick = item.onClick) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VetraIconBadge(icon = item.icon)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(buildHighlightedSettingsText(item.title, highlightQuery, highlightBg, highlightFg), style = MaterialTheme.typography.titleSmall)
                        Text(buildHighlightedSettingsText(item.subtitle, highlightQuery, highlightBg, highlightFg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(VetraIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action))
                }
            }
        }
    }
}

@Composable
fun SettingsRecentVaultsCard(
    activeVaultId: String?,
    recentVaults: List<SettingsRecentVaultItem>,
    isSwitchingVault: Boolean,
    onSelectRecentVault: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ordered = remember(recentVaults) { SettingsRecentVaultPolicy.orderedRecentVaults(recentVaults) }
    val primaryStorageLabel = stringResource(R.string.settings_saf_primary_storage)
    val downloadsStorageLabel = stringResource(R.string.settings_saf_downloads_storage)
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.settings_recent_vaults_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            if (ordered.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_recent_vaults_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                ordered.forEachIndexed { idx, item ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    val isActive = item.vaultId == activeVaultId
                    val canSwitch = SettingsRecentVaultPolicy.canSwitchTo(activeVaultId, item.vaultId, isSwitchingVault)
                    val readableSource = remember(item.sourceSummary, primaryStorageLabel, downloadsStorageLabel) {
                        if (item.sourceSummary.startsWith("content://", ignoreCase = true)) {
                            formatReadableSafUri(item.sourceSummary, primaryStorageLabel, downloadsStorageLabel).orEmpty()
                        } else {
                            item.sourceSummary
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VetraIconBadge(icon = if (item.isSafBacked) VetraIcons.Folder else VetraIcons.Vault)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = readableSource.ifBlank {
                                    stringResource(
                                        if (item.isSafBacked) R.string.settings_recent_vault_saf else R.string.settings_recent_vault_local,
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isActive) {
                            AssistChip(
                                onClick = {},
                                label = { Text(stringResource(R.string.settings_recent_vault_active)) },
                            )
                        } else {
                            TextButton(
                                enabled = canSwitch,
                                onClick = {
                                    if (SettingsRecentVaultPolicy.canSwitchTo(activeVaultId, item.vaultId, isSwitchingVault)) {
                                        onSelectRecentVault(item.vaultId)
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.settings_recent_vault_switch))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Keeps underlying Settings content mounted during vault switch (preventing white-screen flicker)
 * while overlaying a translucent scrim that blocks accidental taps.
 */
@Composable
fun SettingsVaultSwitchOverlayHost(
    isSwitchingVault: Boolean,
    targetVaultName: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        content()
        if (isSwitchingVault) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(VetraM3eTokens.ConnectedCardOuterRadius),
                    color = VetraM3eTokens.modalSurfaceContainerColor(),
                    border = VetraM3eTokens.cardBorderStroke(),
                    shadowElevation = VetraM3eTokens.listCardShadowElevation(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = if (!targetVaultName.isNullOrBlank()) {
                                stringResource(R.string.settings_switching_vault_target, targetVaultName)
                            } else {
                                stringResource(R.string.settings_switching_vault_overlay)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}
