package dev.tedbin.vetra.core.session

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.view.WindowManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.function.Consumer

/**
 * Sensitive clipboard helper enforcing:
 * - `ClipDescription.EXTRA_IS_SENSITIVE = true`
 * - Remote clipboard exclusion (`setExcludedFromRemoteClipboard(true)` when supported)
 * - Foreground hash-matched timed clear (avoids wiping unrelated user copies)
 * - Background unconditional `clearPrimaryClip()` delegation via [backgroundClearScheduler]
 */
class SensitiveClipboardManager(
    private val context: Context,
    private val clearDelayMs: Long = DEFAULT_CLEAR_DELAY_MS,
    scope: CoroutineScope? = null,
    private val backgroundClearScheduler: ((delayMs: Long) -> Unit)? = null,
    private val backgroundClearCanceller: (() -> Unit)? = null,
) {
    private val ownsScope = (scope == null)
    private val activeScope: CoroutineScope =
        scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var clearJob: Job? = null

    @Volatile
    private var lastCopiedSha256: String? = null

    @Volatile
    private var pendingClearDeadlineMs: Long = 0L

    @Synchronized
    fun copySensitive(label: String, secret: String, overrideDelayMs: Long = clearDelayMs) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            putBoolean(EXTRA_EXCLUDED_FROM_REMOTE_CLIPBOARD, true)
        }
        val clip = ClipData.newPlainText(label, secret).apply {
            description.extras = extras
            applyRemoteClipboardExclusion(description)
        }
        cm.setPrimaryClip(clip)
        lastCopiedSha256 = sha256Hex(secret)
        val safeDelay = overrideDelayMs.coerceAtLeast(1_000L)
        pendingClearDeadlineMs = System.currentTimeMillis() + safeDelay
        backgroundClearCanceller?.invoke()
        clearJob?.cancel()
        clearJob = activeScope.launch {
            delay(safeDelay)
            clearIfMatchesLastCopied()
        }
    }

    /**
     * Transfers any active foreground clipboard timer to the background unconditional clearer
     * (`ClipboardAutoClearWorker`) so secrets are wiped even if the UI leaves foreground.
     */
    @Synchronized
    fun onAppBackgrounded() {
        if (lastCopiedSha256 == null) return
        val remaining = pendingClearDeadlineMs - System.currentTimeMillis()
        if (remaining <= 0L) {
            clearNow()
            return
        }
        clearJob?.cancel()
        clearJob = null
        backgroundClearScheduler?.invoke(remaining.coerceAtLeast(1_000L))
    }

    @Synchronized
    fun clearIfMatchesLastCopied() {
        clearJob?.cancel()
        clearJob = null
        pendingClearDeadlineMs = 0L
        val expectedHash = lastCopiedSha256
        lastCopiedSha256 = null
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val currentText = runCatching {
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        }.getOrNull()
        if (shouldClearForegroundClipboard(expectedHash, currentText)) {
            runCatching { cm.clearPrimaryClip() }
        }
    }

    @Synchronized
    fun clearNow() {
        clearJob?.cancel()
        clearJob = null
        lastCopiedSha256 = null
        pendingClearDeadlineMs = 0L
        backgroundClearCanceller?.invoke()
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        runCatching { cm.clearPrimaryClip() }
    }

    @Synchronized
    fun close() {
        clearJob?.cancel()
        clearJob = null
        if (ownsScope) {
            activeScope.cancel()
        }
    }

    companion object {
        const val DEFAULT_CLEAR_DELAY_MS: Long = 30_000L
        const val EXTRA_EXCLUDED_FROM_REMOTE_CLIPBOARD: String =
            "com.android.systemui.IS_EXCLUDED_FROM_REMOTE_CLIPBOARD"

        fun sha256Hex(text: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02X".format(it) }

        fun shouldClearForegroundClipboard(
            lastCopiedSha256: String?,
            currentClipboardText: String?,
        ): Boolean {
            if (lastCopiedSha256 == null) return false
            if (currentClipboardText == null) return true
            return sha256Hex(currentClipboardText) == lastCopiedSha256
        }

        internal fun applyRemoteClipboardExclusion(description: ClipDescription): Boolean =
            runCatching {
                val method = ClipDescription::class.java.getMethod(
                    "setExcludedFromRemoteClipboard",
                    Boolean::class.javaPrimitiveType,
                )
                method.invoke(description, true)
                true
            }.getOrDefault(false)
    }
}

