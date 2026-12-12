package dev.tedbin.vetra

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassBackground
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.navigation.DedupKey
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.EntryEditKey
import dev.tedbin.vetra.core.navigation.SettingsKey
import dev.tedbin.vetra.core.navigation.SteamKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraOverlayHost
import dev.tedbin.vetra.core.navigation.WalRecoveryKey
import dev.tedbin.vetra.core.navigation.rememberSaveableVetraBackStack
import dev.tedbin.vetra.core.navigation.sanitizeBackStackForLockState
import dev.tedbin.vetra.core.session.BiometricCompositeKeyStore
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.HardwareKeystoreTier
import dev.tedbin.vetra.core.session.KdfMemoryGuard
import dev.tedbin.vetra.core.session.KdfMemoryPreflightResult
import dev.tedbin.vetra.core.session.SanitizedDiagnosticLog
import dev.tedbin.vetra.core.session.ScreenRecordingGuard
import dev.tedbin.vetra.core.session.SensitiveClipboardManager
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.dedup.DedupEvent
import dev.tedbin.vetra.feature.dedup.DedupPresenter
import dev.tedbin.vetra.feature.dedup.DedupScreen
import dev.tedbin.vetra.feature.settings.SettingsScreen
import dev.tedbin.vetra.feature.settings.SettingsUiState
import dev.tedbin.vetra.feature.settings.WalRecoveryScreen
import dev.tedbin.vetra.feature.settings.WalRecoveryUiState
import dev.tedbin.vetra.feature.steam.SteamGuardEvent
import dev.tedbin.vetra.feature.steam.SteamGuardPresenter
import dev.tedbin.vetra.feature.steam.SteamGuardScreen
import dev.tedbin.vetra.feature.vault.EntryDetailEvent
import dev.tedbin.vetra.feature.vault.EntryDetailPresenter
import dev.tedbin.vetra.feature.vault.EntryDetailScreen
import dev.tedbin.vetra.feature.vault.EntryEditEvent
import dev.tedbin.vetra.feature.vault.EntryEditPresenter
import dev.tedbin.vetra.feature.vault.EntryEditScreen
import dev.tedbin.vetra.feature.vault.VaultListEvent
import dev.tedbin.vetra.feature.vault.VaultListPresenter
import dev.tedbin.vetra.feature.vault.VaultListScreen
import dev.tedbin.vetra.feature.vault.VaultUnlockScreen
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Arrays

