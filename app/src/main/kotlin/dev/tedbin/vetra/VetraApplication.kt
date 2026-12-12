package dev.tedbin.vetra

import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import androidx.core.app.AppComponentFactory
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.core.session.ScreenOffLockReceiver
import dev.tedbin.vetra.feature.autofill.VetraAutofillService
import dev.tedbin.vetra.feature.passkey.VetraCredentialProviderService
import dev.zacsweers.metro.createGraph

class VetraApplication : Application() {
    val appGraph: VetraAppGraph by lazy { createGraph<VetraAppGraph>() }
    private var processScreenOffReceiver: ScreenOffLockReceiver? = null

    override fun onCreate() {
        super.onCreate()
        VetraAutofillService.sessionProvider = { appGraph.sessionController }
        VetraCredentialProviderService.sessionProvider = { appGraph.sessionController }

        val receiver = ScreenOffLockReceiver(
            onScreenOffDrainAndLock = {
                appGraph.diagnosticLog.record(DiagnosticCategory.SECURITY, "Process screen-off drain-and-lock")
                runCatching {
                    applicationContext.getSystemService(ClipboardManager::class.java)?.clearPrimaryClip()
                }
                VetraAttachmentProvider.revokeAllGrants(applicationContext)
                val detached = appGraph.sessionController.detachUiSessionImmediate()
                appGraph.sessionController.drainAndLock(detached, closeHandle = true)
            },
        )
        ScreenOffLockReceiver.register(this, receiver)
        processScreenOffReceiver = receiver
    }

    override fun onTerminate() {
        processScreenOffReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
            receiver.close()
        }
        processScreenOffReceiver = null
        super.onTerminate()
    }
}

class VetraAppComponentFactory : AppComponentFactory() {
    @Volatile
    private var vetraApp: VetraApplication? = null

    override fun instantiateApplicationCompat(cl: ClassLoader, className: String): Application {
        val app = super.instantiateApplicationCompat(cl, className)
        if (app is VetraApplication) {
            // Defer appGraph initialization until after Application.attachBaseContext() / onCreate().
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