/**
 * Android 15+ screen recording detection guard using `WindowManager.addScreenRecordingCallback`.
 * Exposes [isScreenRecording] so UI layers mask passwords, OTPs, and Steam codes immediately.
 */
class ScreenRecordingGuard(
    private val windowManager: WindowManager,
    private val executor: Executor,
) {
    private val _isScreenRecording = MutableStateFlow(false)
    val isScreenRecording: StateFlow<Boolean> = _isScreenRecording.asStateFlow()

    private val callback = Consumer<Int> { state ->
        _isScreenRecording.value = (state == WindowManager.SCREEN_RECORDING_STATE_VISIBLE)
    }

    fun start() {
        runCatching {
            val initialState = windowManager.addScreenRecordingCallback(executor, callback)
            _isScreenRecording.value = (initialState == WindowManager.SCREEN_RECORDING_STATE_VISIBLE)
        }
    }

    fun stop() {
        runCatching {
            windowManager.removeScreenRecordingCallback(callback)
        }
        _isScreenRecording.value = false
    }
}

enum class DiagnosticCategory {
    LIFECYCLE,
    SAF_WAL,
    KDF,
    PASSKEY,
    AUTOFILL,
    STEAM,
    SECURITY,
}

class SanitizedDiagnosticLog(
    private val maxBytes: Int = MAX_BUFFER_BYTES,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    private val lines = ArrayDeque<String>()
    private var currentBytes = 0

    @Synchronized
    fun record(category: DiagnosticCategory, message: String) {
        val sanitized = sanitizeMessage(message)
        val entry = "${clockEpochMs()} [${category.name}] $sanitized\n"
        val entryBytes = entry.encodeToByteArray().size
        if (entryBytes > maxBytes) return
        while (currentBytes + entryBytes > maxBytes && lines.isNotEmpty()) {
            val removed = lines.removeFirst()
            currentBytes -= removed.encodeToByteArray().size
        }
        lines.addLast(entry)
        currentBytes += entryBytes
    }

    @Synchronized
    fun exportText(): String = lines.joinToString(separator = "")

    @Synchronized
    fun currentSizeBytes(): Int = currentBytes

    @Synchronized
    fun clear() {
        lines.clear()
        currentBytes = 0
    }

    companion object {
        const val MAX_BUFFER_BYTES: Int = 512 * 1024

        private val SENSITIVE_PATTERNS = listOf(
            Regex("""otpauth://\S+""", RegexOption.IGNORE_CASE),
            Regex("""steamLoginSecure=[^\s;]+""", RegexOption.IGNORE_CASE),
            Regex("""Authorization\s*:\s*Bearer\s+\S+""", RegexOption.IGNORE_CASE),
            Regex("""eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]*"""),
            Regex("""\"(password|passphrase|secret|token|cookie|api_key|apikey)\"\s*:\s*\"[^\"]+\"""", RegexOption.IGNORE_CASE),
            Regex("""(password|passphrase|secret|token|cookie)\s*[:=]\s*\S+""", RegexOption.IGNORE_CASE),
            Regex("""KPEX_[A-Z0-9_]+\s*[:=]\s*\S+"""),
            Regex("""[A-Fa-f0-9]{40,}"""),
            Regex("""(?<![A-Za-z0-9+/_=-])[A-Za-z0-9+/_-]{32,}={0,2}(?![A-Za-z0-9+/_=-])"""),
        )

        fun sanitizeMessage(raw: String): String {
            var clean = raw.replace('\n', ' ').replace('\r', ' ').trim()
            for (pattern in SENSITIVE_PATTERNS) {
                clean = pattern.replace(clean, "[REDACTED]")
            }
            return clean.take(512)
        }
    }
}