@Inject
class MainActivity(
    private val vaultEngine: VaultEngine,
    private val writeCoordinator: WriteCoordinator,
    private val sessionController: VaultSessionController,
    private val diagnosticLog: SanitizedDiagnosticLog,
) : ComponentActivity() {

    private lateinit var biometricKeyStore: BiometricCompositeKeyStore
    private lateinit var clipboardManager: SensitiveClipboardManager
    private lateinit var screenRecordingGuard: ScreenRecordingGuard

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        biometricKeyStore = BiometricCompositeKeyStore(filesDir)
        clipboardManager = SensitiveClipboardManager(applicationContext)
        screenRecordingGuard = ScreenRecordingGuard(windowManager, mainExecutor)
        diagnosticLog.record(DiagnosticCategory.LIFECYCLE, "MainActivity created")

        val vaultsDir = File(filesDir, "vaults").apply { mkdirs() }
        val defaultVaultFile = File(vaultsDir, "default.kdbx")

        setContent {
            val isScreenRecording by screenRecordingGuard.isScreenRecording.collectAsState()
            VetraTheme {
                VetraMainApp(
                    appContext = applicationContext,
                    vaultEngine = vaultEngine,
                    writeCoordinator = writeCoordinator,
                    sessionController = sessionController,
                    defaultVaultFile = defaultVaultFile,
                    hasBiometricSlot = biometricKeyStore.hasSlot(DEFAULT_VAULT_ID),
                    hardwareTier = biometricKeyStore.hardwareTier(DEFAULT_VAULT_ID),
                    isScreenRecordingActive = isScreenRecording,
                    diagnosticLog = diagnosticLog,
                    onLockVault = {
                        diagnosticLog.record(DiagnosticCategory.SECURITY, "User locked vault")
                        clipboardManager.clearNow()
                        VetraAttachmentProvider.revokeAllGrants(applicationContext)
                        val detached = sessionController.detachUiSessionImmediate()
                        lifecycleScope.launch(Dispatchers.Default) {
                            sessionController.drainAndLock(detached, closeHandle = true)
                        }
                    },
                    onCopySensitive = { label, secret ->
                        clipboardManager.copySensitive(label, secret)
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        screenRecordingGuard.start()
    }

    override fun onStop() {
        screenRecordingGuard.stop()
        super.onStop()
    }

    override fun onDestroy() {
        clipboardManager.close()
        super.onDestroy()
    }

    companion object {
        private const val DEFAULT_VAULT_ID = "default"
    }
}

@Composable
private fun VetraMainApp(
    appContext: Context,
    vaultEngine: VaultEngine,
    writeCoordinator: WriteCoordinator,
    sessionController: VaultSessionController,
    defaultVaultFile: File,
    hasBiometricSlot: Boolean,
    hardwareTier: HardwareKeystoreTier,
    isScreenRecordingActive: Boolean,
    diagnosticLog: SanitizedDiagnosticLog,
    onLockVault: () -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
) {
    val activeSession by sessionController.session.collectAsState()
    val unlockedHandle: VaultHandle? = activeSession?.vaultHandle
    val isUnlocked = unlockedHandle != null && !unlockedHandle.isLocked()

    val backStack = rememberSaveableVetraBackStack(UnlockKey())
    val glassState = rememberVetraGlassState()
    val scope = rememberCoroutineScope()
    var isUnlocking by remember { mutableStateOf(false) }
    var unlockError by remember { mutableStateOf<String?>(null) }
    var highMemoryAcknowledged by remember { mutableStateOf(false) }
    var diagRefreshTick by remember { mutableStateOf(0) }

    val persistMutation: suspend () -> Unit = remember(unlockedHandle, defaultVaultFile) {
        {
            val active = unlockedHandle
            if (active != null && !active.isLocked()) {
                withContext(Dispatchers.IO) {
                    writeCoordinator.withLocalWriteLock {
                        val tmpFile = File(defaultVaultFile.parentFile, "${defaultVaultFile.name}.tmp")
                        vaultEngine.newCancelToken().use { token -> active.encodeKdbxToPath(tmpFile.absolutePath, token) }
                        if (!tmpFile.renameTo(defaultVaultFile)) {
                            tmpFile.copyTo(defaultVaultFile, overwrite = true)
                            tmpFile.delete()
                        }
                    }
                }
                diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Vault persisted via write-through")
            }
        }
    }

    LaunchedEffect(isUnlocked) {
        sanitizeBackStackForLockState(backStack, isVaultUnlocked = isUnlocked)
        if (isUnlocked && backStack.lastOrNull() is UnlockKey) {
            val targetUuid = (backStack.lastOrNull() as? UnlockKey)?.pendingTargetUuid
            backStack.clear()
            backStack.add(VaultListKey)
            if (targetUuid != null) backStack.add(EntryDetailKey(targetUuid))
        }
    }

    VetraOverlayHost {
        Scaffold { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassBackground(glassState)
                    .padding(innerPadding),
            ) {
                NavDisplay(
                    backStack = backStack,
                    onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                    entryProvider = entryProvider {
                        entry<UnlockKey> {
                            VaultUnlockScreen(
                                glassState = glassState,
                                isUnlocking = isUnlocking,
                                errorMessage = unlockError,
                                hasBiometricSlot = hasBiometricSlot,
                                onUnlockWithPassword = { chars ->
                                    scope.launch {
                                        isUnlocking = true
                                        unlockError = null
                                        val pwBytes = chars.concatToString().encodeToByteArray()
                                        try {
                                            if (defaultVaultFile.exists() && !highMemoryAcknowledged) {
                                                val header = withContext(Dispatchers.IO) {
                                                    vaultEngine.inspectKdbxHeader(defaultVaultFile.absolutePath)
                                                }
                                                val preflight = KdfMemoryGuard.evaluateForContext(appContext, header)
                                                if (preflight is KdfMemoryPreflightResult.HighMemoryWarning) {
                                                    highMemoryAcknowledged = true
                                                    diagnosticLog.record(DiagnosticCategory.KDF, preflight.reason)
                                                    unlockError = "${preflight.reason}. Tap Unlock again to proceed."
                                                    return@launch
                                                }
                                            }
                                            val handle = withContext(writeCoordinator.kdfDispatcher) {
                                                writeCoordinator.withKdfLock {
                                                    vaultEngine.newCancelToken().use { token ->
                                                        if (!defaultVaultFile.exists()) {
                                                            vaultEngine.createEmptyKdbxToPath(
                                                                outputCiphertextPath = defaultVaultFile.absolutePath,
                                                                vaultName = "Vetra",
                                                                passwordUtf8 = pwBytes,
                                                                cancelToken = token,
                                                                kdfPreset = KdfPreset.Argon2idBalanced,
                                                            )
                                                        } else {
                                                            vaultEngine.openKdbxFromPath(
                                                                ciphertextKdbxPath = defaultVaultFile.absolutePath,
                                                                passwordUtf8 = pwBytes,
                                                                cancelToken = token,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            highMemoryAcknowledged = false
                                            diagnosticLog.record(DiagnosticCategory.KDF, "Vault unlocked")
                                            sessionController.attachUnlocked(handle)
                                        } catch (t: Throwable) {
                                            diagnosticLog.record(DiagnosticCategory.KDF, "Unlock failed")
                                            unlockError = t.message ?: "Unlock failed"
                                        } finally {
                                            Arrays.fill(chars, '\u0000')
                                            Arrays.fill(pwBytes, 0.toByte())
                                            isUnlocking = false
                                        }
                                    }
                                },
                                onUnlockWithBiometric = {
                                    unlockError = "Biometric prompt requires enrolled hardware slot"
                                },
                                onPickVaultFile = { unlockError = "SAF vault picker ready" },
                                onCreateNewVault = { unlockError = "Enter a master password to create a new KDBX 4.1 vault" },
                            )
                        }

                        entry<VaultListKey> {
                            val handle = unlockedHandle ?: return@entry
                            val events = remember(handle) { MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 16) }
                            val listState = VaultListPresenter(handle = handle, events = events)
                            VaultListScreen(
                                state = listState,
                                onEvent = { events.tryEmit(it) },
                                onEntryClick = { backStack.add(EntryDetailKey(it)) },
                                onCreateEntryClick = {
                                    val grp = listState.selectedGroupUuid ?: listState.groups.firstOrNull()?.uuid ?: ""
                                    backStack.add(EntryEditKey(entryUuid = null, groupUuid = grp))
                                },
                                onLockClick = onLockVault,
                                onOpenSettingsClick = { backStack.add(SettingsKey) },
                            )
                        }

                        entry<EntryDetailKey> { key ->
                            val handle = unlockedHandle ?: return@entry
                            val events = remember(handle, key.entryUuid) { MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 16) }
                            val detailState = EntryDetailPresenter(key.entryUuid, handle, events, onPersistMutation = persistMutation)
                            LaunchedEffect(detailState.isDeleted) {
                                if (detailState.isDeleted && backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                            }
                            EntryDetailScreen(
                                state = detailState,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onEvent = { events.tryEmit(it) },
                                onEditClick = { uuid ->
                                    backStack.add(EntryEditKey(uuid, detailState.detail?.summary?.groupUuid))
                                },
                                onCopySensitive = onCopySensitive,
                                onPreviewAttachment = { _, _ -> },
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<EntryEditKey> { key ->
                            val handle = unlockedHandle ?: return@entry
                            val events = remember(handle, key.entryUuid) { MutableSharedFlow<EntryEditEvent>(extraBufferCapacity = 16) }
                            val editState = EntryEditPresenter(handle = handle, events = events, onPersistMutation = persistMutation)
                            var existing by remember(handle, key.entryUuid) { mutableStateOf<EntryDetail?>(null) }
                            LaunchedEffect(handle, key.entryUuid) {
                                existing = key.entryUuid?.let { uuid ->
                                    withContext(Dispatchers.IO) { runCatching { handle.getEntryDetail(uuid) }.getOrNull() }
                                }
                            }
                            LaunchedEffect(editState.savedEntryUuid) {
                                if (editState.savedEntryUuid != null && backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                            }
                            EntryEditScreen(
                                existingEntryUuid = key.entryUuid,
                                defaultGroupUuid = key.groupUuid ?: existing?.summary?.groupUuid ?: "",
                                existingDetail = existing,
                                state = editState,
                                onEvent = { events.tryEmit(it) },
                                onCancelClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<SteamKey> {
                            val handle = unlockedHandle ?: return@entry
                            val events = remember(handle) { MutableSharedFlow<SteamGuardEvent>(extraBufferCapacity = 16) }
                            val steamState = SteamGuardPresenter(handle = handle, events = events)
                            SteamGuardScreen(
                                state = steamState,
                                isScreenRecordingActive = isScreenRecordingActive,
                                onEvent = { events.tryEmit(it) },
                                onCopyCode = { code -> onCopySensitive("Steam Guard", code) },
                                onImportMaFileClick = { diagnosticLog.record(DiagnosticCategory.STEAM, "Import .maFile requested") },
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<DedupKey> {
                            val handle = unlockedHandle ?: return@entry
                            val events = remember(handle) { MutableSharedFlow<DedupEvent>(extraBufferCapacity = 16) }
                            val dedupState = DedupPresenter(handle = handle, events = events, onPersistMutation = persistMutation)
                            DedupScreen(
                                state = dedupState,
                                onEvent = { events.tryEmit(it) },
                                onOpenEntry = { uuid -> backStack.add(EntryDetailKey(uuid)) },
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<SettingsKey> {
                            val preview = remember(diagRefreshTick) { diagnosticLog.exportText() }
                            SettingsScreen(
                                state = SettingsUiState(
                                    hardwareKeystoreTier = hardwareTier,
                                    isScreenRecordingActive = isScreenRecordingActive,
                                    diagnosticSizeBytes = diagnosticLog.currentSizeBytes(),
                                    diagnosticPreviewText = preview,
                                ),
                                onOpenSteamGuard = { backStack.add(SteamKey) },
                                onOpenDedup = { backStack.add(DedupKey) },
                                onOpenWalRecovery = { backStack.add(WalRecoveryKey("default")) },
                                onExportStandardKdbx = { diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Standard KDBX export triggered") },
                                onClearDiagnosticLog = {
                                    diagnosticLog.clear()
                                    diagRefreshTick += 1
                                },
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }

                        entry<WalRecoveryKey> { key ->
                            WalRecoveryScreen(
                                state = WalRecoveryUiState(
                                    vaultId = key.vaultId,
                                    syncStatus = null,
                                    localSnapshotExists = defaultVaultFile.exists(),
                                ),
                                onRetrySafSync = { diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Manual SAF sync retry requested") },
                                onOpenEmergencySnapshotReadOnly = { backStack.add(UnlockKey()) },
                                onExportLocalSnapshot = { diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Emergency local snapshot export requested") },
                                onBackClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                            )
                        }
                    },
                )
            }
        }
    }
}
