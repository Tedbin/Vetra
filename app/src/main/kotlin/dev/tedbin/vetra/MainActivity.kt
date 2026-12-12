package dev.tedbin.vetra

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraTheme
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassBackground
import dev.tedbin.vetra.core.navigation.EntryDetailKey
import dev.tedbin.vetra.core.navigation.UnlockKey
import dev.tedbin.vetra.core.navigation.VaultListKey
import dev.tedbin.vetra.core.navigation.VetraOverlay
import dev.tedbin.vetra.core.navigation.VetraOverlayHost
import dev.tedbin.vetra.core.navigation.VetraRoute
import dev.tedbin.vetra.core.navigation.rememberVetraOverlayDispatcher
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.feature.vault.VaultProbeEvent
import dev.tedbin.vetra.feature.vault.VaultProbePresenter
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import java.io.File

@Inject
class MainActivity(
    private val vaultEngine: VaultEngine,
    private val writeCoordinator: WriteCoordinator,
    private val sessionController: VaultSessionController,
) : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val stagingDir = File(filesDir, "kdbx_staging").apply { mkdirs() }
        setContent {
            VetraTheme {
                VetraM0ProbeApp(
                    vaultEngine = vaultEngine,
                    writeCoordinator = writeCoordinator,
                    sessionController = sessionController,
                    stagingDir = stagingDir,
                )
            }
        }
    }
}

private object ProbeConfirmOverlay : VetraOverlay<Boolean> {
    @Composable
    override fun Content(finish: (Boolean) -> Unit) {
        AlertDialog(
            onDismissRequest = { finish(false) },
            title = { Text("Circuit Overlay Probe") },
            text = { Text("Confirm M0 overlay host dispatch under R8 Full Mode.") },
            confirmButton = {
                TextButton(onClick = { finish(true) }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { finish(false) }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun VetraM0ProbeApp(
    vaultEngine: VaultEngine,
    writeCoordinator: WriteCoordinator,
    sessionController: VaultSessionController,
    stagingDir: File,
) {
    val backStack = remember { mutableStateListOf<VetraRoute>(UnlockKey()) }
    val events = remember { MutableSharedFlow<VaultProbeEvent>(extraBufferCapacity = 4) }
    val probeState = VaultProbePresenter(
        engine = vaultEngine,
        writeCoordinator = writeCoordinator,
        sessionController = sessionController,
        events = events,
    )
    val scope = rememberCoroutineScope()
    val hazeState = rememberVetraGlassState()
    var overlayResult by remember { mutableStateOf<Boolean?>(null) }

    VetraOverlayHost {
        val overlayDispatcher = rememberVetraOverlayDispatcher()
        Scaffold { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassBackground(hazeState)
                    .padding(innerPadding),
            ) {
                NavDisplay(
                    backStack = backStack,
                    onBack = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    },
                    entryProvider = entryProvider {
                        entry<UnlockKey> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("Vetra M0 Probe", style = MaterialTheme.typography.headlineSmall)
                                VetraGlassCard(glassState = hazeState, glassEnabled = true) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Status: ${probeState.status}")
                                        probeState.headerInfo?.let { header ->
                                            Text("KDBX ${header.formatMajor}.${header.formatMinor} | Argon2 ${header.kdfMemoryBytes / (1024 * 1024)} MiB")
                                        }
                                        Text(
                                            "Groups: ${probeState.groupCount} | BadPass: ${probeState.invalidCredentialsVerified} | Locked: ${probeState.lockedVerified}",
                                        )
                                        overlayResult?.let { confirmed ->
                                            Text("Overlay result: $confirmed")
                                        }
                                    }
                                }
                                VetraSecurePasswordField(state = rememberTextFieldState())
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                events.emit(VaultProbeEvent.RunProbe(stagingDir))
                                            }
                                        },
                                    ) {
                                        Text("Run Rust UniFFI Probe")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                overlayResult = overlayDispatcher.show(ProbeConfirmOverlay)
                                            }
                                        },
                                    ) {
                                        Text("Test Overlay")
                                    }
                                }
                            }
                        }
                        entry<VaultListKey> {
                            Text("Vault List")
                        }
                        entry<EntryDetailKey> { key ->
                            Text("Entry ${key.entryUuid}")
                        }
                    },
                )
            }
        }
    }
}
