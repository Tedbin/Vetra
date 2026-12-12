package dev.tedbin.vetra

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.ScreenRecordingGuard
import dev.tedbin.vetra.core.session.SensitiveClipboardManager
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.VetraSecurityPreferences
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays

@Inject
class MainActivity(
    private val sessionController: VaultSessionController,
    private val diagnosticLog: SanitizedDiagnosticLog,
) : FragmentActivity() {

    private lateinit var vetraApp: VetraApplication
    private lateinit var controller: VetraVaultController
    private lateinit var clipboardManager: SensitiveClipboardManager
    private lateinit var screenRecordingGuard: ScreenRecordingGuard

    private val prefsState = mutableStateOf(VetraSecurityPreferences())
    private val isUnlockingState = mutableStateOf(false)
    private val unlockErrorState = mutableStateOf<String?>(null)
    private val selectedKeyfileNameState = mutableStateOf<String?>(null)
    private val settingsStatusState = mutableStateOf<String?>(null)
    private val settingsErrorState = mutableStateOf<String?>(null)
    private val pendingEncryptedMaFileNameState = mutableStateOf<String?>(null)
    private val steamReloadNonce = mutableIntStateOf(0)
    private val attachmentReloadNonce = mutableIntStateOf(0)
    private val biometricRefreshNonce = mutableIntStateOf(0)

    private var selectedKeyfileBytes: ByteArray? = null
    private var pendingEncryptedMaFileBytes: ByteArray? = null
    private var pendingAttachmentEntryUuid: String? = null
    private var pendingExportMaFileEntryUuid: String? = null
    private var highMemoryAcknowledged: Boolean = false

    private val pickExternalKdbxLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            isUnlockingState.value = true
            unlockErrorState.value = null
            controller.bindExternalSafVault(uri)
                .onSuccess { name ->
                    prefsState.value = controller.prefsStore.read()
                    highMemoryAcknowledged = false
                    clearSelectedKeyfile()
                    settingsStatusState.value = "Switched to $name"
                }
                .onFailure { err ->
                    unlockErrorState.value = err.message ?: "Failed to bind .kdbx file"
                }
            isUnlockingState.value = false
        }
    }

    private val pickKeyfileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val bytes = readUriBytesCapped(uri, 1024 * 1024)
                val name = if (bytes != null) controller.queryDisplayName(uri) else null
                bytes to name
            }
            val (bytes, name) = loaded
            if (bytes != null) {
                clearSelectedKeyfile()
                selectedKeyfileBytes = bytes
                selectedKeyfileNameState.value = controller.sanitizeDisplayName(name, fallback = "keyfile")
            } else {
                unlockErrorState.value = "Unable to read keyfile (max 1 MiB)"
            }
        }
    }

    private val pickAttachmentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val entryUuid = pendingAttachmentEntryUuid
        pendingAttachmentEntryUuid = null
        if (uri == null || entryUuid == null) return@registerForActivityResult
        lifecycleScope.launch {
            controller.addAttachmentFromUri(entryUuid, uri)
                .onSuccess { attachmentReloadNonce.intValue += 1 }
                .onFailure { err -> settingsErrorState.value = err.message }
        }
    }

    private val pickMaFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val bytes = readUriBytesCapped(uri, 512 * 1024)
                val name = if (bytes != null) controller.queryDisplayName(uri) else null
                bytes to name
            }
            val bytes = loaded.first ?: return@launch
            val displayName = controller.sanitizeDisplayName(loaded.second, fallback = "account.maFile")
            controller.importSteamMaFile(bytes, passphraseChars = null, zeroizePayloadOnReturn = false)
                .onSuccess {
                    Arrays.fill(bytes, 0.toByte())
                    steamReloadNonce.intValue += 1
                }
                .onFailure {
                    pendingEncryptedMaFileBytes?.fill(0)
                    pendingEncryptedMaFileBytes = bytes
                    pendingEncryptedMaFileNameState.value = displayName
                }
        }
    }

    private val exportStandardKdbxLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            controller.exportStandardKdbxToUri(uri)
                .onSuccess { settingsStatusState.value = "Exported standard KDBX 4.1 successfully" }
                .onFailure { err -> settingsErrorState.value = err.message ?: "Export failed" }
        }
    }

    private val exportLocalSnapshotLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            controller.exportLocalSnapshotToUri(uri)
                .onSuccess { settingsStatusState.value = "Exported local ciphertext snapshot" }
                .onFailure { err -> settingsErrorState.value = err.message ?: "Snapshot export failed" }
        }
    }

    private val exportMaFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val entryUuid = pendingExportMaFileEntryUuid
        pendingExportMaFileEntryUuid = null
        if (uri == null || entryUuid == null) return@registerForActivityResult
        lifecycleScope.launch {
            controller.exportSteamMaFileToUri(entryUuid, uri)
                .onSuccess { settingsStatusState.value = "Exported Steam .maFile" }
                .onFailure { err -> settingsErrorState.value = err.message ?: "Export .maFile failed" }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        vetraApp = application as VetraApplication
        controller = vetraApp.vaultController
        prefsState.value = controller.prefsStore.read()
        clipboardManager = SensitiveClipboardManager(applicationContext)
        screenRecordingGuard = ScreenRecordingGuard(windowManager, mainExecutor)
        diagnosticLog.record(DiagnosticCategory.LIFECYCLE, "MainActivity created")

        setContent {
            val isScreenRecording by screenRecordingGuard.isScreenRecording.collectAsState()
            VetraTheme {
                VetraNavHost(
                    controller = controller,
                    sessionController = sessionController,
                    diagnosticLog = diagnosticLog,
                    prefs = prefsState.value,
                    isScreenRecordingActive = isScreenRecording,
                    selectedKeyfileName = selectedKeyfileNameState.value,
                    pendingEncryptedMaFileName = pendingEncryptedMaFileNameState.value,
                    steamReloadNonce = steamReloadNonce.intValue,
                    attachmentReloadNonce = attachmentReloadNonce.intValue,
                    biometricRefreshNonce = biometricRefreshNonce.intValue,
                    settingsStatusMessage = settingsStatusState.value,
                    settingsErrorMessage = settingsErrorState.value,
                    isUnlocking = isUnlockingState.value,
                    unlockError = unlockErrorState.value,
                    onUnlockWithPassword = { chars -> handleUnlockWithPassword(chars) },
                    onUnlockWithBiometric = { handleUnlockWithBiometric() },
                    onCreateNewVault = { name, chars, preset ->
                        lifecycleScope.launch {
                            isUnlockingState.value = true
                            unlockErrorState.value = null
                            controller.createNewVault(name, chars, selectedKeyfileBytes, preset)
                                .onSuccess {
                                    prefsState.value = controller.prefsStore.read()
                                    clearSelectedKeyfile()
                                }
                                .onFailure { err -> unlockErrorState.value = err.message ?: "Create failed" }
                            isUnlockingState.value = false
                        }
                    },
                    onPickKeyfile = {
                        vetraApp.suppressNextBackgroundLockOnce()
                        pickKeyfileLauncher.launch(arrayOf("*/*"))
                    },
                    onClearKeyfile = { clearSelectedKeyfile() },
                    onPickExternalKdbx = {
                        vetraApp.suppressNextBackgroundLockOnce()
                        pickExternalKdbxLauncher.launch(arrayOf("*/*"))
                    },
                    onLockVault = { vetraApp.lockVaultProcessWide("User locked vault") },
                    onCopySensitive = { label, secret ->
                        clipboardManager.copySensitive(
                            label = label,
                            secret = secret,
                            overrideDelayMs = prefsState.value.clipboardClearDelaySec * 1000L,
                        )
                    },
                    onEnrollBiometric = { handleEnrollBiometric() },
                    onDisableBiometric = {
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) {
                                controller.biometricKeyStore.clearSlot(prefsState.value.activeVaultId)
                            }
                            biometricRefreshNonce.intValue += 1
                            settingsStatusState.value = "Biometric unlock disabled"
                            settingsErrorState.value = null
                        }
                    },
                    onRekeyMasterPassword = { newChars, preset ->
                        lifecycleScope.launch {
                            settingsStatusState.value = null
                            settingsErrorState.value = null
                            val keyfileCopy = selectedKeyfileBytes?.copyOf()
                            controller.rekeyMasterPassword(newChars, keyfileCopy, preset)
                                .onSuccess {
                                    clearSelectedKeyfile()
                                    biometricRefreshNonce.intValue += 1
                                    settingsStatusState.value = "Master key updated (re-enroll biometric if needed)"
                                }
                                .onFailure { err -> settingsErrorState.value = err.message ?: "Rekey failed" }
                        }
                    },
                    onClipboardDelayChanged = { sec ->
                        controller.prefsStore.updateClipboardClearDelaySec(sec)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onAutoLockTimeoutChanged = { sec ->
                        controller.prefsStore.updateAutoLockBackgroundTimeoutSec(sec)
                        prefsState.value = controller.prefsStore.read()
                    },
                    onOpenAutofillSettings = { openSystemAutofillSettings() },
                    onOpenCredentialProviderSettings = { openSystemCredentialProviderSettings() },
                    onExportStandardKdbx = {
                        vetraApp.suppressNextBackgroundLockOnce()
                        exportStandardKdbxLauncher.launch("vetra-export.kdbx")
                    },
                    onExportLocalSnapshot = {
                        vetraApp.suppressNextBackgroundLockOnce()
                        exportLocalSnapshotLauncher.launch("vetra-snapshot.kdbx")
                    },
                    onAddAttachment = { uuid ->
                        pendingAttachmentEntryUuid = uuid
                        vetraApp.suppressNextBackgroundLockOnce()
                        pickAttachmentLauncher.launch(arrayOf("*/*"))
                    },
                    onPreviewAttachment = { uuid, name ->
                        lifecycleScope.launch {
                            controller.issueAttachmentPreviewIntent(uuid, name)
                                .onSuccess { viewIntent ->
                                    vetraApp.suppressNextBackgroundLockOnce()
                                    runCatching { startActivity(viewIntent) }
                                }
                        }
                    },
                    onImportSteamMaFile = {
                        vetraApp.suppressNextBackgroundLockOnce()
                        pickMaFileLauncher.launch(arrayOf("*/*"))
                    },
                    onExportSteamMaFile = { uuid ->
                        pendingExportMaFileEntryUuid = uuid
                        vetraApp.suppressNextBackgroundLockOnce()
                        exportMaFileLauncher.launch("steam-guard.maFile")
                    },
                    onSubmitMaFilePassphrase = { passChars ->
                        val payload = pendingEncryptedMaFileBytes
                        pendingEncryptedMaFileBytes = null
                        pendingEncryptedMaFileNameState.value = null
                        if (payload == null) {
                            Arrays.fill(passChars, '\u0000')
                        } else {
                            lifecycleScope.launch {
                                try {
                                    controller.importSteamMaFile(payload, passChars, zeroizePayloadOnReturn = true)
                                        .onSuccess { steamReloadNonce.intValue += 1 }
                                        .onFailure { err -> settingsErrorState.value = err.message }
                                } finally {
                                    Arrays.fill(payload, 0.toByte())
                                }
                            }
                        }
                    },
                    onDismissMaFilePassphrase = {
                        pendingEncryptedMaFileBytes?.fill(0)
                        pendingEncryptedMaFileBytes = null
                        pendingEncryptedMaFileNameState.value = null
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vetraApp.cancelBackgroundAutoLock()
        screenRecordingGuard.start()
    }

    override fun onStop() {
        screenRecordingGuard.stop()
        if (!isChangingConfigurations) {
            vetraApp.scheduleBackgroundAutoLock(prefsState.value.autoLockBackgroundTimeoutSec)
        }
        super.onStop()
    }

    override fun onDestroy() {
        clearSelectedKeyfile()
        pendingEncryptedMaFileBytes?.fill(0)
        pendingEncryptedMaFileBytes = null
        clipboardManager.close()
        super.onDestroy()
    }

    private fun handleUnlockWithPassword(chars: CharArray) {
        lifecycleScope.launch {
            isUnlockingState.value = true
            unlockErrorState.value = null
            when (val outcome = controller.unlockWithPassword(chars, selectedKeyfileBytes, highMemoryAcknowledged)) {
                UnlockOutcome.Success -> {
                    highMemoryAcknowledged = false
                    clearSelectedKeyfile()
                }
                is UnlockOutcome.HighMemoryWarning -> {
                    highMemoryAcknowledged = true
                    unlockErrorState.value = "${outcome.reason}. Tap Unlock again to proceed."
                }
                is UnlockOutcome.Failure -> unlockErrorState.value = outcome.message
            }
            isUnlockingState.value = false
        }
    }

    private fun handleUnlockWithBiometric() {
        VetraBiometricHelper.authenticateForUnlock(
            activity = this,
            vaultId = prefsState.value.activeVaultId,
            keyStore = controller.biometricKeyStore,
            onAuthenticatedCipher = { cipher ->
                lifecycleScope.launch {
                    isUnlockingState.value = true
                    unlockErrorState.value = null
                    controller.unlockWithBiometricCipher(cipher)
                        .onFailure { err -> unlockErrorState.value = err.message ?: "Biometric unlock failed" }
                    isUnlockingState.value = false
                }
            },
            onError = { msg -> unlockErrorState.value = msg },
        )
    }

    private fun handleEnrollBiometric() {
        val handle = sessionController.session.value?.vaultHandle ?: return
        VetraBiometricHelper.enrollBiometric(
            activity = this,
            vaultId = prefsState.value.activeVaultId,
            keyStore = controller.biometricKeyStore,
            handle = handle,
            onSuccess = { tier ->
                biometricRefreshNonce.intValue += 1
                settingsStatusState.value = "Biometric enrolled (${tier.name})"
                settingsErrorState.value = null
            },
            onError = { msg ->
                settingsErrorState.value = msg
                settingsStatusState.value = null
            },
        )
    }

    private fun clearSelectedKeyfile() {
        selectedKeyfileBytes?.fill(0)
        selectedKeyfileBytes = null
        selectedKeyfileNameState.value = null
    }

    private fun openSystemAutofillSettings() {
        val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }

    private fun openSystemCredentialProviderSettings() {
        val intent = Intent(Settings.ACTION_CREDENTIAL_PROVIDER).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }

    private fun readUriBytesCapped(uri: Uri, maxBytes: Int): ByteArray? = runCatching {
        contentResolver.openInputStream(uri)?.use { stream ->
            val buf = stream.readNBytes(maxBytes + 1)
            if (buf.size > maxBytes) null else buf
        }
    }.getOrNull()
}
