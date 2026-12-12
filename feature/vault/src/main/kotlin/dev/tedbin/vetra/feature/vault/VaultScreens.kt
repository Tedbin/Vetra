package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.EntrySummary

@Composable
fun VaultUnlockScreen(
    glassState: VetraGlassState,
    isUnlocking: Boolean,
    errorMessage: String?,
    hasBiometricSlot: Boolean,
    onUnlockWithPassword: (CharArray) -> Unit,
    onUnlockWithBiometric: () -> Unit,
    onPickVaultFile: () -> Unit,
    onCreateNewVault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Use plain remember (never rememberTextFieldState / rememberSaveable) so master password
    // is NEVER serialized into Android SavedState Bundles across process death.
    val passwordState = remember { TextFieldState() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Vetra",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        VetraGlassCard(glassState = glassState, modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Unlock Single-KDBX Vault",
                    style = MaterialTheme.typography.titleMedium,
                )
                VetraSecurePasswordField(
                    state = passwordState,
                    label = "Master Password",
                    enabled = !isUnlocking,
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        enabled = !isUnlocking,
                        onClick = {
                            val chars = passwordState.text.toString().toCharArray()
                            passwordState.clearText()
                            onUnlockWithPassword(chars)
                        },
                    ) {
                        Text(if (isUnlocking) "Unlocking..." else "Unlock")
                    }
                    if (hasBiometricSlot) {
                        OutlinedButton(
                            enabled = !isUnlocking,
                            onClick = onUnlockWithBiometric,
                        ) {
                            Text("Biometric")
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(enabled = !isUnlocking, onClick = onPickVaultFile) {
                Text("Switch .kdbx")
            }
            OutlinedButton(enabled = !isUnlocking, onClick = onCreateNewVault) {
                Text("New Vault")
            }
        }
    }
}

@Composable
fun VaultListScreen(
    state: VaultListUiState,
    onEvent: (VaultListEvent) -> Unit,
    onEntryClick: (String) -> Unit,
    onCreateEntryClick: () -> Unit,
    onLockClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (state.isReadOnlyLegacyKdbx3) "Vault (KDBX 3.1 Read-Only)" else "Vault",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenSettingsClick) { Text("Settings") }
                OutlinedButton(onClick = onLockClick) { Text("Lock") }
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { onEvent(VaultListEvent.SearchQueryChanged(it)) },
            label = { Text("Search (Title, URL, 中文 / Pinyin)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.favoritesOnly,
                onClick = { onEvent(VaultListEvent.ToggleFavoritesOnly(!state.favoritesOnly)) },
                label = { Text("Favorites") },
            )
            if (!state.isReadOnlyLegacyKdbx3) {
                Button(onClick = onCreateEntryClick) {
                    Text("Add Entry")
                }
            }
        }

        if (state.errorMessage != null) {
            Text(
                text = state.errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.entries, key = { it.uuid }) { entry ->
                VaultEntryRow(
                    entry = entry,
                    otpCode = state.otpByEntryUuid[entry.uuid]?.code,
                    onClick = { onEntryClick(entry.uuid) },
                )
            }
        }
    }
}

@Composable
private fun VaultEntryRow(
    entry: EntrySummary,
    otpCode: String?,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = entry.title, style = MaterialTheme.typography.titleMedium)
            if (entry.subtitle.isNotBlank()) {
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (otpCode != null) {
                Text(
                    text = "OTP: $otpCode",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * Adaptive single-pane / two-pane layout for phones vs. foldables & tablets (>= 840dp).
 */
@Composable
fun VaultAdaptivePaneLayout(
    hasDetail: Boolean,
    listPane: @Composable () -> Unit,
    detailPane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 840.dp
        if (isTwoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(0.42f).fillMaxHeight()) { listPane() }
                VerticalDivider(modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp))
                Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) { detailPane() }
            }
        } else if (hasDetail) {
            detailPane()
        } else {
            listPane()
        }
    }
}
