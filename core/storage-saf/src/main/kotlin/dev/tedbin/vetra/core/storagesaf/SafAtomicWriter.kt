package dev.tedbin.vetra.core.storagesaf

import android.content.ContentResolver
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Thrown when post-write SAF read-back byte count or SHA-256 digest does not match
 * the local source payload.
 */
class SafReadBackMismatchException(message: String) : IOException(message)

/**
 * Result of an atomic SAF write attempt.
 */
data class SafWriteOutcome(
    val modeUsed: String,
    val bytesWritten: Long,
    val sha256Hex: String,
    val truncatedExplicitly: Boolean,
    val fsynced: Boolean,
)

/**
 * Android 10+ anti-truncation SAF writer & local file durability helpers.
 *
 * - Never uses bare `"w"` mode (which fails to truncate shrinking files on Android 10+).
 * - Prefers `"rwt"` and gracefully falls back to `"wt"` when a SAF provider rejects `"rwt"`
 *   with [UnsupportedOperationException], [SecurityException], or [IllegalArgumentException].
 * - Always invokes `FileChannel.truncate(bytesWritten)` and `FileChannel.force(true)` when
 *   the underlying stream exposes a [FileOutputStream] channel so shrinking files (e.g. after
 *   deleting a large attachment) never retain trailing dirty bytes.
 */
object SafAtomicWriter {
    const val MODE_RWT = "rwt"
    const val MODE_WT = "wt"
    private const val STREAM_BUFFER_BYTES = 64 * 1024
    private val KDBX_SIG_1 = byteArrayOf(0x03, 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte())
    private val KDBX_SIG_2 = byteArrayOf(0x67, 0xFB.toByte(), 0x4B, 0xB5.toByte())

    fun fsyncFile(file: File) {
        if (!file.isFile) return
        runCatching {
            RandomAccessFile(file, "rw").use { raf ->
                raf.channel.force(true)
            }
        }
    }

    /**
     * Verifies KDBX 4.x magic header bytes and minimum size on a local file.
     * Complements full Rust HMAC-SHA256 authenticated block verification.
     */
    fun verifyKdbx4HeaderStructure(file: File): Boolean {
        if (!file.isFile || file.length() < 32L) return false
        val header = ByteArray(12)
        val read = FileInputStream(file).use { it.read(header) }
        if (read < 12) return false
        for (i in 0 until 4) {
            if (header[i] != KDBX_SIG_1[i] || header[i + 4] != KDBX_SIG_2[i]) return false
        }
        val majorVersion = (header[10].toInt() and 0xFF) or ((header[11].toInt() and 0xFF) shl 8)
        return majorVersion >= 4
    }

    fun writeToContentResolverAtomically(
        contentResolver: ContentResolver,
        uri: Uri,
        sourceFile: File,
    ): SafWriteOutcome = writeStreamAtomically(
        openOutputStream = { mode -> contentResolver.openOutputStream(uri, mode) },
        sourceFile = sourceFile,
        targetDescription = uri.toString(),
    )

    fun writeBytesToContentResolverAtomically(
        contentResolver: ContentResolver,
        uri: Uri,
        payload: ByteArray,
    ): SafWriteOutcome = writeBytesAtomically(
        openOutputStream = { mode -> contentResolver.openOutputStream(uri, mode) },
        payload = payload,
        targetDescription = uri.toString(),
    )

