package dev.tedbin.vetra

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import androidx.core.app.AppComponentFactory
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.ScreenOffLockReceiver
import dev.tedbin.vetra.feature.autofill.VetraAutofillService
import dev.tedbin.vetra.feature.passkey.VetraCredentialProviderService
import dev.zacsweers.metro.createGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong

class VetraApplication : Application() {
    val appGraph: VetraAppGraph by lazy { createGraph<VetraAppGraph>() }
    val vaultController: VetraVaultController by lazy {
        VetraVaultController(
            appContext = applicationContext,
            vaultEngine = appGraph.vaultEngine,
            writeCoordinator = appGraph.writeCoordinator,
            sessionController = appGraph.sessionController,
            diagnosticLog = appGraph.diagnosticLog,
        )
    }

    private val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var backgroundAutoLockJob: Job? = null
    private val suppressNextBackgroundLockUntilMs = AtomicLong(0L)
    private var processScreenOffReceiver: ScreenOffLockReceiver? = null

    override fun onCreate() {
        super.onCreate()

        val unlockHandler: suspend (CharArray) -> Result<Unit> = { chars ->
            when (val outcome = vaultController.unlockWithPassword(chars, highMemoryAcknowledged = true)) {
                UnlockOutcome.Success -> Result.success(Unit)
                is UnlockOutcome.HighMemoryWarning -> Result.failure(IllegalStateException(outcome.reason))
                is UnlockOutcome.Failure -> Result.failure(IllegalStateException(outcome.message))
            }
        }
        val persistHandler: suspend () -> Unit = {
            vaultController.persistActiveVault().getOrThrow()
        }

        VetraAutofillService.sessionProvider = { appGraph.sessionController }
        VetraAutofillService.unlockWithPasswordProvider = unlockHandler
        VetraAutofillService.persistMutationProvider = persistHandler
        VetraAutofillService.hasBiometricSlotProvider = {
            vaultController.biometricKeyStore.hasSlot(vaultController.prefsStore.read().activeVaultId)
        }
        VetraAutofillService.biometricUnlockProvider = { hostActivity: FragmentActivity, onSuccess, onError ->
            val vaultId = vaultController.prefsStore.read().activeVaultId
            VetraBiometricHelper.authenticateForUnlock(
                activity = hostActivity,
                vaultId = vaultId,
                keyStore = vaultController.biometricKeyStore,
                onAuthenticatedCipher = { cipher ->
                    hostActivity.lifecycleScope.launch {
                        vaultController.unlockWithBiometricCipher(cipher)
                            .onSuccess { onSuccess() }
                            .onFailure { err -> onError(err.message ?: "Biometric unlock failed") }
                    }
                },
                onError = onError,
                onCancelled = { onError("") },
            )
        }

        VetraCredentialProviderService.sessionProvider = { appGraph.sessionController }
        VetraCredentialProviderService.unlockWithPasswordProvider = unlockHandler
        VetraCredentialProviderService.persistMutationProvider = persistHandler

        val receiver = ScreenOffLockReceiver(
            onScreenOffDrainAndLock = {
                lockVaultProcessWide("Process screen-off drain-and-lock")
            },
        )
        ScreenOffLockReceiver.register(this, receiver)
        processScreenOffReceiver = receiver
    }

    fun suppressNextBackgroundLockOnce(windowMs: Long = 10_000L) {
        suppressNextBackgroundLockUntilMs.set(SystemClock.elapsedRealtime() + windowMs)
    }

    fun clearBackgroundLockSuppression() {
        suppressNextBackgroundLockUntilMs.set(0L)
    }

    fun cancelBackgroundAutoLock() {
        suppressNextBackgroundLockUntilMs.set(0L)
        backgroundAutoLockJob?.cancel()
        backgroundAutoLockJob = null
    }

    fun scheduleBackgroundAutoLock(timeoutSec: Int) {
        val suppressedUntil = suppressNextBackgroundLockUntilMs.getAndSet(0L)
        val suppressed = suppressedUntil > SystemClock.elapsedRealtime()
        backgroundAutoLockJob?.cancel()
        val effectiveTimeoutSec = if (suppressed) maxOf(timeoutSec, 60) else timeoutSec
        if (effectiveTimeoutSec <= 0) {
            backgroundAutoLockJob = null
            lockVaultProcessWide("Background immediate auto-lock")
        } else {
            backgroundAutoLockJob = processScope.launch {
                delay(effectiveTimeoutSec * 1000L)
                lockVaultProcessWide("Background timeout auto-lock (${effectiveTimeoutSec}s)")
            }
        }
    }

    fun lockVaultProcessWide(reason: String) {
        backgroundAutoLockJob?.cancel()
        backgroundAutoLockJob = null
        appGraph.diagnosticLog.record(DiagnosticCategory.SECURITY, reason)
        runCatching {
            applicationContext.getSystemService(ClipboardManager::class.java)?.clearPrimaryClip()
        }
        VetraAttachmentProvider.revokeAllGrants(applicationContext)
        val detached = appGraph.sessionController.detachUiSessionImmediate()
        processScope.launch(Dispatchers.Default) {
            appGraph.sessionController.drainAndLock(detached, closeHandle = true)
        }
    }

    override fun onTerminate() {
        processScreenOffReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
            receiver.close()
        }
        processScreenOffReceiver = null
        processScope.cancel()
        super.onTerminate()
    }
}

class VetraAppComponentFactory : AppComponentFactory() {
    @Volatile
    private var vetraApp: VetraApplication? = null

    override fun instantiateApplicationCompat(cl: ClassLoader, className: String): Application {
        val app = super.instantiateApplicationCompat(cl, className)
        if (app is VetraApplication) {
            vetraApp = app
        }
        return app
    }

    override fun instantiateActivityCompat(
        cl: ClassLoader,
        className: String,
        intent: Intent?,
    ): Activity {
        val graph = vetraApp?.appGraph
        if (graph != null && className == MainActivity::class.java.name) {
            return graph.mainActivityProvider()
        }
        return super.instantiateActivityCompat(cl, className, intent)
    }
}
