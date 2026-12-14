package dev.tedbin.vetra.feature.autofill

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

data class TotpPromptState(
    val entryTitle: String,
    val rawCode: String,
    val formattedCode: String,
    val isHotp: Boolean,
    val autoDismissMs: Long,
    val isVisible: Boolean = true,
)

/**
 * Pure testable state machine for the post-autofill TOTP/HOTP lightweight prompt
 * (formatted 6-digit code + one-tap copy + bounded auto-dismiss).
 */
class TotpPromptSession(
    private val onCopyCode: (String) -> Unit,
    private val onDismissed: () -> Unit = {},
) {
    var state: TotpPromptState? = null
        private set

    fun show(
        entryTitle: String,
        otp: AutofillOtpResult,
        autoDismissMs: Long = DEFAULT_AUTO_DISMISS_MS,
    ): TotpPromptState {
        val clampedMs = autoDismissMs.coerceIn(MIN_AUTO_DISMISS_MS, MAX_AUTO_DISMISS_MS)
        val next = TotpPromptState(
            entryTitle = entryTitle.trim().ifEmpty { "Vetra OTP" },
            rawCode = otp.code,
            formattedCode = formatOtpCodeForPrompt(otp.code),
            isHotp = otp.isHotp,
            autoDismissMs = clampedMs,
            isVisible = true,
        )
        state = next
        return next
    }

    fun copyAndDismiss(): Boolean {
        val current = state?.takeIf { it.isVisible } ?: return false
        onCopyCode(current.rawCode)
        dismiss()
        return true
    }

    fun dismiss() {
        if (state?.isVisible == true) {
            state = state?.copy(isVisible = false)
            onDismissed()
        }
    }

    companion object {
        const val DEFAULT_AUTO_DISMISS_MS = 15_000L
        const val MIN_AUTO_DISMISS_MS = 5_000L
        const val MAX_AUTO_DISMISS_MS = 30_000L

        fun formatOtpCodeForPrompt(rawCode: String): String {
            val clean = rawCode.trim()
            return if (clean.length == 6) {
                "${clean.substring(0, 3)} ${clean.substring(3, 6)}"
            } else {
                clean
            }
        }
    }
}

/**
 * Displays a lightweight post-autofill TOTP/HOTP floating prompt bar (with 6-digit code,
 * one-tap sensitive copy, and auto-dismiss). Falls back gracefully to a lightweight Toast
 * when `SYSTEM_ALERT_WINDOW` overlay permission is not granted.
 */
object AutofillTotpPromptController {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeOverlayView: View? = null
    private var activeDismissRunnable: Runnable? = null

    fun showPostAutofillPrompt(
        context: Context,
        entryTitle: String,
        otp: AutofillOtpResult,
        clipboardDelaySec: Int,
        autoDismissMs: Long = TotpPromptSession.DEFAULT_AUTO_DISMISS_MS,
    ) {
        val appContext = context.applicationContext
        val clampedMs = autoDismissMs.coerceIn(
            TotpPromptSession.MIN_AUTO_DISMISS_MS,
            TotpPromptSession.MAX_AUTO_DISMISS_MS,
        )
        val formatted = TotpPromptSession.formatOtpCodeForPrompt(otp.code)
        mainHandler.post {
            dismissActiveOverlay(appContext)
            if (Settings.canDrawOverlays(appContext)) {
                showOverlayBanner(
                    context = appContext,
                    entryTitle = entryTitle,
                    rawCode = otp.code,
                    formattedCode = formatted,
                    clipboardDelaySec = clipboardDelaySec,
                    autoDismissMs = clampedMs,
                )
            } else {
                Toast.makeText(
                    appContext,
                    appContext.getString(R.string.autofill_totp_toast_prompt, entryTitle, formatted),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun copySensitiveOtpToClipboard(
        context: Context,
        code: String,
        clearDelaySec: Int,
    ) {
        if (code.isBlank()) return
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText("Vetra OTP", code).apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        val delayMs = clearDelaySec.coerceIn(10, 120) * 1000L
        mainHandler.postDelayed({ runCatching { clipboard.clearPrimaryClip() } }, delayMs)
    }

    private fun showOverlayBanner(
        context: Context,
        entryTitle: String,
        rawCode: String,
        formattedCode: String,
        clipboardDelaySec: Int,
        autoDismissMs: Long,
    ) {
        val wm = context.getSystemService(WindowManager::class.java) ?: return
        val dp = { value: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                context.resources.displayMetrics,
            ).toInt()
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE1E232B"))
                cornerRadius = dp(18).toFloat()
            }
        }
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleView = TextView(context).apply {
            text = context.getString(R.string.autofill_totp_prompt_title, entryTitle)
            setTextColor(Color.parseColor("#B8C4D4"))
            textSize = 12f
        }
        val codeView = TextView(context).apply {
            text = formattedCode
            setTextColor(Color.WHITE)
            textSize = 20f
            letterSpacing = 0.08f
        }
        textCol.addView(titleView)
        textCol.addView(codeView)

        val copyBtn = Button(context).apply {
            text = context.getString(R.string.autofill_totp_prompt_copy)
            isAllCaps = false
            setOnClickListener {
                copySensitiveOtpToClipboard(context, rawCode, clipboardDelaySec)
                Toast.makeText(context, R.string.autofill_totp_copied, Toast.LENGTH_SHORT).show()
                dismissActiveOverlay(context)
            }
        }
        val closeBtn = Button(context).apply {
            text = context.getString(R.string.autofill_totp_prompt_dismiss)
            isAllCaps = false
            setOnClickListener { dismissActiveOverlay(context) }
        }
        container.addView(textCol)
        container.addView(copyBtn)
        container.addView(closeBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }

        runCatching {
            wm.addView(container, params)
            activeOverlayView = container
            val dismissTask = Runnable { dismissActiveOverlay(context) }
            activeDismissRunnable = dismissTask
            mainHandler.postDelayed(dismissTask, autoDismissMs)
        }
    }

    private fun dismissActiveOverlay(context: Context) {
        activeDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        activeDismissRunnable = null
        val view = activeOverlayView ?: return
        activeOverlayView = null
        val wm = context.getSystemService(WindowManager::class.java) ?: return
        runCatching { wm.removeViewImmediate(view) }
    }
}
