package dev.tedbin.vetra.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavKey
import com.slack.circuit.overlay.ContentWithOverlays
import com.slack.circuit.overlay.LocalOverlayHost
import com.slack.circuit.overlay.Overlay
import com.slack.circuit.overlay.OverlayHost
import kotlinx.serialization.Serializable

@Serializable
sealed interface VetraRoute : NavKey

@Serializable
data class UnlockKey(val pendingTargetUuid: String? = null) : VetraRoute

@Serializable
data object VaultListKey : VetraRoute

@Serializable
data class EntryDetailKey(val entryUuid: String) : VetraRoute

/**
 * Thin overlay host wrapper preventing feature modules from coupling directly to circuit-overlay.
 */
@Composable
fun VetraOverlayHost(content: @Composable () -> Unit) {
    ContentWithOverlays(content = content)
}

interface VetraOverlay<Result : Any> {
    @Composable
    fun Content(finish: (Result) -> Unit)
}

@Stable
interface VetraOverlayDispatcher {
    suspend fun <R : Any> show(overlay: VetraOverlay<R>): R
}

@Composable
fun rememberVetraOverlayDispatcher(): VetraOverlayDispatcher {
    val host: OverlayHost = LocalOverlayHost.current
    return remember(host) {
        object : VetraOverlayDispatcher {
            override suspend fun <R : Any> show(overlay: VetraOverlay<R>): R =
                host.show(
                    Overlay { navigator ->
                        overlay.Content(finish = { result -> navigator.finish(result) })
                    },
                )
        }
    }
}
