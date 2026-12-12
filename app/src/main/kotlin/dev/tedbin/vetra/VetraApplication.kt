package dev.tedbin.vetra

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.core.app.AppComponentFactory
import dev.tedbin.vetra.feature.autofill.VetraAutofillService
import dev.tedbin.vetra.feature.passkey.VetraCredentialProviderService
import dev.zacsweers.metro.createGraph

class VetraApplication : Application() {
    val appGraph: VetraAppGraph by lazy { createGraph<VetraAppGraph>() }

    override fun onCreate() {
        super.onCreate()
        VetraAutofillService.sessionProvider = { appGraph.sessionController }
        VetraCredentialProviderService.sessionProvider = { appGraph.sessionController }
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
