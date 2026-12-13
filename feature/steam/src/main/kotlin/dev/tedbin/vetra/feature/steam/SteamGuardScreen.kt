package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SteamGuardScreen(
    state: SteamGuardUiState,
    isScreenRecordingActive: Boolean,
    pendingEncryptedMaFileName: String? = null,
    onEvent: (SteamGuardEvent) -> Unit,
    onCopyCode: (String) -> Unit,
    onImportMaFileClick: () -> Unit,
    onExportMaFileClick: (entryUuid: String) -> Unit,
    onSubmitMaFilePassphrase: (CharArray) -> Unit = {},
    onDismissMaFilePassphrase: () -> Unit = {},
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showQrLoginDialog by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(onClick = onBackClick) {
                Icon(
                    imageVector = VetraIcons.Back,
                    contentDescription = stringResource(R.string.steam_back),
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = stringResource(R.string.steam_title),
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            FilledTonalIconButton(
                enabled = !state.isBusy,
                onClick = { onEvent(SteamGuardEvent.AlignSteamTime) },
            ) {
                Icon(
                    imageVector = VetraActionIcons.Sync,
                    contentDescription = stringResource(R.string.steam_align_time),
                    modifier = Modifier.size(20.dp),
                )
            }
            Button(onClick = onImportMaFileClick) {
                Text(stringResource(R.string.steam_import_short), maxLines = 1)
            }
        }

        state.statusMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        state.errorMessage?.let { err ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        if (state.accounts.isEmpty()) {
            VetraEmptyStateCard(
                icon = VetraIcons.Authenticator,
                title = stringResource(R.string.steam_empty_title),
                subtitle = stringResource(R.string.steam_empty_desc),
                actionLabel = stringResource(R.string.steam_import_mafile),
                onActionClick = onImportMaFileClick,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.accounts.forEach { acc ->
                    FilterChip(
                        selected = acc.entryUuid == state.selectedEntryUuid,
                        onClick = { onEvent(SteamGuardEvent.SelectAccount(acc.entryUuid)) },
                        label = { Text(acc.accountName.ifBlank { acc.steamId }) },
                    )
                }
            }

            val selected = state.accounts.firstOrNull { it.entryUuid == state.selectedEntryUuid }
            val otp = selected?.let { state.codeByEntryUuid[it.entryUuid] }
            if (selected != null) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = selected.accountName.ifBlank { selected.steamId },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                val displayCode = if (isScreenRecordingActive) "•••••" else (otp?.code ?: "-----")
                                Text(
                                    text = displayCode,
                                    style = VetraSecretTypography.otpHero,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.steam_remaining_offset,
                                        otp?.remainingSec ?: 0,
                                        state.timeOffsetSec,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (otp != null) {
                                VetraOtpCountdownRing(
                                    remainingSeconds = otp.remainingSec.coerceAtLeast(0),
                                    periodSeconds = otp.periodSec.coerceAtLeast(1),
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (!isScreenRecordingActive && otp != null) {
                                Button(onClick = { onCopyCode(otp.code) }) {
                                    Text(stringResource(R.string.steam_copy_code))
                                }
                            }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { onEvent(SteamGuardEvent.RefreshConfirmations) },
                            ) { Text(stringResource(R.string.steam_confirmations)) }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { showQrLoginDialog = true },
                            ) { Text(stringResource(R.string.steam_qr_login)) }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { showTokenDialog = true },
                            ) { Text(stringResource(R.string.steam_tokens)) }
                            OutlinedButton(
                                enabled = !state.isBusy,
                                onClick = { onExportMaFileClick(selected.entryUuid) },
                            ) { Text(stringResource(R.string.steam_export_mafile)) }
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.confirmations, key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(item.headline, style = MaterialTheme.typography.titleSmall)
                            if (item.summary.isNotBlank()) {
                                Text(item.summary, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !state.isBusy,
                                    onClick = { onEvent(SteamGuardEvent.RespondConfirmation(item, allow = true)) },
                                ) { Text(stringResource(R.string.steam_allow)) }
                                OutlinedButton(
                                    enabled = !state.isBusy,
                                    onClick = { onEvent(SteamGuardEvent.RespondConfirmation(item, allow = false)) },
                                ) { Text(stringResource(R.string.steam_reject)) }
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.navigationBarsPadding().height(24.dp)) }
            }
        }
    }

    if (showQrLoginDialog) {
        val qrState = remember { TextFieldState() }
        AlertDialog(
            onDismissRequest = { qrState.clearText(); showQrLoginDialog = false },
            title = { Text(stringResource(R.string.steam_qr_dialog_title)) },
            text = {
                VetraSecurePasswordField(
                    state = qrState,
                    label = stringResource(R.string.steam_qr_dialog_label),
                    isScreenRecordingActive = isScreenRecordingActive,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chars = qrState.text.toZeroizableCharArray()
                        qrState.clearText()
                        showQrLoginDialog = false
                        onEvent(SteamGuardEvent.SignQrLoginChallenge(chars))
                    },
                ) { Text(stringResource(R.string.steam_qr_approve)) }
            },
            dismissButton = {
                TextButton(onClick = { qrState.clearText(); showQrLoginDialog = false }) {
                    Text(stringResource(R.string.steam_cancel))
                }
            },
        )
    }

    if (showTokenDialog) {
        val accessState = remember { TextFieldState() }
        val refreshState = remember { TextFieldState() }
        AlertDialog(
            onDismissRequest = { accessState.clearText(); refreshState.clearText(); showTokenDialog = false },
            title = { Text(stringResource(R.string.steam_token_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VetraSecurePasswordField(
                        state = accessState,
                        label = stringResource(R.string.steam_access_token),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                    VetraSecurePasswordField(
                        state = refreshState,
                        label = stringResource(R.string.steam_refresh_token),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val accessChars = if (accessState.text.isNotEmpty()) accessState.text.toZeroizableCharArray() else null
                        val refreshChars = if (refreshState.text.isNotEmpty()) refreshState.text.toZeroizableCharArray() else null
                        accessState.clearText()
                        refreshState.clearText()
                        showTokenDialog = false
                        onEvent(SteamGuardEvent.UpdateSessionTokens(accessChars, refreshChars))
                    },
                ) { Text(stringResource(R.string.steam_save)) }
            },
            dismissButton = {
                TextButton(onClick = { accessState.clearText(); refreshState.clearText(); showTokenDialog = false }) {
                    Text(stringResource(R.string.steam_cancel))
                }
            },
        )
    }

    if (pendingEncryptedMaFileName != null) {
        val passphraseState = remember(pendingEncryptedMaFileName) { TextFieldState() }
        AlertDialog(
            onDismissRequest = { passphraseState.clearText(); onDismissMaFilePassphrase() },
            title = { Text(stringResource(R.string.steam_passphrase_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.steam_passphrase_desc, pendingEncryptedMaFileName),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    VetraSecurePasswordField(
                        state = passphraseState,
                        label = stringResource(R.string.steam_passphrase_label),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chars = passphraseState.text.toZeroizableCharArray()
                        passphraseState.clearText()
                        onSubmitMaFilePassphrase(chars)
                    },
                ) { Text(stringResource(R.string.steam_import_short)) }
            },
            dismissButton = {
                TextButton(onClick = { passphraseState.clearText(); onDismissMaFilePassphrase() }) {
                    Text(stringResource(R.string.steam_cancel))
                }
            },
        )
    }
}
