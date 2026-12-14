package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.session.toZeroizableCharArray

@Composable
internal fun SteamGuardDialogs(
    showBindDialog: Boolean,
    activeBindMethod: SteamBindMethod,
    hasSelectedAccount: Boolean,
    showRecoveryConfirmDialog: Boolean,
    showQrLoginDialog: Boolean,
    showTokenDialog: Boolean,
    pendingEncryptedMaFileName: String?,
    isScreenRecordingActive: Boolean,
    onDismissBindDialog: () -> Unit,
    onImportMaFileClick: () -> Unit,
    onOpenQrLoginFromBind: () -> Unit,
    onDismissRecoveryConfirm: () -> Unit,
    onConfirmRevealRecovery: () -> Unit,
    onDismissQrLogin: () -> Unit,
    onDismissTokenDialog: () -> Unit,
    onEvent: (SteamGuardEvent) -> Unit,
    onSubmitMaFilePassphrase: (CharArray) -> Unit,
    onDismissMaFilePassphrase: () -> Unit,
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingOfflineMaFile by remember { mutableStateOf<PendingOfflineMaFile?>(null) }
    val localMaFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { readSteamDocumentCapped(context, uri, "account.maFile") }
                ?: return@launch
            val (bytes, name) = loaded
            val (isEncrypted, requiresManifest) = detectEncryptedMaFilePayload(bytes)
            if (isEncrypted) {
                pendingOfflineMaFile?.zeroize()
                pendingOfflineMaFile = PendingOfflineMaFile(name, bytes, requiresManifest)
            } else {
                onEvent(
                    SteamGuardEvent.ImportMaFileOffline(
                        payloadBytes = bytes,
                        fileName = name,
                        successMessage = context.getString(R.string.steam_sda_import_success, name),
                        defaultErrorMessage = context.getString(R.string.steam_sda_import_failed),
                    ),
                )
            }
        }
    }

    if (showBindDialog) {
        SteamBindDialog(
            activeBindMethod = activeBindMethod,
            hasSelectedAccount = hasSelectedAccount,
            isScreenRecordingActive = isScreenRecordingActive,
            onSelectMethod = { onEvent(SteamGuardEvent.SelectBindMethod(it)) },
            onImportMaFileClick = {
                onDismissBindDialog()
                onBeforeLaunchExternalPicker()
                runCatching { localMaFileLauncher.launch(arrayOf("*/*")) }
                    .onFailure { onExternalPickerLaunchFailed(); onImportMaFileClick() }
            },
            onOpenQrLogin = {
                onDismissBindDialog()
                onOpenQrLoginFromBind()
            },
            onEvent = onEvent,
            onDismiss = onDismissBindDialog,
        )
    }

    pendingOfflineMaFile?.let { pending ->
        SteamSdaDecryptDialog(
            pending = pending,
            isScreenRecordingActive = isScreenRecordingActive,
            onDecryptOffline = { payload, passChars, manifest ->
                pendingOfflineMaFile = null
                onEvent(
                    SteamGuardEvent.ImportMaFileOffline(
                        payloadBytes = payload,
                        passphraseChars = passChars,
                        manifestBytes = manifest,
                        fileName = pending.fileName,
                        successMessage = context.getString(R.string.steam_sda_import_success, pending.fileName),
                        defaultErrorMessage = context.getString(R.string.steam_sda_import_failed),
                    ),
                )
            },
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onDismiss = { pendingOfflineMaFile = null },
        )
    }

    if (showRecoveryConfirmDialog) {
        RecoveryCodeConfirmDialog(
            onConfirm = {
                onDismissRecoveryConfirm()
                onConfirmRevealRecovery()
            },
            onDismiss = onDismissRecoveryConfirm,
        )
    }

    if (showQrLoginDialog) {
        val qrState = remember { TextFieldState() }
        DisposableEffect(Unit) { onDispose { qrState.clearText() } }
        VetraDialog(
            onDismissRequest = { qrState.clearText(); onDismissQrLogin() },
            title = stringResource(R.string.steam_qr_dialog_title),
            icon = VetraIcons.QrCode,
            confirmButton = {
                Button(
                    onClick = {
                        val chars = qrState.text.toZeroizableCharArray()
                        qrState.clearText()
                        onDismissQrLogin()
                        onEvent(SteamGuardEvent.SignQrLoginChallenge(chars))
                    },
                ) { Text(stringResource(R.string.steam_qr_approve)) }
            },
            dismissButton = {
                TextButton(onClick = { qrState.clearText(); onDismissQrLogin() }) {
                    Text(stringResource(R.string.steam_cancel))
                }
            },
        ) {
            VetraSecurePasswordField(
                state = qrState,
                label = stringResource(R.string.steam_qr_dialog_label),
                isScreenRecordingActive = isScreenRecordingActive,
            )
        }
    }

    if (showTokenDialog) {
        val accessState = remember { TextFieldState() }
        val refreshState = remember { TextFieldState() }
        DisposableEffect(Unit) {
            onDispose {
                accessState.clearText()
                refreshState.clearText()
            }
        }
        VetraDialog(
            onDismissRequest = { accessState.clearText(); refreshState.clearText(); onDismissTokenDialog() },
            title = stringResource(R.string.steam_token_dialog_title),
            icon = VetraIcons.Key,
            confirmButton = {
                Button(
                    onClick = {
                        val accessChars = if (accessState.text.isNotEmpty()) accessState.text.toZeroizableCharArray() else null
                        val refreshChars = if (refreshState.text.isNotEmpty()) refreshState.text.toZeroizableCharArray() else null
                        accessState.clearText()
                        refreshState.clearText()
                        onDismissTokenDialog()
                        onEvent(SteamGuardEvent.UpdateSessionTokens(accessChars, refreshChars))
                    },
                ) { Text(stringResource(R.string.steam_save)) }
            },
            dismissButton = {
                TextButton(onClick = { accessState.clearText(); refreshState.clearText(); onDismissTokenDialog() }) {
                    Text(stringResource(R.string.steam_cancel))
                }
            },
        ) {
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
    }

    if (pendingEncryptedMaFileName != null) {
        LegacyMaFilePassphraseDialog(
            fileName = pendingEncryptedMaFileName,
            isScreenRecordingActive = isScreenRecordingActive,
            onSubmit = onSubmitMaFilePassphrase,
            onDismiss = onDismissMaFilePassphrase,
        )
    }
}

