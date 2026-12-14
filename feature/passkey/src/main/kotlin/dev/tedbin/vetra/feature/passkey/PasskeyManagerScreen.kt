package dev.tedbin.vetra.feature.passkey

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.passkeyhardware.HardwareTransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private enum class PasskeyManagerTab { VAULT_PASSKEYS, HARDWARE_KEYS }

/**
 * Vault-wide Passkey Manager listing all `KPEX_PASSKEY_*` credentials in the active KDBX vault,
 * plus an integrated active FIDO2 Hardware Security Key management tab.
 */
@Composable
fun PasskeyManagerScreen(
    handle: VaultHandle,
    persistMutation: suspend () -> Unit,
    onOpenEntry: (String) -> Unit,
    onBackClick: () -> Unit,
    hardwareKeyState: HardwareKeyManagementState = HardwareKeyManagementState(),
    onScanHardwareKey: (HardwareTransportType) -> Unit = {},
    onSetHardwarePin: (CharArray) -> Unit = {},
    onChangeHardwarePin: (currentPin: CharArray, newPin: CharArray) -> Unit = { _, _ -> },
    onRefreshResidentCredentials: () -> Unit = {},
    isScreenRecordingActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(PasskeyManagerTab.VAULT_PASSKEYS) }
    var passkeys by remember(handle) { mutableStateOf<List<PasskeyMatch>>(emptyList()) }
    var reloadTick by remember(handle) { mutableIntStateOf(0) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<PasskeyMatch?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    val isReadOnly = remember(handle) { runCatching { handle.isReadOnlyLegacyKdbx3() }.getOrDefault(false) }
    val deletedLabel = stringResource(R.string.passkey_manager_deleted)

    LaunchedEffect(handle, reloadTick) {
        if (handle.isLocked()) {
            passkeys = emptyList()
            return@LaunchedEffect
        }
        runCatching {
            passkeys = withContext(Dispatchers.IO) { handle.listAllPasskeys() }
        }.onFailure { err -> errorMsg = err.message }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalIconButton(onClick = onBackClick) {
                Icon(VetraIcons.Back, contentDescription = stringResource(R.string.passkey_manager_back))
            }
            Text(
                text = stringResource(R.string.passkey_manager_title),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraStatusPill(text = stringResource(R.string.passkey_manager_count, passkeys.size))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeTab == PasskeyManagerTab.VAULT_PASSKEYS,
                        onClick = { activeTab = PasskeyManagerTab.VAULT_PASSKEYS },
                        label = { Text(stringResource(R.string.passkey_tab_vault), maxLines = 1, softWrap = false) },
                    )
                    FilterChip(
                        selected = activeTab == PasskeyManagerTab.HARDWARE_KEYS,
                        onClick = { activeTab = PasskeyManagerTab.HARDWARE_KEYS },
                        label = { Text(stringResource(R.string.passkey_tab_hardware), maxLines = 1, softWrap = false) },
                    )
                }
            }
        }

        if (activeTab == PasskeyManagerTab.HARDWARE_KEYS) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                HardwareKeyManagementSection(
                    state = hardwareKeyState,
                    onScanHardwareKey = onScanHardwareKey,
                    onSetPin = onSetHardwarePin,
                    onChangePin = onChangeHardwarePin,
                    onRefreshResidentCredentials = onRefreshResidentCredentials,
                    isScreenRecordingActive = isScreenRecordingActive,
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        } else {
            statusMsg?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            if (passkeys.isEmpty()) {
                Text(
                    text = stringResource(R.string.passkey_manager_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(passkeys, key = { "${it.entryUuid}:${it.credentialIdB64Url}" }) { item ->
                        VaultPasskeyCard(
                            item = item,
                            isReadOnly = isReadOnly,
                            isBusy = isBusy,
                            onOpenEntry = { onOpenEntry(item.entryUuid) },
                            onRequestDelete = { pendingDelete = item },
                        )
                    }
                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        VetraDialog(
            onDismissRequest = { if (!isBusy) pendingDelete = null },
            title = stringResource(R.string.passkey_manager_delete_title),
            icon = VetraActionIcons.Delete,
            isDestructive = true,
            confirmButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        isBusy = true
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { handle.deletePasskey(target.entryUuid) }
                                persistMutation()
                                statusMsg = deletedLabel
                                errorMsg = null
                                reloadTick += 1
                            }.onFailure { err -> errorMsg = err.message }
                            isBusy = false
                            pendingDelete = null
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.passkey_manager_confirm_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = !isBusy, onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.passkey_manager_cancel))
                }
            },
        ) {
            Text(
                stringResource(
                    R.string.passkey_manager_delete_body,
                    target.rpId,
                    target.userName.ifBlank { target.entryTitle },
                ),
            )
        }
    }
}

@Composable
private fun VaultPasskeyCard(
    item: PasskeyMatch,
    isReadOnly: Boolean,
    isBusy: Boolean,
    onOpenEntry: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                VetraEntryAvatar(
                    title = item.entryTitle.ifBlank { item.rpId },
                    urls = listOf("https://${item.rpId}"),
                    fallbackIcon = VetraIcons.Key,
                    size = 42.dp,
                    cornerRadius = 12.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.entryTitle.ifBlank { item.rpId },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.rpId} · ${item.userName.ifBlank { item.userDisplayName }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.createdAtEpochSec > 0L) {
                        val formatted = remember(item.createdAtEpochSec) {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                .format(Date(item.createdAtEpochSec * 1000L))
                        }
                        Text(
                            text = stringResource(R.string.passkey_manager_created, formatted),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenEntry) {
                    Text(stringResource(R.string.passkey_manager_open_entry))
                }
                if (!isReadOnly) {
                    TextButton(enabled = !isBusy, onClick = onRequestDelete) {
                        Text(text = stringResource(R.string.passkey_manager_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