    fun writeStreamAtomically(
        openOutputStream: (mode: String) -> OutputStream?,
        sourceFile: File,
        targetDescription: String = sourceFile.name,
    ): SafWriteOutcome {
        require(sourceFile.isFile) { "Source file does not exist: ${sourceFile.absolutePath}" }
        val (modeUsed, out) = openWithRwtFallback(openOutputStream, targetDescription)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var totalBytes = 0L
        var truncatedExplicitly = false
        var fsynced = false

        out.use { stream ->
            FileInputStream(sourceFile).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    stream.write(buffer, 0, read)
                    totalBytes += read
                }
            }
            stream.flush()
            if (stream is FileOutputStream) {
                truncatedExplicitly = runCatching {
                    stream.channel.truncate(totalBytes)
                    true
                }.getOrDefault(false)
                fsynced = runCatching {
                    stream.channel.force(true)
                    true
                }.getOrDefault(false)
            }
        }

        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        return SafWriteOutcome(
            modeUsed = modeUsed,
            bytesWritten = totalBytes,
            sha256Hex = shaHex,
            truncatedExplicitly = truncatedExplicitly,
            fsynced = fsynced,
        )
    }

    fun writeBytesAtomically(
        openOutputStream: (mode: String) -> OutputStream?,
        payload: ByteArray,
        targetDescription: String = "saf-payload",
    ): SafWriteOutcome {
        val (modeUsed, out) = openWithRwtFallback(openOutputStream, targetDescription)
        val digest = MessageDigest.getInstance("SHA-256")
        val totalBytes = payload.size.toLong()
        var truncatedExplicitly = false
        var fsynced = false

        out.use { stream ->
            digest.update(payload)
            stream.write(payload)
            stream.flush()
            if (stream is FileOutputStream) {
                truncatedExplicitly = runCatching {
                    stream.channel.truncate(totalBytes)
                    true
                }.getOrDefault(false)
                fsynced = runCatching {
                    stream.channel.force(true)
                    true
                }.getOrDefault(false)
            }
        }

        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        return SafWriteOutcome(
            modeUsed = modeUsed,
            bytesWritten = totalBytes,
            sha256Hex = shaHex,
            truncatedExplicitly = truncatedExplicitly,
            fsynced = fsynced,
        )
    }

    fun verifyReadBack(
        expectedByteCount: Long,
        expectedSha256Hex: String,
        actual: SafRemoteMetadata,
    ) {
        if (actual.byteCount != null && actual.byteCount != expectedByteCount) {
            throw SafReadBackMismatchException(
                "SAF read-back byte count mismatch: expected=$expectedByteCount actual=${actual.byteCount}",
            )
        }
        if (!actual.sha256Hex.equals(expectedSha256Hex, ignoreCase = true)) {
            throw SafReadBackMismatchException(
                "SAF read-back SHA-256 mismatch: expected=$expectedSha256Hex actual=${actual.sha256Hex}",
            )
        }
    }

    fun verifyContentResolverReadBack(
        contentResolver: ContentResolver,
        uri: Uri,
        expectedByteCount: Long,
        expectedSha256Hex: String,
    ) {
        val (actualSha, actualBytes) = streamDigestAndSize(contentResolver, uri)
        verifyReadBack(
            expectedByteCount = expectedByteCount,
            expectedSha256Hex = expectedSha256Hex,
            actual = SafRemoteMetadata(sha256Hex = actualSha, byteCount = actualBytes),
        )
    }

    internal fun streamDigestAndSize(
        contentResolver: ContentResolver,
        uri: Uri,
    ): Pair<String, Long> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var totalBytes = 0L
        val input = contentResolver.openInputStream(uri)
            ?: throw FileNotFoundException("Unable to open SAF input stream: $uri")
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                totalBytes += read
            }
        }
        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        return shaHex to totalBytes
    }

    private fun openWithRwtFallback(
        openOutputStream: (mode: String) -> OutputStream?,
        targetDescription: String,
    ): Pair<String, OutputStream> {
        val rwtStream = try {
            openOutputStream(MODE_RWT)
        } catch (_: UnsupportedOperationException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        if (rwtStream != null) {
            return MODE_RWT to rwtStream
        }
        val wtStream = openOutputStream(MODE_WT)
            ?: throw FileNotFoundException("Unable to open SAF output stream ($MODE_RWT/$MODE_WT): $targetDescription")
        return MODE_WT to wtStream
    }
}