@Composable
private fun SteamBindDialog(
    activeBindMethod: SteamBindMethod,
    hasSelectedAccount: Boolean,
    isScreenRecordingActive: Boolean,
    onSelectMethod: (SteamBindMethod) -> Unit,
    onImportMaFileClick: () -> Unit,
    onOpenQrLogin: () -> Unit,
    onEvent: (SteamGuardEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    var accountName by remember { mutableStateOf("") }
    var steamIdInput by remember { mutableStateOf("") }
    val passwordState = remember { TextFieldState() }
    val sharedSecretState = remember { TextFieldState() }
    val identitySecretState = remember { TextFieldState() }
    val revocationState = remember { TextFieldState() }
    val refreshTokenState = remember { TextFieldState() }

    fun clearSensitiveStates() {
        passwordState.clearText()
        sharedSecretState.clearText()
        identitySecretState.clearText()
        revocationState.clearText()
        refreshTokenState.clearText()
    }

    DisposableEffect(Unit) { onDispose { clearSensitiveStates() } }

    val canConfirm = when (activeBindMethod) {
        SteamBindMethod.MAFILE -> true
        SteamBindMethod.QR_LOGIN -> hasSelectedAccount
        SteamBindMethod.SECRET_ONLY -> accountName.isNotBlank() && sharedSecretState.text.isNotBlank()
        SteamBindMethod.CREDENTIALS -> accountName.isNotBlank() &&
            passwordState.text.isNotBlank() &&
            (sharedSecretState.text.isNotBlank() || refreshTokenState.text.isNotBlank())
    }

    VetraDialog(
        onDismissRequest = { clearSensitiveStates(); onDismiss() },
        title = stringResource(R.string.steam_bind_dialog_title),
        icon = VetraIcons.Authenticator,
        confirmButton = {
            Button(
                enabled = canConfirm,
                onClick = {
                    when (activeBindMethod) {
                        SteamBindMethod.MAFILE -> {
                            clearSensitiveStates()
                            onImportMaFileClick()
                        }
                        SteamBindMethod.QR_LOGIN -> {
                            clearSensitiveStates()
                            onOpenQrLogin()
                        }
                        SteamBindMethod.SECRET_ONLY -> {
                            val shared = sharedSecretState.text.toZeroizableCharArray()
                            val identity = if (identitySecretState.text.isNotBlank()) identitySecretState.text.toZeroizableCharArray() else null
                            val revocation = if (revocationState.text.isNotBlank()) revocationState.text.toZeroizableCharArray() else null
                            clearSensitiveStates()
                            onDismiss()
                            onEvent(
                                SteamGuardEvent.BindSecretOnly(
                                    accountName = accountName,
                                    sharedSecretChars = shared,
                                    identitySecretChars = identity,
                                    steamIdRaw = steamIdInput,
                                    revocationCodeChars = revocation,
                                ),
                            )
                        }
                        SteamBindMethod.CREDENTIALS -> {
                            val pwd = passwordState.text.toZeroizableCharArray()
                            val shared = if (sharedSecretState.text.isNotBlank()) sharedSecretState.text.toZeroizableCharArray() else null
                            val refresh = if (refreshTokenState.text.isNotBlank()) refreshTokenState.text.toZeroizableCharArray() else null
                            clearSensitiveStates()
                            onDismiss()
                            onEvent(
                                SteamGuardEvent.BindWithCredentials(
                                    accountName = accountName,
                                    passwordChars = pwd,
                                    sharedSecretChars = shared,
                                    refreshTokenChars = refresh,
                                    steamIdRaw = steamIdInput,
                                ),
                            )
                        }
                    }
                },
            ) {
                val actionRes = when (activeBindMethod) {
                    SteamBindMethod.MAFILE -> R.string.steam_bind_mafile_pick
                    SteamBindMethod.QR_LOGIN -> R.string.steam_bind_qr_open
                    SteamBindMethod.SECRET_ONLY, SteamBindMethod.CREDENTIALS -> R.string.steam_bind_confirm
                }
                Text(stringResource(actionRes), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        },
        dismissButton = {
            TextButton(onClick = { clearSensitiveStates(); onDismiss() }) {
                Text(stringResource(R.string.steam_cancel), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SteamBindMethod.entries.forEach { method ->
                    val labelRes = when (method) {
                        SteamBindMethod.MAFILE -> R.string.steam_bind_mode_mafile
                        SteamBindMethod.SECRET_ONLY -> R.string.steam_bind_mode_secret
                        SteamBindMethod.CREDENTIALS -> R.string.steam_bind_mode_credentials
                        SteamBindMethod.QR_LOGIN -> R.string.steam_bind_mode_qr
                    }
                    FilterChip(
                        selected = activeBindMethod == method,
                        onClick = { onSelectMethod(method) },
                        label = {
                            Text(
                                text = stringResource(labelRes),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            when (activeBindMethod) {
                SteamBindMethod.MAFILE -> Text(
                    text = stringResource(R.string.steam_bind_mafile_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SteamBindMethod.QR_LOGIN -> Text(
                    text = stringResource(R.string.steam_bind_qr_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SteamBindMethod.SECRET_ONLY -> {
                    Text(
                        text = stringResource(R.string.steam_bind_secret_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = accountName,
                        onValueChange = { accountName = it },
                        label = { Text(stringResource(R.string.steam_bind_account_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VetraSecurePasswordField(
                        state = sharedSecretState,
                        label = stringResource(R.string.steam_bind_shared_secret_label),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                    VetraSecurePasswordField(
                        state = identitySecretState,
                        label = stringResource(R.string.steam_bind_identity_secret_label),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                    OutlinedTextField(
                        value = steamIdInput,
                        onValueChange = { steamIdInput = it },
                        label = { Text(stringResource(R.string.steam_bind_steamid_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VetraSecurePasswordField(
                        state = revocationState,
                        label = stringResource(R.string.steam_bind_revocation_label),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                }
                SteamBindMethod.CREDENTIALS -> {
                    Text(
                        text = stringResource(R.string.steam_bind_credentials_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = accountName,
                        onValueChange = { accountName = it },
                        label = { Text(stringResource(R.string.steam_bind_account_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VetraSecurePasswordField(
                        state = passwordState,
                        label = stringResource(R.string.steam_bind_password_label),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                    VetraSecurePasswordField(
                        state = sharedSecretState,
                        label = stringResource(R.string.steam_bind_credentials_secret_label),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                    VetraSecurePasswordField(
                        state = refreshTokenState,
                        label = stringResource(R.string.steam_bind_credentials_refresh_label),
                        isScreenRecordingActive = isScreenRecordingActive,
                    )
                    OutlinedTextField(
                        value = steamIdInput,
                        onValueChange = { steamIdInput = it },
                        label = { Text(stringResource(R.string.steam_bind_steamid_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
