package dev.tedbin.vetra.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import com.slack.circuit.overlay.ContentWithOverlays
import com.slack.circuit.overlay.LocalOverlayHost
import com.slack.circuit.overlay.Overlay
import com.slack.circuit.overlay.OverlayHost
import kotlinx.serialization.Serializable

const val VETRA_MIN_DOCK_TABS: Int = 2
const val VETRA_MAX_DOCK_TABS: Int = 6

/**
 * Top-level navigation tab enum retained for backward compatibility with `:app` tests.
 */
enum class VetraTopLevelTab(val rootRoute: VetraRoute) {
    VAULT(VaultListKey),
    AUTHENTICATOR(AuthenticatorKey),
    SECURITY(SecurityCenterKey),
    SETTINGS(SettingsKey),
}

val VETRA_DEFAULT_DOCK_ROUTES: List<VetraRoute> = listOf(
    VaultListKey,
    AuthenticatorKey,
    WalletCardsKey,
    SecureNotesKey,
    SettingsKey,
)

fun isValidDockDestinationCount(count: Int): Boolean = count in VETRA_MIN_DOCK_TABS..VETRA_MAX_DOCK_TABS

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
data object OnboardingKey : VetraRoute {
    override val requiresUnlockedVault: Boolean = false
}

@Serializable
data object VaultListKey : VetraRoute

@Serializable
data object WalletCardsKey : VetraRoute

@Serializable
data object SecureNotesKey : VetraRoute

@Serializable
data object AuthenticatorKey : VetraRoute

@Serializable
data object GeneratorKey : VetraRoute

@Serializable
data object SecurityCenterKey : VetraRoute

@Serializable
data object PasskeyManagerKey : VetraRoute

@Serializable
data class ScannerKey(val mode: String = "TOTP") : VetraRoute

@Serializable
data class EntryDetailKey(val entryUuid: String) : VetraRoute

@Serializable
data class EntryEditKey(
    val entryUuid: String? = null,
    val groupUuid: String? = null,
    val initialKindName: String? = null,
) : VetraRoute

@Serializable
data object SteamKey : VetraRoute

@Serializable
data object DedupKey : VetraRoute

@Serializable
data object SettingsKey : VetraRoute

@Serializable
data object RecycleBinKey : VetraRoute

@Serializable
data object AppearanceKey : VetraRoute

@Serializable
data object PermissionDiagnosticsKey : VetraRoute

@Serializable
data class WalRecoveryKey(val vaultId: String) : VetraRoute {
    override val requiresUnlockedVault: Boolean = false
}

fun VetraRoute.toTopLevelTabOrNull(): VetraTopLevelTab? = when (this) {
    VaultListKey, WalletCardsKey, SecureNotesKey -> VetraTopLevelTab.VAULT
    AuthenticatorKey, SteamKey -> VetraTopLevelTab.AUTHENTICATOR
    SecurityCenterKey, DedupKey, PasskeyManagerKey, GeneratorKey -> VetraTopLevelTab.SECURITY
    SettingsKey, RecycleBinKey, AppearanceKey, PermissionDiagnosticsKey -> VetraTopLevelTab.SETTINGS
    else -> null
}

fun VetraRoute.showsTopLevelChrome(): Boolean = when (this) {
    VaultListKey,
    AuthenticatorKey,
    WalletCardsKey,
    SecureNotesKey,
    SteamKey,
    GeneratorKey,
    SecurityCenterKey,
    SettingsKey,
    -> true
    else -> false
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

internal fun encodeVetraRoute(route: VetraRoute): String = when (route) {
    is UnlockKey -> "unlock:${route.pendingTargetUuid.orEmpty()}"
    OnboardingKey -> "onboarding"
    VaultListKey -> "vault_list"
    WalletCardsKey -> "wallet_cards"
    SecureNotesKey -> "secure_notes"
    AuthenticatorKey -> "authenticator"
    GeneratorKey -> "generator"
    SecurityCenterKey -> "security_center"
    PasskeyManagerKey -> "passkey_manager"
    is ScannerKey -> "scanner:${route.mode}"
    is EntryDetailKey -> "entry_detail:${route.entryUuid}"
    is EntryEditKey -> "entry_edit:${route.entryUuid.orEmpty()}|${route.groupUuid.orEmpty()}|${route.initialKindName.orEmpty()}"
    SteamKey -> "steam"
    DedupKey -> "dedup"
    SettingsKey -> "settings"
    RecycleBinKey -> "recycle_bin"
    AppearanceKey -> "appearance"
    PermissionDiagnosticsKey -> "permission_diagnostics"
    is WalRecoveryKey -> "wal_recovery:${route.vaultId}"
}

internal fun decodeVetraRoute(token: String): VetraRoute? = when {
    token == "onboarding" -> OnboardingKey
    token == "vault_list" -> VaultListKey
    token == "wallet_cards" -> WalletCardsKey
    token == "secure_notes" -> SecureNotesKey
    token == "authenticator" -> AuthenticatorKey
    token == "generator" -> GeneratorKey
    token == "security_center" -> SecurityCenterKey
    token == "passkey_manager" -> PasskeyManagerKey
    token.startsWith("scanner:") -> ScannerKey(token.removePrefix("scanner:").ifEmpty { "TOTP" })
    token == "steam" -> SteamKey
    token == "dedup" -> DedupKey
    token == "settings" -> SettingsKey
    token == "recycle_bin" -> RecycleBinKey
    token == "appearance" -> AppearanceKey
    token == "permission_diagnostics" -> PermissionDiagnosticsKey
    token.startsWith("unlock:") -> UnlockKey(token.removePrefix("unlock:").ifEmpty { null })
    token.startsWith("entry_detail:") -> {
        val uuid = token.removePrefix("entry_detail:")
        if (uuid.isNotEmpty()) EntryDetailKey(uuid) else null
    }
    token.startsWith("entry_edit:") -> {
        val parts = token.removePrefix("entry_edit:").split("|", limit = 3)
        EntryEditKey(
            entryUuid = parts.getOrNull(0)?.ifEmpty { null },
            groupUuid = parts.getOrNull(1)?.ifEmpty { null },
            initialKindName = parts.getOrNull(2)?.ifEmpty { null },
        )
    }
    token.startsWith("wal_recovery:") -> {
        val id = token.removePrefix("wal_recovery:")
        if (id.isNotEmpty()) WalRecoveryKey(id) else null
    }
    else -> null
}

/**
 * Process-death-safe Nav3 back stack persisted via `rememberSaveable` storing only opaque route
 * tokens (zero secrets) and immediately sanitized when restored while locked.
 */
@Composable
fun rememberSaveableVetraBackStack(
    initialRoute: VetraRoute = UnlockKey(),
): SnapshotStateList<VetraRoute> = rememberSaveable(
    saver = Saver<SnapshotStateList<VetraRoute>, ArrayList<String>>(
        save = { stack -> ArrayList(stack.map(::encodeVetraRoute)) },
        restore = { tokens ->
            val restored = tokens.mapNotNull(::decodeVetraRoute)
            mutableStateListOf<VetraRoute>().apply {
                if (restored.isEmpty()) add(initialRoute) else addAll(restored)
            }
        },
    ),
) {
    mutableStateListOf(initialRoute)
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
