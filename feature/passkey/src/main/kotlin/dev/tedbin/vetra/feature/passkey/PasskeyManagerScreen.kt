package dev.tedbin.vetra.feature.passkey

import android.nfc.NfcAdapter
import android.nfc.tech.IsoDep
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.session.toZeroizableCharArray
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.passkeyhardware.HardwareTransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays

private enum class PasskeyManagerTab { VAULT_PASSKEYS, HARDWARE_KEYS }

/**
 * Unified Passkey Manager distinguishing Vault Passkeys (`KPEX_PASSKEY_*`, FIDO CXF/CXP)
 * from USB-C/NFC CTAP2 Physical Hardware Security Keys.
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
    onNfcTagDiscovered: (IsoDep) -> Unit = {},
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
    isScreenRecordingActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(PasskeyManagerTab.VAULT_PASSKEYS) }
    var passkeys by remember(handle) { mutableStateOf<List<PasskeyMatch>>(emptyList()) }
    var reloadTick by remember(handle) { mutableIntStateOf(0) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<PasskeyMatch?>(null) }
    var showCxfDialog by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    val cxfPassphraseState = remember { TextFieldState() }
    val isReadOnly = remember(handle) { runCatching { handle.isReadOnlyLegacyKdbx3() }.getOrDefault(false) }
    val deletedLabel = stringResource(R.string.passkey_manager_deleted)
    val cxfPassRequiredMsg = stringResource(R.string.passkey_cxf_passphrase_required)

    DisposableEffect(Unit) {
        onDispose { cxfPassphraseState.clearText() }
    }

    val isNfcListening = activeTab == PasskeyManagerTab.HARDWARE_KEYS &&
        hardwareKeyState.isScanning &&
        hardwareKeyState.activeTransport == HardwareTransportType.NFC
    DisposableEffect(context, isNfcListening) {
        val activity = context.findHostActivity()
        val adapter = activity?.let { NfcAdapter.getDefaultAdapter(it) }
        if (isNfcListening && activity != null && adapter != null && adapter.isEnabled) {
            val flags = NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            adapter.enableReaderMode(
                activity,
                { tag -> IsoDep.get(tag)?.let(onNfcTagDiscovered) },
                flags,
                null,
            )
        }
        onDispose {
            if (activity != null && adapter != null) {
                runCatching { adapter.disableReaderMode(activity) }
            }
        }
    }

    val cxfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val passChars = cxfPassphraseState.text.toZeroizableCharArray()
        if (passChars.isEmpty()) {
            errorMsg = cxfPassRequiredMsg
            return@rememberLauncherForActivityResult
        }
        isBusy = true
        scope.launch {
            try {
                val encrypted = withContext(Dispatchers.IO) {
                    CxfCredentialExchangeManager.exportVaultToEncryptedCxfBytes(handle, passChars)
                }
                withContext(Dispatchers.IO) {
                    val out = runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                        ?: context.contentResolver.openOutputStream(uri)
                        ?: error("Unable to open CXF export destination")
                    out.use { it.write(encrypted) }
                }
                statusMsg = context.getString(R.string.passkey_cxf_export_success, encrypted.size)
                errorMsg = null
                showCxfDialog = false
            } catch (e: Exception) {
                errorMsg = e.message
            } finally {
                Arrays.fill(passChars, '\u0000')
                cxfPassphraseState.clearText()
                isBusy = false
            }
        }
    }

    val cxfImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val passChars = cxfPassphraseState.text.toZeroizableCharArray()
        if (passChars.isEmpty()) {
            errorMsg = cxfPassRequiredMsg
            return@rememberLauncherForActivityResult
        }
        isBusy = true
        scope.launch {
            try {
                val payload = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { readBoundedCxfBytes(it) }
                        ?: error("Unable to read CXF file")
                }
                val summary = withContext(Dispatchers.IO) {
                    CxfCredentialExchangeManager.importEncryptedCxfBytesIntoVault(handle, payload, passChars)
                }
                if (summary.importedPasskeys > 0 || summary.importedPasswords > 0) {
                    persistMutation()
                    reloadTick += 1
                }
                statusMsg = context.getString(
                    R.string.passkey_cxf_import_success,
                    summary.importedPasskeys,
                    summary.importedPasswords,
                    summary.skippedDuplicates,
                )
                errorMsg = null
                showCxfDialog = false
            } catch (e: Exception) {
                errorMsg = e.message
            } finally {
                Arrays.fill(passChars, '\u0000')
                cxfPassphraseState.clearText()
                isBusy = false
            }
        }
    }

    LaunchedEffect(handle, reloadTick) {
        if (handle.isLocked()) {
            passkeys = emptyList()
            return@LaunchedEffect
        }
        runCatching {
            passkeys = withContext(Dispatchers.IO) { handle.listAllPasskeys() }
        }.onFailure { err -> errorMsg = err.message }
    }

    val glassState = rememberVetraGlassState()
    val vaultListState = rememberLazyListState()
    val hwListState = rememberLazyListState()
    val density = LocalDensity.current
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topBarHeightDp = if (topBarHeightPx > 0) {
        with(density) { topBarHeightPx.toDp() }
    } else {
        statusBarTop + VetraTopBarTokens.ContentHeight
    }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = maxOf(LocalVetraBottomDockClearance.current, navBarBottom) + 16.dp
    val listContentPadding = PaddingValues(
        start = VetraM3eTokens.ListHorizontalPadding,
        end = VetraM3eTokens.ListHorizontalPadding,
        top = topBarHeightDp + 12.dp,
        bottom = listBottomPadding,
    )

    Box(modifier = modifier.fillMaxSize()) {
        if (activeTab == PasskeyManagerTab.HARDWARE_KEYS) {
            LazyColumn(
                state = hwListState,
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState),
                contentPadding = listContentPadding,
                verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
            ) {
                if (isScreenRecordingActive) {
                    item(key = "screen_recording_banner") {
                        VetraScreenRecordingBanner(
                            visible = true,
                            message = stringResource(R.string.hw_key_pin_screen_recording_notice),
                        )
                    }
                }
                item(key = "tab_selector") {
                    PasskeyTabRow(
                        activeTab = activeTab,
                        onSelectTab = { activeTab = it },
                    )
                }
                statusMsg?.let { msg ->
                    item(key = "status_msg") {
                        Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                errorMsg?.let { msg ->
                    item(key = "error_msg") {
                        Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item(key = "hardware_key_section") {
                    HardwareKeyManagementSection(
                        state = hardwareKeyState,
                        isScreenRecordingActive = isScreenRecordingActive,
                        onScanHardwareKey = onScanHardwareKey,
                        onSetPin = onSetHardwarePin,
                        onChangePin = onChangeHardwarePin,
                        onRefreshResidentCredentials = onRefreshResidentCredentials,
                    )
                }
            }
        } else {
            LazyColumn(
                state = vaultListState,
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState),
                contentPadding = listContentPadding,
                verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
            ) {
                if (isScreenRecordingActive) {
                    item(key = "screen_recording_banner") {
                        VetraScreenRecordingBanner(
                            visible = true,
                            message = stringResource(R.string.hw_key_pin_screen_recording_notice),
                        )
                    }
                }
                item(key = "tab_selector") {
                    PasskeyTabRow(
                        activeTab = activeTab,
                        onSelectTab = { activeTab = it },
                    )
                }
                statusMsg?.let { msg ->
                    item(key = "status_msg") {
                        Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                errorMsg?.let { msg ->
                    item(key = "error_msg") {
                        Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item(key = "cxf_summary_card") {
                    VetraConnectedCard(
                        position = ConnectedCardPosition.Single,
                        contentPadding = PaddingValues(
                            horizontal = VetraSpacing.CardPaddingHorizontal,
                            vertical = 10.dp,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VetraStatusPill(text = stringResource(R.string.passkey_manager_count, passkeys.size))
                            FilledTonalButton(
                                enabled = !isBusy,
                                onClick = { showCxfDialog = true },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.passkey_cxf_button))
                            }
                        }
                    }
                }

                if (passkeys.isEmpty()) {
                    item(key = "empty_passkeys") {
                        VetraConnectedCard(
                            position = ConnectedCardPosition.Single,
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                VetraEmptyIllustration(
                                    kind = VetraEmptyIllustrationKind.EMPTY_VAULT,
                                    size = 84.dp,
                                )
                                Text(
                                    text = stringResource(R.string.passkey_manager_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = passkeys,
                        key = { "${it.entryUuid}:${it.credentialIdB64Url}" },
                    ) { item ->
                        VaultPasskeyCard(
                            item = item,
                            index = 0,
                            totalCount = 1,
                            isReadOnly = isReadOnly,
                            isBusy = isBusy,
                            onOpenEntry = { onOpenEntry(item.entryUuid) },
                            onRequestDelete = { pendingDelete = item },
                        )
                    }
                }
            }
        }

        VetraSimpleGlassTopBar(
            glassState = glassState,
            title = stringResource(R.string.passkey_manager_title),
            scrolled = if (activeTab == PasskeyManagerTab.HARDWARE_KEYS) {
                hwListState.canScrollBackward
            } else {
                vaultListState.canScrollBackward
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { topBarHeightPx = it.height },
            navigationIcon = {
                FilledTonalIconButton(onClick = onBackClick, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = VetraIcons.Back,
                        contentDescription = stringResource(R.string.passkey_manager_back),
                        modifier = Modifier.size(VetraIconSize.Action),
                    )
                }
            },
        )
    }

    if (showCxfDialog) {
        CxfExchangeDialog(
            passphraseState = cxfPassphraseState,
            isReadOnly = isReadOnly,
            isBusy = isBusy,
            isScreenRecordingActive = isScreenRecordingActive,
            onExportClick = {
                if (cxfPassphraseState.text.isEmpty()) {
                    errorMsg = cxfPassRequiredMsg
                    return@CxfExchangeDialog
                }
                onBeforeLaunchExternalPicker()
                runCatching { cxfExportLauncher.launch("vetra_exchange.cxf.json") }
                    .onFailure { err ->
                        onExternalPickerLaunchFailed()
                        errorMsg = err.message
                    }
            },
            onImportClick = {
                if (cxfPassphraseState.text.isEmpty()) {
                    errorMsg = cxfPassRequiredMsg
                    return@CxfExchangeDialog
                }
                onBeforeLaunchExternalPicker()
                runCatching { cxfImportLauncher.launch(arrayOf("application/json", "*/*")) }
                    .onFailure { err ->
                        onExternalPickerLaunchFailed()
                        errorMsg = err.message
                    }
            },
            onDismiss = {
                if (!isBusy) {
                    cxfPassphraseState.clearText()
                    showCxfDialog = false
                }
            },
        )
    }

    pendingDelete?.let { target ->
        VetraDialog(
            onDismissRequest = { if (!isBusy) pendingDelete = null },
            title = stringResource(R.string.passkey_manager_delete_title),
            icon = VetraActionIcons.Delete,
            isDestructive = true,
            confirmButton = {
                Button(
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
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
                    Text(stringResource(R.string.passkey_manager_confirm_delete))
                }
            },
            dismissButton = {
                TextButton(enabled = !isBusy, onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.passkey_manager_cancel))
                }
            },
        ) {
            Text(stringResource(R.string.passkey_manager_delete_body, target.rpId, target.userName.ifBlank { target.entryTitle }))
        }
    }
}

@Composable
private fun PasskeyTabRow(
    activeTab: PasskeyManagerTab,
    onSelectTab: (PasskeyManagerTab) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = activeTab == PasskeyManagerTab.VAULT_PASSKEYS,
            onClick = { onSelectTab(PasskeyManagerTab.VAULT_PASSKEYS) },
            label = { Text(stringResource(R.string.passkey_tab_vault)) },
            modifier = Modifier.heightIn(min = 48.dp),
        )
        FilterChip(
            selected = activeTab == PasskeyManagerTab.HARDWARE_KEYS,
            onClick = { onSelectTab(PasskeyManagerTab.HARDWARE_KEYS) },
            label = { Text(stringResource(R.string.passkey_tab_hardware)) },
            modifier = Modifier.heightIn(min = 48.dp),
        )
    }
}
