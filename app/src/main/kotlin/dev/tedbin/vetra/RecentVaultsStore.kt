package dev.tedbin.vetra

import android.content.Context
import dev.tedbin.vetra.core.session.DiagnosticCategory
import dev.tedbin.vetra.feature.settings.SettingsRecentVaultItem
import dev.tedbin.vetra.feature.vault.RecentVaultItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Non-secret metadata for a recently opened `.kdbx` vault.
 * Security invariant: NEVER stores passwords, keyfile bytes, or composite keys.
 */
data class PersistedRecentVault(
    val vaultId: String,
    val displayName: String,
    val safUri: String?,
    val lastOpenedEpochMs: Long,
) {
    fun sourceSummary(): String = safUri?.takeIf { it.isNotBlank() } ?: "Local app vault"

    fun toUnlockRecentVaultItem(): RecentVaultItem = RecentVaultItem(
        vaultId = vaultId,
        displayName = displayName,
        sourceSummary = sourceSummary(),
        isSafBacked = !safUri.isNullOrBlank(),
        lastOpenedEpochMs = lastOpenedEpochMs,
    )

    fun toSettingsRecentVaultItem(): SettingsRecentVaultItem = SettingsRecentVaultItem(
        vaultId = vaultId,
        displayName = displayName,
        sourceSummary = sourceSummary(),
        isSafBacked = !safUri.isNullOrBlank(),
        lastOpenedEpochMs = lastOpenedEpochMs,
    )
}

internal object RecentVaultCodec {
    private const val MAX_ITEMS = 8

    fun normalize(items: List<PersistedRecentVault>, maxItems: Int = MAX_ITEMS): List<PersistedRecentVault> =
        items
            .filter { it.vaultId.isNotBlank() && it.displayName.isNotBlank() }
            .groupBy { it.vaultId }
            .values
            .map { group -> group.maxBy { it.lastOpenedEpochMs } }
            .sortedByDescending { it.lastOpenedEpochMs }
            .take(maxItems)

    fun encode(items: List<PersistedRecentVault>): String =
        normalize(items).joinToString("\n") { item ->
            listOf(
                escape(item.vaultId),
                escape(item.displayName),
                escape(item.safUri.orEmpty()),
                item.lastOpenedEpochMs.toString(),
            ).joinToString("|")
        }

    fun decode(raw: String?): List<PersistedRecentVault> {
        if (raw.isNullOrBlank()) return emptyList()
        val parsed = raw.lineSequence().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 4) return@mapNotNull null
            val vaultId = unescape(parts[0])
            val displayName = unescape(parts[1])
            val safUri = unescape(parts[2]).takeIf { it.isNotBlank() }
            val ts = parts[3].toLongOrNull() ?: 0L
            if (vaultId.isBlank() || displayName.isBlank()) null
            else PersistedRecentVault(vaultId, displayName, safUri, ts)
        }.toList()
        return normalize(parsed)
    }

    private fun escape(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun unescape(value: String): String =
        runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
}

class RecentVaultsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _recentVaults = MutableStateFlow(RecentVaultCodec.decode(prefs.getString(KEY_RECENT, null)))
    val recentVaults: StateFlow<List<PersistedRecentVault>> = _recentVaults.asStateFlow()

    fun read(): List<PersistedRecentVault> = _recentVaults.value

    fun record(
        vaultId: String,
        displayName: String,
        safUri: String?,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        if (vaultId.isBlank()) return
        val updated = RecentVaultCodec.normalize(
            _recentVaults.value + PersistedRecentVault(
                vaultId = vaultId,
                displayName = displayName.ifBlank { "$vaultId.kdbx" },
                safUri = safUri?.takeIf { it.isNotBlank() },
                lastOpenedEpochMs = nowEpochMs,
            ),
        )
        prefs.edit().putString(KEY_RECENT, RecentVaultCodec.encode(updated)).apply()
        _recentVaults.value = updated
    }

    fun findById(vaultId: String): PersistedRecentVault? =
        _recentVaults.value.firstOrNull { it.vaultId == vaultId }

    private companion object {
        const val PREFS_NAME = "vetra_recent_vaults"
        const val KEY_RECENT = "recent_vaults_v1"
    }
}

fun VetraVaultController.recordActiveVaultInRecent() {
    val prefs = prefsStore.read()
    recentVaultsStore.record(
        vaultId = prefs.activeVaultId,
        displayName = prefs.boundVaultDisplayName,
        safUri = prefs.boundSafUri,
    )
}

suspend fun VetraVaultController.switchToRecentVault(targetVaultId: String): Result<PersistedRecentVault> {
    val target = recentVaultsStore.findById(targetVaultId)
        ?: return Result.failure(IllegalArgumentException("Recent vault not found"))
    if (switchingVaultTargetName.value != null) {
        return Result.failure(IllegalStateException("Vault switch already in progress"))
    }
    _switchingVaultTargetName.value = target.displayName
    return try {
        val detached = sessionController.detachUiSessionImmediate()
        sessionController.drainAndLock(detached, closeHandle = true)
        prefsStore.bindVault(
            vaultId = target.vaultId,
            safUri = target.safUri,
            displayName = target.displayName,
        )
        syncCoordinator.clearConflictBanner()
        recentVaultsStore.record(
            vaultId = target.vaultId,
            displayName = target.displayName,
            safUri = target.safUri,
        )
        diagnosticLog.record(DiagnosticCategory.SAF_WAL, "Switched active vault to ${target.displayName}")
        Result.success(target)
    } catch (t: Throwable) {
        Result.failure(t)
    } finally {
        _switchingVaultTargetName.value = null
    }
}
