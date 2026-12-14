package dev.tedbin.vetra.core.storagesaf

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Atomic file-backed implementation of [SafStorageEngine] (Blueprint Section 4.2).
 *
 * - Process-wide [Mutex] per canonical [baseDir] serializes all WAL/baseline metadata updates
 *   across foreground session code and background WorkManager workers.
 * - Single-slot per-vault WAL persisted via write-temp + fsync + atomic move.
 * - Rolling disaster-recovery backups (3..7 timestamp-named copies) under `kdbx_backups/`.
 * - Snapshot GC unconditionally exempts any snapshot referenced by an active WAL.
 */
class FileBackedSafStorageEngine(
    private val baseDir: File,
) : SafStorageEngine {

    private val metadataMutex: Mutex = mutexForDir(baseDir)

    private val walDir: File get() = File(baseDir, "kdbx_wal").apply { mkdirs() }
    private val snapshotsRootDir: File get() = File(baseDir, "kdbx_snapshots").apply { mkdirs() }
    private val backupsRootDir: File get() = File(baseDir, "kdbx_backups").apply { mkdirs() }
    private val stagingDir: File get() = File(baseDir, "kdbx_staging").apply { mkdirs() }

    private fun baselineFile(): File = File(walDir, "active_vault.properties")
    private fun walFile(vaultId: String): File = File(walDir, "${sanitizeId(vaultId)}.wal.properties")
    private fun vaultSnapshotDir(vaultId: String): File =
        File(snapshotsRootDir, sanitizeId(vaultId)).apply { mkdirs() }
    private fun vaultBackupDir(vaultId: String): File =
        File(backupsRootDir, sanitizeId(vaultId)).apply { mkdirs() }

    override suspend fun readActiveBaseline(): VaultBaseline? = metadataMutex.withLock {
        readBaselineUnlocked()
    }

    override suspend fun setActiveBaseline(baseline: VaultBaseline) = metadataMutex.withLock {
        writeBaselineUnlocked(baseline)
    }

    override suspend fun clearActiveBaselineIfMatches(vaultId: String) = metadataMutex.withLock {
        val current = readBaselineUnlocked()
        if (current?.vaultId == vaultId) {
            baselineFile().delete()
        }
    }

    override suspend fun readActiveWal(vaultId: String): WalRecord? = metadataMutex.withLock {
        readWalUnlocked(vaultId)
    }

    override suspend fun recordPendingWal(record: WalRecord) = metadataMutex.withLock {
        require(record.state == WalState.PENDING_SAF_COMMIT) {
            "recordPendingWal requires PENDING_SAF_COMMIT state"
        }
        writeWalUnlocked(record)
    }

    override suspend fun recordPendingWalFromCurrentState(
        txId: String,
        vaultId: String,
        targetSafUri: String,
        snapshotPath: String,
    ): WalRecord = metadataMutex.withLock {
        val existingWal = readWalUnlocked(vaultId)
        if (existingWal != null && existingWal.state == WalState.CONFLICT_PENDING_UNLOCK) {
            throw IllegalStateException(
                "Refusing to overwrite unresolved CONFLICT_PENDING_UNLOCK WAL for vault=$vaultId",
            )
        }
        val baseline = readBaselineUnlocked()
        val matchingBaseline = baseline?.takeIf { it.vaultId == vaultId }
        val expectedBaseSha = existingWal?.expectedBaseSha256
            ?: matchingBaseline?.baseSha256
            ?: ""
        val expectedEtag = existingWal?.expectedEtag ?: matchingBaseline?.etag
        val expectedLastMod = existingWal?.expectedLastModifiedEpochMs
            ?: matchingBaseline?.lastModifiedEpochMs

        val record = WalRecord(
            txId = txId,
            vaultId = vaultId,
            targetSafUri = targetSafUri,
            snapshotPath = snapshotPath,
            expectedBaseSha256 = expectedBaseSha,
            state = WalState.PENDING_SAF_COMMIT,
            expectedEtag = expectedEtag,
            expectedLastModifiedEpochMs = expectedLastMod,
        )
        writeWalUnlocked(record)
        record
    }

    override suspend fun markConflictPendingUnlock(vaultId: String, txId: String) = metadataMutex.withLock {
        val existing = readWalUnlocked(vaultId) ?: return@withLock
        if (existing.txId == txId) {
            writeWalUnlocked(existing.copy(state = WalState.CONFLICT_PENDING_UNLOCK))
        }
    }

    override suspend fun clearWal(vaultId: String) = metadataMutex.withLock {
        walFile(vaultId).delete()
        Unit
    }

    override suspend fun casCommitWalSuccess(
        vaultId: String,
        committedTxId: String,
        newRemoteSha256: String,
        newEtag: String?,
        newLastModifiedEpochMs: Long?,
    ): CasCommitOutcome = metadataMutex.withLock {
        val activeBaseline = readBaselineUnlocked()
        val isActiveVault = activeBaseline?.vaultId == vaultId

        if (activeBaseline != null && isActiveVault) {
            writeBaselineUnlocked(
                activeBaseline.copy(
                    baseSha256 = newRemoteSha256,
                    etag = newEtag,
                    lastModifiedEpochMs = newLastModifiedEpochMs,
                ),
            )
        }

        val currentWal = readWalUnlocked(vaultId)
        if (currentWal == null) {
            return@withLock if (isActiveVault) {
                CasCommitOutcome.Completed(newRemoteSha256)
            } else {
                CasCommitOutcome.VaultSwitched
            }
        }

        if (currentWal.txId == committedTxId) {
            walFile(vaultId).delete()
            return@withLock if (isActiveVault) {
                CasCommitOutcome.Completed(newRemoteSha256)
            } else {
                CasCommitOutcome.VaultSwitched
            }
        }

        val advanced = currentWal.copy(
            expectedBaseSha256 = newRemoteSha256,
            expectedEtag = newEtag,
            expectedLastModifiedEpochMs = newLastModifiedEpochMs,
        )
        writeWalUnlocked(advanced)
        CasCommitOutcome.AdvancedNextTx(advanced)
    }

    override fun allocateSnapshotPath(vaultId: String, txId: String): String {
        val file = File(vaultSnapshotDir(vaultId), "${sanitizeId(txId)}.kdbx")
        return file.absolutePath
    }

    override fun allocateStagingPath(namePrefix: String): String {
        val file = File(stagingDir, "${sanitizeId(namePrefix)}_${UUID.randomUUID()}.kdbx")
        activeStagingPaths.add(normalizePath(file))
        return file.absolutePath
    }

    override fun releaseStagingPath(path: String) {
        val file = File(path)
        try {
            file.delete()
        } finally {
            activeStagingPaths.remove(normalizePath(file))
        }
    }

    override suspend fun pruneSnapshots(vaultId: String, keepRecentCount: Int) = metadataMutex.withLock {
        val activeWalPath = readWalUnlocked(vaultId)?.snapshotPath
        val dir = vaultSnapshotDir(vaultId)
        val candidates = dir.listFiles { f -> f.isFile && f.name.endsWith(".kdbx") }
            ?.sortedByDescending { it.lastModified() }
            ?: return@withLock

        var kept = 0
        for (file in candidates) {
            if (activeWalPath != null && file.absolutePath == activeWalPath) {
                continue
            }
            if (kept < keepRecentCount) {
                kept += 1
            } else {
                file.delete()
            }
        }
    }

    override suspend fun clearVaultSnapshots(vaultId: String, keepPaths: Set<String>): Unit = metadataMutex.withLock {
        val activeWalPath = readWalUnlocked(vaultId)?.snapshotPath
        val dir = vaultSnapshotDir(vaultId)
        dir.listFiles()?.forEach { file ->
            if (file.absolutePath != activeWalPath && file.absolutePath !in keepPaths) {
                file.delete()
            }
        }
    }

    override suspend fun sweepStagingDirectory(exemptPaths: Set<String>) {
        val normalizedExempt = exemptPaths.mapTo(HashSet()) { normalizePath(File(it)) }
        stagingDir.listFiles()?.forEach { file ->
            val key = normalizePath(file)
            if (key !in activeStagingPaths && key !in normalizedExempt) {
                file.delete()
            }
        }
    }

    override suspend fun saveRollingBackup(
        vaultId: String,
        sourceFile: File,
        maxBackups: Int,
    ): File = metadataMutex.withLock {
        require(sourceFile.isFile) { "Cannot back up missing file: ${sourceFile.absolutePath}" }
        val capped = maxBackups.coerceIn(MIN_ROLLING_BACKUP_COUNT, MAX_ROLLING_BACKUP_COUNT)
        val dir = vaultBackupDir(vaultId)
        val seq = backupSequence.incrementAndGet()
        val stamp = "%013d_%06d".format(System.currentTimeMillis(), seq % 1_000_000L)
        val target = File(dir, "backup_${stamp}_${UUID.randomUUID().toString().take(6)}.kdbx")
        val tmp = File(dir, "${target.name}.tmp")
        try {
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(tmp).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        fos.write(buf, 0, read)
                    }
                    fos.flush()
                    fos.fd.sync()
                }
            }
            moveAtomically(tmp, target)
            fsyncParentDirectory(dir)
            pruneRollingBackupsUnlocked(dir, capped)
            target
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    override suspend fun listRollingBackups(vaultId: String): List<File> = metadataMutex.withLock {
        vaultBackupDir(vaultId)
            .listFiles { f -> f.isFile && f.name.endsWith(".kdbx") }
            ?.sortedByDescending { it.name }
            ?: emptyList()
    }

    override suspend fun pruneRollingBackups(vaultId: String, maxBackups: Int) = metadataMutex.withLock {
        val capped = maxBackups.coerceIn(MIN_ROLLING_BACKUP_COUNT, MAX_ROLLING_BACKUP_COUNT)
        pruneRollingBackupsUnlocked(vaultBackupDir(vaultId), capped)
    }

    private fun pruneRollingBackupsUnlocked(dir: File, maxBackups: Int) {
        val backups = dir.listFiles { f -> f.isFile && f.name.endsWith(".kdbx") }
            ?.sortedByDescending { it.name }
            ?: return
        for (idx in maxBackups until backups.size) {
            backups[idx].delete()
        }
    }

    private fun readBaselineUnlocked(): VaultBaseline? {
        val f = baselineFile()
        if (!f.isFile) return null
        val props = Properties()
        FileInputStream(f).use { props.load(it) }
        val vaultId = props.getProperty("vaultId") ?: return null
        val targetSafUri = props.getProperty("targetSafUri") ?: return null
        val baseSha256 = props.getProperty("baseSha256") ?: return null
        return VaultBaseline(
            vaultId = vaultId,
            targetSafUri = targetSafUri,
            baseSha256 = baseSha256,
            etag = props.getProperty("etag")?.takeIf { it.isNotEmpty() },
            lastModifiedEpochMs = props.getProperty("lastModifiedEpochMs")?.toLongOrNull(),
        )
    }

    private fun writeBaselineUnlocked(baseline: VaultBaseline) {
        val props = Properties().apply {
            setProperty("vaultId", baseline.vaultId)
            setProperty("targetSafUri", baseline.targetSafUri)
            setProperty("baseSha256", baseline.baseSha256)
            baseline.etag?.let { setProperty("etag", it) }
            baseline.lastModifiedEpochMs?.let { setProperty("lastModifiedEpochMs", it.toString()) }
        }
        atomicWriteProperties(baselineFile(), props)
    }

    private fun readWalUnlocked(vaultId: String): WalRecord? {
        val f = walFile(vaultId)
        if (!f.isFile) return null
        val props = Properties()
        FileInputStream(f).use { props.load(it) }
        val txId = props.getProperty("txId") ?: return null
        val storedVaultId = props.getProperty("vaultId") ?: return null
        val targetSafUri = props.getProperty("targetSafUri") ?: return null
        val snapshotPath = props.getProperty("snapshotPath") ?: return null
        val expectedBaseSha256 = props.getProperty("expectedBaseSha256") ?: return null
        val stateName = props.getProperty("state") ?: return null
        val state = runCatching { WalState.valueOf(stateName) }.getOrNull() ?: return null
        return WalRecord(
            txId = txId,
            vaultId = storedVaultId,
            targetSafUri = targetSafUri,
            snapshotPath = snapshotPath,
            expectedBaseSha256 = expectedBaseSha256,
            state = state,
            expectedEtag = props.getProperty("expectedEtag")?.takeIf { it.isNotEmpty() },
            expectedLastModifiedEpochMs = props.getProperty("expectedLastModifiedEpochMs")?.toLongOrNull(),
        )
    }

    private fun writeWalUnlocked(record: WalRecord) {
        val props = Properties().apply {
            setProperty("txId", record.txId)
            setProperty("vaultId", record.vaultId)
            setProperty("targetSafUri", record.targetSafUri)
            setProperty("snapshotPath", record.snapshotPath)
            setProperty("expectedBaseSha256", record.expectedBaseSha256)
            setProperty("state", record.state.name)
            record.expectedEtag?.let { setProperty("expectedEtag", it) }
            record.expectedLastModifiedEpochMs?.let { setProperty("expectedLastModifiedEpochMs", it.toString()) }
        }
        atomicWriteProperties(walFile(record.vaultId), props)
    }

    private fun atomicWriteProperties(target: File, props: Properties) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(tmp).use { fos ->
                props.store(fos, null)
                fos.flush()
                fos.fd.sync()
            }
            moveAtomically(tmp, target)
            fsyncParentDirectory(target.parentFile)
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    private fun moveAtomically(tmp: File, target: File) {
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").take(96)

    private fun fsyncParentDirectory(dir: File?) {
        if (dir == null || !dir.isDirectory) return
        try {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { channel ->
                channel.force(true)
            }
        } catch (_: UnsupportedOperationException) {
            // Filesystem does not support directory channel fsync.
        } catch (_: java.nio.file.AccessDeniedException) {
            // Non-POSIX filesystem disallows opening directory channels.
        }
    }

    private companion object {
        private val dirMutexes = ConcurrentHashMap<String, Mutex>()
        private val activeStagingPaths = ConcurrentHashMap.newKeySet<String>()
        private val backupSequence = AtomicLong(0L)

        private fun normalizePath(file: File): String =
            runCatching { file.canonicalFile.absolutePath }.getOrElse { file.absolutePath }

        private fun mutexForDir(dir: File): Mutex {
            val key = normalizePath(dir)
            return dirMutexes.computeIfAbsent(key) { Mutex() }
        }
    }
}

/**
 * Streams a local file in fixed 64 KiB chunks to compute its lowercase hex SHA-256 digest.
 */
fun sha256FileHex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    FileInputStream(file).use { input ->
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
