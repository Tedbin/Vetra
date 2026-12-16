package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons

internal enum class SteamSection {
    CODE,
    CONFIRMATIONS,
}

@Composable
internal fun SteamEmptyAccountsCard(
    onBindClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = monicaSteamCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SteamEmptyShieldIllustration()
            Text(stringResource(R.string.steam_empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(stringResource(R.string.steam_empty_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(4.dp))
            Button(onClick = onBindClick, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.steam_bind_action), maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
internal fun ColumnScope.SteamTopBarOverflowMenuContent(
    selectedSection: SteamSection,
    hasSelectedAccount: Boolean,
    pendingConfirmationCount: Int,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onAddAccount: () -> Unit,
    onAlignTime: () -> Unit,
    onRefreshConfirmations: () -> Unit,
    onSelectSection: (SteamSection) -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.steam_menu_add_account), maxLines = 1) },
        leadingIcon = { Icon(VetraIcons.Add, contentDescription = null) },
        onClick = { onDismiss(); onAddAccount() },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.steam_align_time), maxLines = 1) },
        leadingIcon = { Icon(VetraActionIcons.Sync, contentDescription = null) },
        enabled = !isBusy,
        onClick = { onDismiss(); onAlignTime() },
    )
    if (hasSelectedAccount) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.steam_menu_refresh_confirmations), maxLines = 1) },
            leadingIcon = { Icon(VetraIcons.Security, contentDescription = null) },
            enabled = !isBusy,
            onClick = { onDismiss(); onRefreshConfirmations() },
        )
    }
    HorizontalDivider()
    DropdownMenuItem(
        text = { Text(stringResource(R.string.steam_section_code), maxLines = 1) },
        leadingIcon = { Icon(VetraIcons.Key, contentDescription = null) },
        trailingIcon = {
            if (selectedSection == SteamSection.CODE) {
                Icon(VetraActionIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        },
        onClick = { onDismiss(); onSelectSection(SteamSection.CODE) },
    )
    DropdownMenuItem(
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.steam_section_confirmations), maxLines = 1)
                if (pendingConfirmationCount > 0) {
                    Badge { Text(pendingConfirmationCount.toString(), maxLines = 1, softWrap = false) }
                }
            }
        },
        leadingIcon = { Icon(VetraIcons.Security, contentDescription = null) },
        trailingIcon = {
            if (selectedSection == SteamSection.CONFIRMATIONS) {
                Icon(VetraActionIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        },
        onClick = { onDismiss(); onSelectSection(SteamSection.CONFIRMATIONS) },
    )
}

@Composable
internal fun SteamConfirmationsEmptyCard(
    message: String,
    isBusy: Boolean,
    canRefresh: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = monicaSteamCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = VetraIcons.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                enabled = !isBusy && canRefresh,
                onClick = onRefresh,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.steam_menu_refresh_confirmations), maxLines = 1, softWrap = false)
            }
        }
    }
}

internal fun LazyListScope.steamConfirmationsSectionItems(
    keyPrefix: String,
    confirmations: List<SteamConfirmationItem>,
    selectedConfirmationIds: Set<String>,
    isBusy: Boolean,
    showEmptyState: Boolean,
    canRefresh: Boolean,
    searchQuery: String,
    onRefresh: () -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onReject: (SteamConfirmationItem) -> Unit,
    onAllow: (SteamConfirmationItem) -> Unit,
    onRejectSelected: (List<SteamConfirmationItem>) -> Unit,
    onAllowSelected: (List<SteamConfirmationItem>) -> Unit,
) {
    val selectedConfirmations = confirmations.filter { it.id in selectedConfirmationIds }
    if (showEmptyState || confirmations.isNotEmpty()) {
        item(key = "${keyPrefix}_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.steam_confirmations_section, confirmations.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showEmptyState) {
                    TextButton(enabled = !isBusy && canRefresh, onClick = onRefresh) {
                        Text(stringResource(R.string.steam_menu_refresh_confirmations), maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
    if (confirmations.isEmpty()) {
        if (showEmptyState) {
            item(key = "${keyPrefix}_empty") {
                SteamConfirmationsEmptyCard(
                    message = if (searchQuery.isNotBlank()) {
                        stringResource(R.string.steam_search_empty, searchQuery.trim())
                    } else {
                        stringResource(R.string.steam_confirmations_empty)
                    },
                    isBusy = isBusy,
                    canRefresh = canRefresh,
                    onRefresh = onRefresh,
                )
            }
        }
        return
    }
    if (confirmations.size > 1 || selectedConfirmationIds.isNotEmpty()) {
        item(key = "${keyPrefix}_batch_bar") {
            SteamBatchConfirmationBar(
                selectedCount = selectedConfirmations.size,
                totalCount = confirmations.size,
                isBusy = isBusy,
                onSelectAll = onSelectAll,
                onClearSelection = onClearSelection,
                onRejectSelected = { onRejectSelected(selectedConfirmations) },
                onAllowSelected = { onAllowSelected(selectedConfirmations) },
            )
        }
    }
    itemsIndexed(confirmations, key = { _, item -> "${keyPrefix}_${item.id}" }) { idx, item ->
        SteamConfirmationCard(
            index = idx,
            count = confirmations.size,
            item = item,
            isBusy = isBusy,
            isSelected = item.id in selectedConfirmationIds,
            showSelectionCheckbox = confirmations.size > 1 || selectedConfirmationIds.isNotEmpty(),
            onToggleSelect = { onToggleSelect(item.id) },
            onReject = { onReject(item) },
            onAllow = { onAllow(item) },
        )
    }
}
