package dev.tedbin.vetra.core.session

import dev.tedbin.vetra.core.storagesaf.SafSyncRuntime
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

abstract class AppScope private constructor()
abstract class VaultSessionScope private constructor()

/**
 * Unlocked session subgraph created on vault unlock and dropped immediately on lock.
 */
@GraphExtension(VaultSessionScope::class)
interface UnlockedVaultGraph {
    val vaultHandle: VaultHandle

    @GraphExtension.Factory
    interface Factory {
        fun create(@Provides vaultHandle: VaultHandle): UnlockedVaultGraph
    }
}

/**
 * Dual-mutex write coordinator scoped to AppScope (Blueprint Section 4.2):
 * - localWriteMutex: fast local KDBX snapshot + WAL update (never touches remote SAF)
 * - safSyncMutex: process-wide [SafSyncRuntime] lock shared with background `SafSyncWorker`
 * - kdfMutex: serializes heavy Argon2id KDF operations
 *
 * Strict global lock acquisition order (deadlock-free):
 * `safSyncMutex -> localWriteMutex -> kdfMutex`.
 */
@SingleIn(AppScope::class)
@Inject
class WriteCoordinator {
    private val localWriteMutex = Mutex()
    private val kdfMutex = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    val kdfDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    suspend fun <T> withLocalWriteLock(block: suspend () -> T): T =
        localWriteMutex.withLock { block() }

    suspend fun <T> withSafSyncLock(block: suspend () -> T): T =
        SafSyncRuntime.withSafSyncLock { block() }

    suspend fun <T> withKdfLock(block: suspend () -> T): T =
        kdfMutex.withLock { block() }

    /**
     * Awaits in-flight local write drain with a bounded timeout before locking native heap.
     */
    suspend fun awaitLocalWritesDrained(timeoutMs: Long = 5_000L): Boolean =
        withTimeoutOrNull(timeoutMs) {
            localWriteMutex.withLock { true }
        } ?: false
}

@SingleIn(AppScope::class)
@Inject
class VaultSessionController(
    private val unlockedGraphFactory: UnlockedVaultGraph.Factory,
    private val writeCoordinator: WriteCoordinator,
) {
    private val _session = MutableStateFlow<UnlockedVaultGraph?>(null)
    val session: StateFlow<UnlockedVaultGraph?> = _session.asStateFlow()

    /**
     * Attaches a newly unlocked session graph; atomically locks any previously active handle
     * so no native session is ever leaked.
     */
    fun attachUnlocked(handle: VaultHandle): UnlockedVaultGraph {
        val graph = unlockedGraphFactory.create(handle)
        val displaced = _session.getAndUpdate { graph }
        if (displaced != null && displaced.vaultHandle !== handle) {
            displaced.vaultHandle.lock()
            displaced.vaultHandle.close()
        }
        return graph
    }

    /**
     * Synchronous UI-thread wipe: drops UI reference immediately, then returns the handle
     * for background drain + native zeroing without blocking the main thread.
     */
    fun detachUiSessionImmediate(): VaultHandle? {
        val previous = _session.getAndUpdate { null }
        return previous?.vaultHandle
    }

    /**
     * Drains in-flight local writes with a bounded timeout and unconditionally locks the
     * native handle inside NonCancellable so coroutine cancellation cannot leak unlocked memory.
     */
    suspend fun drainAndLock(
        handle: VaultHandle?,
        timeoutMs: Long = 5_000L,
        closeHandle: Boolean = false,
    ) {
        if (handle == null) return
        try {
            writeCoordinator.awaitLocalWritesDrained(timeoutMs)
        } finally {
            withContext(NonCancellable) {
                handle.lock()
                if (closeHandle) {
                    handle.close()
                }
            }
        }
    }
}
