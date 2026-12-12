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

/**
 * Type-safe Nav3 routes for Vetra.
 *
 * Security invariant: routes NEVER carry plaintext passwords, secrets, or entry drafts so
 * Process Death SavedState restoration can never leak sensitive values into Bundles.
 */
@Serializable
sealed interface VetraRoute : NavKey {
    val requiresUnlockedVault: Boolean
        get() = true
}

@Serializable
data class UnlockKey(val pendingTargetUuid: String? = null) : VetraRoute {
    override val requiresUnlockedVault: Boolean = false
}

@Serializable
data object VaultListKey : VetraRoute

@Serializable
data class EntryDetailKey(val entryUuid: String) : VetraRoute

@Serializable
data class EntryEditKey(val entryUuid: String? = null, val groupUuid: String? = null) : VetraRoute

@Serializable
data object SteamKey : VetraRoute

@Serializable
data object DedupKey : VetraRoute

@Serializable
data object SettingsKey : VetraRoute

@Serializable
data class WalRecoveryKey(val vaultId: String) : VetraRoute {
    override val requiresUnlockedVault: Boolean = false
}

/**
 * Enforces Process Death & lock-state route interception:
 * If the vault is currently locked and the restored/current Nav3 back stack contains any
 * route that requires an unlocked vault, collapses the stack to a single [UnlockKey]
 * carrying at most a safe opaque `pendingTargetUuid` (never plaintext drafts).
 */
fun sanitizeBackStackForLockState(
    backStack: MutableList<VetraRoute>,
    isVaultUnlocked: Boolean,
) {
    if (isVaultUnlocked) return
    val top = backStack.lastOrNull()
    if (top != null && !top.requiresUnlockedVault && backStack.size == 1) {
        return
    }
    val safeTargetUuid = (top as? EntryDetailKey)?.entryUuid
        ?: (top as? UnlockKey)?.pendingTargetUuid
    backStack.clear()
    backStack.add(UnlockKey(pendingTargetUuid = safeTargetUuid))
}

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
