package dev.tedbin.vetra.feature.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.tedbin.vetra.core.model.KdbxHeaderInfo
import dev.tedbin.vetra.core.model.KdfPreset
import dev.tedbin.vetra.core.model.VaultErrorCode
import dev.tedbin.vetra.core.model.VaultException
import dev.tedbin.vetra.core.session.VaultSessionController
import dev.tedbin.vetra.core.session.WriteCoordinator
import dev.tedbin.vetra.core.vaultapi.VaultEngine
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

data class VaultProbeState(
    val status: String = "Idle",
    val headerInfo: KdbxHeaderInfo? = null,
    val groupCount: Int = 0,
    val invalidCredentialsVerified: Boolean = false,
    val lockedVerified: Boolean = false,
    val errorCode: VaultErrorCode? = null,
)

sealed interface VaultProbeEvent {
    data class RunProbe(val stagingDir: File) : VaultProbeEvent
}

@Composable
fun VaultProbePresenter(
    engine: VaultEngine,
    writeCoordinator: WriteCoordinator,
    sessionController: VaultSessionController,
    events: Flow<VaultProbeEvent>,
    kdfDispatcher: CoroutineDispatcher = writeCoordinator.kdfDispatcher,
): VaultProbeState {
    var state by remember { mutableStateOf(VaultProbeState()) }

    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is VaultProbeEvent.RunProbe -> {
                    state = VaultProbeState(status = "Running FFI probe...")
                    state = executeFullStackProbe(
                        engine = engine,
                        writeCoordinator = writeCoordinator,
                        sessionController = sessionController,
                        stagingDir = event.stagingDir,
                        kdfDispatcher = kdfDispatcher,
                    )
                }
            }
        }
    }

    return state
}

private suspend fun executeFullStackProbe(
    engine: VaultEngine,
    writeCoordinator: WriteCoordinator,
    sessionController: VaultSessionController,
    stagingDir: File,
    kdfDispatcher: CoroutineDispatcher,
): VaultProbeState = writeCoordinator.withKdfLock {
    withContext(kdfDispatcher) {
        val probeFile = File(stagingDir, "m0_probe.kdbx")
        val password = "vetra-m0-probe-pass".encodeToByteArray()
        val wrongPassword = "wrong-m0-probe-pass".encodeToByteArray()
        var handle: VaultHandle? = null
        try {
            val token = engine.newCancelToken()
            token.use { cancelToken ->
                handle = engine.createEmptyKdbxToPath(
                    outputCiphertextPath = probeFile.absolutePath,
                    vaultName = "Vetra M0 Probe",
                    passwordUtf8 = password,
                    cancelToken = cancelToken,
                    kdfPreset = KdfPreset.Argon2idBalanced,
                )
                val activeGraph = sessionController.attachUnlocked(requireNotNull(handle))
                val groups = activeGraph.vaultHandle.listGroups()
                val header = engine.inspectKdbxHeader(probeFile.absolutePath)

                // Verify FFI VetraError::InvalidCredentials survives R8 Full Mode
                val wrongPassVerified = try {
                    engine.openKdbxFromPath(
                        ciphertextKdbxPath = probeFile.absolutePath,
                        passwordUtf8 = wrongPassword,
                        cancelToken = cancelToken,
                    ).use { false }
                } catch (e: VaultException) {
                    e.code == VaultErrorCode.InvalidCredentials
                }

                // Drain & lock via VaultSessionController, then verify VetraError::VaultLocked
                val detached = sessionController.detachUiSessionImmediate()
                sessionController.drainAndLock(detached)
                val lockedErrorVerified = try {
                    activeGraph.vaultHandle.listGroups()
                    false
                } catch (e: VaultException) {
                    e.code == VaultErrorCode.VaultLocked
                }

                val locked = activeGraph.vaultHandle.isLocked() && lockedErrorVerified
                VaultProbeState(
                    status = if (wrongPassVerified && locked) {
                        "M0 FFI Probe Passed"
                    } else {
                        "Probe verification incomplete"
                    },
                    headerInfo = header,
                    groupCount = groups.size,
                    invalidCredentialsVerified = wrongPassVerified,
                    lockedVerified = locked,
                )
            }
        } catch (e: VaultException) {
            VaultProbeState(
                status = "Probe failed: ${e.code}",
                errorCode = e.code,
            )
        } finally {
            password.fill(0)
            wrongPassword.fill(0)
            val remainingHandle = sessionController.detachUiSessionImmediate()
            if (remainingHandle != null) {
                remainingHandle.lock()
                if (remainingHandle !== handle) {
                    remainingHandle.close()
                }
            }
            handle?.close()
            probeFile.delete()
        }
    }
}
