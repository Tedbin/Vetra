package dev.tedbin.vetra

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.os.PersistableBundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.navigation.WalRecoveryKey
import dev.tedbin.vetra.core.navigation.sanitizeBackStackForLockState
import dev.tedbin.vetra.core.session.BiometricCompositeKeyStore
import dev.tedbin.vetra.core.session.ScreenOffLockReceiver
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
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
) : ComponentActivity() {

    private var screenOffReceiver: ScreenOffLockReceiver? = null
    private lateinit var biometricKeyStore: BiometricCompositeKeyStore

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS

        biometricKeyStore = BiometricCompositeKeyStore(filesDir)
        val stagingDir = File(filesDir, "kdbx_staging").apply { mkdirs() }
        val defaultVaultFile = File(stagingDir, "default.kdbx")

        val receiver = ScreenOffLockReceiver(
            onScreenOffDrainAndLock = {
                VetraAttachmentProvider.revokeAllGrants(applicationContext)
                val detached = sessionController.detachUiSessionImmediate()
                sessionController.drainAndLock(detached, closeHandle = true)
            },
        )
        ScreenOffLockReceiver.register(this, receiver)
        screenOffReceiver = receiver

        setContent {
            VetraTheme {
                VetraMainApp(
                    vaultEngine = vaultEngine,
                    writeCoordinator = writeCoordinator,
                    sessionController = sessionController,
                    defaultVaultFile = defaultVaultFile,
                    hasBiometricSlot = biometricKeyStore.hasSlot(DEFAULT_VAULT_ID),
                    onLockVault = {
                        VetraAttachmentProvider.revokeAllGrants(applicationContext)
                        val detached = sessionController.detachUiSessionImmediate()
                        lifecycleScope.launch(Dispatchers.Default) {
                            sessionController.drainAndLock(detached, closeHandle = true)
                        }
                    },
                    onCopySensitive = { label, secret ->
                        val cm = getSystemService(ClipboardManager::class.java)
                        if (cm != null) {
                            val clip = ClipData.newPlainText(label, secret).apply {
                                description.extras = PersistableBundle().apply {
                                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                                }
                            }
                            cm.setPrimaryClip(clip)
                        }
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        screenOffReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        screenOffReceiver = null
        super.onDestroy()
    }

    companion object {
        private const val DEFAULT_VAULT_ID = "default"
    }
}

@Composable
private fun VetraMainApp(
    vaultEngine: VaultEngine,
    writeCoordinator: WriteCoordinator,
    sessionController: VaultSessionController,
    defaultVaultFile: File,
    hasBiometricSlot: Boolean,
    onLockVault: () -> Unit,
    onCopySensitive: (label: String, secret: String) -> Unit,
) {
    val activeSession by sessionController.session.collectAsState()
    val unlockedHandle: VaultHandle? = activeSession?.vaultHandle
    val isUnlocked = unlockedHandle != null && !unlockedHandle.isLocked()

    val backStack = remember { mutableStateListOf<VetraRoute>(UnlockKey()) }
    val glassState = rememberVetraGlassState()
    val scope = rememberCoroutineScope()
    var isUnlocking by remember { mutableStateOf(false) }
    var unlockError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isUnlocked) {
        sanitizeBackStackForLockState(backStack, isVaultUnlocked = isUnlocked)
        if (isUnlocked && backStack.lastOrNull() is UnlockKey) {
            val targetUuid = (backStack.lastOrNull() as? UnlockKey)?.pendingTargetUuid
            backStack.clear()
            backStack.add(VaultListKey)
            if (targetUuid != null) {
                backStack.add(EntryDetailKey(targetUuid))
            }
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
                    onBack = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    },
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
                                            sessionController.attachUnlocked(handle)
                                        } catch (t: Throwable) {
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
                                onPickVaultFile = {
                                    unlockError = "SAF vault picker ready"
                                },
                                onCreateNewVault = {
                                    unlockError = "Enter a master password to create a new KDBX 4.1 vault"
                                },
                            )
                        }

                        entry<VaultListKey> {
                            val handle = unlockedHandle
                            if (handle == null) {
                                Text("Vault locked", modifier = Modifier.padding(16.dp))
                            } else {
                                val events = remember(handle) {
                                    MutableSharedFlow<VaultListEvent>(extraBufferCapacity = 16)
                                }
                                val listState = VaultListPresenter(handle = handle, events = events)
                                VaultListScreen(
                                    state = listState,
                                    onEvent = { event -> events.tryEmit(event) },
                                    onEntryClick = { uuid -> backStack.add(EntryDetailKey(uuid)) },
                                    onCreateEntryClick = {
                                        val groupUuid = listState.selectedGroupUuid
                                            ?: listState.groups.firstOrNull()?.uuid
                                            ?: ""
                                        backStack.add(EntryEditKey(entryUuid = null, groupUuid = groupUuid))
                                    },
                                    onLockClick = onLockVault,
                                    onOpenSettingsClick = { backStack.add(SettingsKey) },
                                )
                            }
                        }

                        entry<EntryDetailKey> { key ->
                            val handle = unlockedHandle
                            if (handle == null) {
                                Text("Vault locked", modifier = Modifier.padding(16.dp))
                            } else {
                                val events = remember(handle, key.entryUuid) {
                                    MutableSharedFlow<EntryDetailEvent>(extraBufferCapacity = 16)
                                }
                                val detailState = EntryDetailPresenter(
                                    entryUuid = key.entryUuid,
                                    handle = handle,
                                    events = events,
                                )
                                LaunchedEffect(detailState.isDeleted) {
                                    if (detailState.isDeleted && backStack.size > 1) {
                                        backStack.removeAt(backStack.lastIndex)
                                    }
                                }
                                EntryDetailScreen(
                                    state = detailState,
                                    isScreenRecordingActive = false,
                                    onEvent = { event -> events.tryEmit(event) },
                                    onEditClick = { uuid ->
                                        val grp = detailState.detail?.summary?.groupUuid
                                        backStack.add(EntryEditKey(entryUuid = uuid, groupUuid = grp))
                                    },
                                    onCopySensitive = onCopySensitive,
                                    onPreviewAttachment = { _, _ -> },
                                    onBackClick = {
                                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                                    },
                                )
                            }
                        }

                        entry<EntryEditKey> { key ->
                            val handle = unlockedHandle
                            if (handle == null) {
                                Text("Vault locked", modifier = Modifier.padding(16.dp))
                            } else {
                                val events = remember(handle, key.entryUuid) {
                                    MutableSharedFlow<EntryEditEvent>(extraBufferCapacity = 16)
                                }
                                val editState = EntryEditPresenter(handle = handle, events = events)
                                val existing: EntryDetail? = remember(handle, key.entryUuid) {
                                    key.entryUuid?.let { runCatching { handle.getEntryDetail(it) }.getOrNull() }
                                }
                                LaunchedEffect(editState.savedEntryUuid) {
                                    if (editState.savedEntryUuid != null && backStack.size > 1) {
                                        backStack.removeAt(backStack.lastIndex)
                                    }
                                }
                                EntryEditScreen(
                                    existingEntryUuid = key.entryUuid,
                                    defaultGroupUuid = key.groupUuid ?: existing?.summary?.groupUuid ?: "",
                                    initialTitle = existing?.summary?.title ?: "",
                                    initialUsername = existing?.username ?: "",
                                    initialUrl = existing?.summary?.urls?.firstOrNull() ?: "",
                                    initialNotes = existing?.notes ?: "",
                                    state = editState,
                                    onEvent = { event -> events.tryEmit(event) },
                                    onCancelClick = {
                                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                                    },
                                )
                            }
                        }

                        entry<SteamKey> { Text("Steam Guard", modifier = Modifier.padding(16.dp)) }
                        entry<DedupKey> { Text("Deduplication", modifier = Modifier.padding(16.dp)) }
                        entry<SettingsKey> { Text("Settings", modifier = Modifier.padding(16.dp)) }
                        entry<WalRecoveryKey> { Text("WAL Recovery", modifier = Modifier.padding(16.dp)) }
                    },
                )
            }
        }
    }
}
