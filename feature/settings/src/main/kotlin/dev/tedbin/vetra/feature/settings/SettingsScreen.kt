package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraGroupedSection
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import java.net.URLDecoder
import java.util.Locale

const val DIAGNOSTIC_LOG_CAPACITY_BYTES: Int = 524_288

internal val SETTINGS_ROW_MIN_HEIGHT = 54.dp
internal val SETTINGS_ROW_DIVIDER_INDENT = 52.dp

/**
 * Calm neutral section header for 1Password 8 grouped settings blocks.
 */
@Composable
internal fun SettingsSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .padding(start = 16.dp, top = 4.dp, bottom = 2.dp)
            .semantics { heading() },
    )
}

/**
 * Uniform-height (`>= 54.dp`) 1Password 8 grouped settings action row with neutral `20.dp`
 * leading icon, crisp title, optional subtitle, optional trailing value (`onSurfaceVariant`),
 * and chevron or custom trailing slot.
 */
@Composable
internal fun SettingsGroupedRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingValue: String? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = SETTINGS_ROW_MIN_HEIGHT)
        .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
        .padding(horizontal = 16.dp, vertical = 12.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) iconTint else iconTint.copy(alpha = 0.45f),
            modifier = Modifier.size(VetraIconSize.Action),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else {
            if (!trailingValue.isNullOrBlank()) {
                Text(
                    text = trailingValue,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showChevron && onClick != null) {
                Icon(
                    imageVector = VetraIcons.ChevronRight,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Uniform-height (`>= 54.dp`) 1Password 8 grouped settings toggle row with neutral `20.dp`
 * leading icon and trailing Material 3 [Switch].
 */
@Composable
internal fun SettingsGroupedToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    enabled: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SETTINGS_ROW_MIN_HEIGHT)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) iconTint else iconTint.copy(alpha = 0.45f),
            modifier = Modifier.size(VetraIconSize.Action),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

/**
 * Clean single-choice [VetraSheet] picker used by single-line Settings rows (e.g. Clipboard
 * Auto-Clear, Background Auto-Lock Timeout).
 */
@Composable
internal fun <T> SettingsSingleChoicePickerSheet(
    title: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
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
            VetraGroupedSection {
                options.forEachIndexed { idx, (value, label) ->
                    if (idx > 0) VetraHairlineDivider(startIndent = 16.dp)
                    val isSelected = value == selectedValue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = SETTINGS_ROW_MIN_HEIGHT)
                            .clickable {
                                onSelect(value)
                                onDismiss()
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (isSelected) cs.primary else cs.onSurface,
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = VetraActionIcons.Check,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(VetraIconSize.Action),
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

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
    val cs = MaterialTheme.colorScheme
    VetraGroupedSection(modifier = modifier) {
        Text(
            text = stringResource(R.string.settings_recent_vaults_title),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)
                .semantics { heading() },
        )
        if (ordered.isEmpty()) {
            Text(
                text = stringResource(R.string.settings_recent_vaults_empty),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        } else {
            ordered.forEachIndexed { idx, item ->
                if (idx > 0) VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                val isActive = item.vaultId == activeVaultId
                val canSwitch = SettingsRecentVaultPolicy.canSwitchTo(activeVaultId, item.vaultId, isSwitchingVault)
                val readableSource = remember(item.sourceSummary, primaryStorageLabel, downloadsStorageLabel) {
                    if (item.sourceSummary.startsWith("content://", ignoreCase = true)) {
                        formatReadableSafUri(item.sourceSummary, primaryStorageLabel, downloadsStorageLabel).orEmpty()
                    } else {
                        item.sourceSummary
                    }
                }
                SettingsGroupedRow(
                    icon = if (item.isSafBacked) VetraIcons.Folder else VetraIcons.Vault,
                    title = item.displayName,
                    subtitle = readableSource.ifBlank {
                        stringResource(
                            if (item.isSafBacked) R.string.settings_recent_vault_saf else R.string.settings_recent_vault_local,
                        )
                    },
                    showChevron = false,
                    trailing = {
                        if (isActive) {
                            VetraStatusPill(
                                text = stringResource(R.string.settings_recent_vault_active),
                                containerColor = cs.surfaceContainerHigh,
                                contentColor = cs.onSurfaceVariant,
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
                    },
                )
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
                    shape = RoundedCornerShape(VetraM3eTokens.CardCornerRadius),
                    color = VetraM3eTokens.modalSurfaceContainerColor(),
                    border = VetraM3eTokens.cardBorderStroke(),
                    shadowElevation = 0.dp,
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
