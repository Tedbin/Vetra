package dev.tedbin.vetra.feature.autofill

import android.app.PendingIntent
import android.app.slice.Slice
import android.app.slice.SliceSpec
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.service.autofill.InlinePresentation
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.inline.InlinePresentationSpec
import dev.tedbin.vetra.core.vaultapi.VaultHandle

/**
 * Pure Android 15–17 SDK helpers for keyboard Inline Suggestions (`InlinePresentation` backed by
 * `androidx.autofill.inline.ui.version:v1` Slice schema) and sensitive TOTP auto-copy on fill.
 */
internal object AutofillInlineHelper {
    private const val INLINE_SLICE_TYPE = "androidx.autofill.inline.ui.version:v1"
    private const val HINT_INLINE_TITLE = "inline_title"
    private const val HINT_INLINE_SUBTITLE = "inline_subtitle"
    private const val HINT_INLINE_ATTRIBUTION = "inline_attribution"
    private const val HINT_INLINE_CONTENT_DESCRIPTION = "inline_content_description"

    fun resolveInlineSpec(request: InlineSuggestionsRequest?, index: Int): InlinePresentationSpec? {
        if (request == null) return null
        val specs = request.inlinePresentationSpecs
        if (specs.isEmpty()) return null
        if (request.maxSuggestionCount in 1..index) return null
        return specs.getOrNull(index) ?: specs.lastOrNull()
    }

    fun buildInlinePresentation(
        context: Context,
        spec: InlinePresentationSpec,
        title: String,
        subtitle: String,
        attributionPendingIntent: PendingIntent? = null,
    ): InlinePresentation? = runCatching {
        val attribution = attributionPendingIntent ?: PendingIntent.getActivity(
            context,
            0,
            Intent(),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val sliceBuilder = Slice.Builder(
            Uri.parse("inline.slice"),
            SliceSpec(INLINE_SLICE_TYPE, 1),
        )
            .addAction(attribution, Slice.Builder(Uri.parse("inline.slice"), SliceSpec(INLINE_SLICE_TYPE, 1)).build(), HINT_INLINE_ATTRIBUTION)
            .addText(title, null, listOf(HINT_INLINE_TITLE))
            .addText(title, null, listOf(HINT_INLINE_CONTENT_DESCRIPTION))
        if (subtitle.isNotBlank()) {
            sliceBuilder.addText(subtitle, null, listOf(HINT_INLINE_SUBTITLE))
        }
        InlinePresentation(sliceBuilder.build(), spec, false)
    }.getOrNull()

    /**
     * Copies a freshly computed TOTP code to the system clipboard marked with
     * `ClipDescription.EXTRA_IS_SENSITIVE = true` and schedules automatic clearing.
     */
    fun copyTotpIfEnabled(
        context: Context,
        handle: VaultHandle,
        entryUuid: String,
        clearDelaySec: Int,
    ) {
        val otp = runCatching {
            handle.computeOtpBatch(listOf(entryUuid), System.currentTimeMillis() / 1000L, 0L)
                .firstOrNull()
                ?.code
        }.getOrNull()
        if (otp.isNullOrBlank()) return
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText("Vetra TOTP", otp).apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        val delayMs = clearDelaySec.coerceIn(10, 120) * 1000L
        Handler(Looper.getMainLooper()).postDelayed(
            {
                runCatching { clipboard.clearPrimaryClip() }
            },
            delayMs,
        )
    }
}
