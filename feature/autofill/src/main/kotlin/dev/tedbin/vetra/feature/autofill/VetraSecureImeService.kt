package dev.tedbin.vetra.feature.autofill

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dev.tedbin.vetra.core.designsystem.VetraHapticIntent
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.SecretFieldKey
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import java.util.Arrays

sealed interface SecureImeUiState {
    data object Locked : SecureImeUiState
    data class UnlockedEmpty(val targetPackage: String?) : SecureImeUiState
    data class UnlockedMatched(
        val targetPackage: String?,
        val entries: List<EntrySummary>,
        val selectedIndex: Int = 0,
    ) : SecureImeUiState {
        val currentEntry: EntrySummary
            get() = entries[selectedIndex.coerceIn(0, entries.lastIndex)]
    }
}

/**
 * Pure testable state & action controller for [VetraSecureImeService].
 *
 * Security invariants:
 * - Strictly refuses to expose any entries or secrets when vault handle is null or locked.
 * - Zero network access, zero keystroke logging, zero persistent secret cache.
 * - Immediately zeroizes revealed password byte arrays after committing to input connection.
 */
class SecureImeController(
    private val handleProvider: () -> VaultHandle? = {
        VetraAutofillService.sessionProvider?.invoke()?.session?.value?.vaultHandle
    },
    private val nowEpochSecProvider: () -> Long = { System.currentTimeMillis() / 1000L },
) {
    private var currentState: SecureImeUiState = SecureImeUiState.Locked

    fun resolveState(targetPackage: String?, ownPackageName: String? = null): SecureImeUiState {
        val handle = handleProvider()
        if (handle == null || handle.isLocked()) {
            currentState = SecureImeUiState.Locked
            return currentState
        }
        val cleanPkg = targetPackage?.trim()?.takeIf {
            it.isNotEmpty() && (ownPackageName == null || it != ownPackageName)
        }
        val matched = runCatching {
            val candidates = if (cleanPkg != null) {
                AutofillUrlMatcher.filterAndCapMatches(
                    entries = handle.matchAutofill(cleanPkg, null),
                    packageName = cleanPkg,
                    webDomain = null,
                    maxResults = MAX_IME_ENTRIES,
                )
            } else {
                emptyList()
            }
            candidates.ifEmpty { handle.listEntries().take(MAX_IME_ENTRIES) }
        }.getOrDefault(emptyList())

        currentState = if (matched.isEmpty()) {
            SecureImeUiState.UnlockedEmpty(cleanPkg)
        } else {
            SecureImeUiState.UnlockedMatched(targetPackage = cleanPkg, entries = matched, selectedIndex = 0)
        }
        return currentState
    }

    fun cycleNextEntry(): SecureImeUiState {
        val st = currentState as? SecureImeUiState.UnlockedMatched ?: return currentState
        if (st.entries.size <= 1) return st
        currentState = st.copy(selectedIndex = (st.selectedIndex + 1) % st.entries.size)
        return currentState
    }

    fun commitUsername(commitText: (CharSequence) -> Boolean): Boolean {
        val handle = activeUnlockedHandle() ?: return false
        val entry = currentMatchedEntry() ?: return false
        val username = runCatching { handle.getEntryDetail(entry.uuid).username }.getOrNull().orEmpty()
        if (username.isEmpty()) return false
        return commitText(username)
    }

    fun commitPassword(commitText: (CharSequence) -> Boolean): Boolean {
        val handle = activeUnlockedHandle() ?: return false
        val entry = currentMatchedEntry() ?: return false
        val pwBytes = runCatching {
            handle.revealSecretUtf8(entry.uuid, SecretFieldKey.Password)
        }.getOrNull() ?: return false
        if (pwBytes.isEmpty()) return false
        return try {
            commitText(pwBytes.decodeToString())
        } finally {
            Arrays.fill(pwBytes, 0.toByte())
        }
    }

    fun commitOtp(commitText: (CharSequence) -> Boolean): Boolean {
        val handle = activeUnlockedHandle() ?: return false
        val entry = currentMatchedEntry() ?: return false
        val otp = AutofillOtpHelper.resolveAutofillOtp(handle, entry, nowEpochSecProvider()) ?: return false
        if (otp.code.isBlank()) return false
        return commitText(otp.code)
    }

    fun clearSessionState() {
        currentState = SecureImeUiState.Locked
    }

    private fun activeUnlockedHandle(): VaultHandle? =
        handleProvider()?.takeIf { !it.isLocked() }

    private fun currentMatchedEntry(): EntrySummary? =
        (currentState as? SecureImeUiState.UnlockedMatched)?.currentEntry

    companion object {
        const val MAX_IME_ENTRIES = 6
    }
}

/**
 * Plan 2 "Obsidian Engineering" secure autofill keyboard (KeePassDX Magikeyboard fallback style).
 * - Fixed 216dp panel height across locked & unlocked states (zero host window jump).
 * - Synchronized with Light / Dark / AMOLED pure-black (`#000000` board, `#1E2626` keycaps, `1dp` bottom edge).
 * - Forced LTR layout, >= 48dp touch keys, solid surface rendering, zero network, zero logging, immediate zeroization.
 */
class VetraSecureImeService : InputMethodService() {

    private val controller = SecureImeController()
    private var currentHapticsLevel: VetraHapticsLevel = VetraHapticsLevel.LIGHT
    private var rootContainer: LinearLayout? = null
    private var entryCapsule: TextView? = null
    private var unlockedPanel: LinearLayout? = null
    private var lockedPanel: LinearLayout? = null
    private var btnFillUsername: Button? = null
    private var btnFillPassword: Button? = null
    private var btnFillOtp: Button? = null
    private var btnUnlockedSwitch: Button? = null
    private var btnUnlockVault: Button? = null
    private var btnLockedSwitch: Button? = null

    override fun onCreateInputView(): View {
        val palette = resolveSecureImePalette()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            minimumHeight = dpToPx(PANEL_HEIGHT_DP)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(PANEL_HEIGHT_DP))
            setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(12))
        }

        val capsule = TextView(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            minHeight = dpToPx(48)
            setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(48)).apply {
                bottomMargin = dpToPx(10)
            }
            setOnClickListener { view ->
                performSecureImeHaptic(view, currentHapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                val next = controller.cycleNextEntry()
                renderState(next)
            }
        }
        root.addView(capsule)
        entryCapsule = capsule

        val unlocked = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val rowTop = createKeyRow(bottomMarginDp = 8)
        val userBtn = createKeycapButton(
            label = getString(R.string.ime_action_fill_username),
            accent = false,
            palette = palette,
            hapticIntent = VetraHapticIntent.CONFIRM,
        ) {
            controller.commitUsername { text -> currentInputConnection?.commitText(text, 1) == true }
        }
        val passBtn = createKeycapButton(
            label = getString(R.string.ime_action_fill_password),
            accent = true,
            palette = palette,
            hapticIntent = VetraHapticIntent.CONFIRM,
        ) {
            controller.commitPassword { text -> currentInputConnection?.commitText(text, 1) == true }
        }
        rowTop.addView(userBtn)
        rowTop.addView(passBtn)

        val rowBottom = createKeyRow(bottomMarginDp = 0)
        val otpBtn = createKeycapButton(
            label = getString(R.string.ime_action_fill_otp),
            accent = false,
            palette = palette,
            hapticIntent = VetraHapticIntent.CONFIRM,
        ) {
            controller.commitOtp { text -> currentInputConnection?.commitText(text, 1) == true }
        }
        val switchBtn = createKeycapButton(
            label = getString(R.string.ime_action_switch_keyboard),
            accent = false,
            palette = palette,
            hapticIntent = VetraHapticIntent.SEGMENT_TICK,
        ) {
            switchBackToSystemIme()
        }
        rowBottom.addView(otpBtn)
        rowBottom.addView(switchBtn)

        unlocked.addView(rowTop)
        unlocked.addView(rowBottom)
        root.addView(unlocked)
        unlockedPanel = unlocked
        btnFillUsername = userBtn
        btnFillPassword = passBtn
        btnFillOtp = otpBtn
        btnUnlockedSwitch = switchBtn

        val locked = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val lockedRowTop = createKeyRow(bottomMarginDp = 8)
        val unlockBtn = createKeycapButton(
            label = getString(R.string.ime_action_unlock_vault),
            accent = true,
            palette = palette,
            hapticIntent = VetraHapticIntent.CONFIRM,
        ) {
            launchVetraForUnlock()
        }
        lockedRowTop.addView(unlockBtn)

        val lockedRowBottom = createKeyRow(bottomMarginDp = 0)
        val lockedSwitchBtn = createKeycapButton(
            label = getString(R.string.ime_action_switch_keyboard),
            accent = false,
            palette = palette,
            hapticIntent = VetraHapticIntent.SEGMENT_TICK,
        ) {
            switchBackToSystemIme()
        }
        lockedRowBottom.addView(lockedSwitchBtn)

        locked.addView(lockedRowTop)
        locked.addView(lockedRowBottom)
        root.addView(locked)
        lockedPanel = locked
        btnUnlockVault = unlockBtn
        btnLockedSwitch = lockedSwitchBtn

        rootContainer = root
        applyPalette(palette)
        refreshState(currentInputEditorInfo)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        applyPalette(resolveSecureImePalette())
        refreshState(info)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        controller.clearSessionState()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        controller.clearSessionState()
        rootContainer = null
        super.onDestroy()
    }

    private fun refreshState(info: EditorInfo?) {
        val state = controller.resolveState(
            targetPackage = info?.packageName,
            ownPackageName = packageName,
        )
        renderState(state)
    }

    private fun renderState(state: SecureImeUiState) {
        when (state) {
            SecureImeUiState.Locked -> {
                entryCapsule?.text = getString(R.string.ime_locked_prompt)
                unlockedPanel?.visibility = View.GONE
                lockedPanel?.visibility = View.VISIBLE
            }
            is SecureImeUiState.UnlockedEmpty -> {
                entryCapsule?.text = getString(R.string.ime_unlocked_no_entries)
                unlockedPanel?.visibility = View.GONE
                lockedPanel?.visibility = View.VISIBLE
            }
            is SecureImeUiState.UnlockedMatched -> {
                val entry = state.currentEntry
                val suffix = if (state.entries.size > 1) " (${state.selectedIndex + 1}/${state.entries.size})" else ""
                entryCapsule?.text = getString(R.string.ime_matched_header, "${entry.title}$suffix")
                unlockedPanel?.visibility = View.VISIBLE
                lockedPanel?.visibility = View.GONE
                btnFillUsername?.isEnabled = true
                btnFillPassword?.isEnabled = true
                btnFillOtp?.isEnabled = true
            }
        }
    }

    private fun applyPalette(palette: SecureImePalette) {
        currentHapticsLevel = palette.hapticsLevel
        rootContainer?.setBackgroundColor(palette.boardBg)
        entryCapsule?.apply {
            setTextColor(palette.keyText)
            background = GradientDrawable().apply {
                setColor(palette.capsuleBg)
                if (palette.capsuleStrokeWidthPx > 0) {
                    setStroke(palette.capsuleStrokeWidthPx, palette.capsuleStroke)
                }
                cornerRadius = dpToPx(24).toFloat()
            }
        }
        listOfNotNull(btnFillUsername, btnFillOtp, btnUnlockedSwitch, btnLockedSwitch).forEach { btn ->
            styleSecureImeKeycap(btn, accent = false, palette = palette)
        }
        listOfNotNull(btnFillPassword, btnUnlockVault).forEach { btn ->
            styleSecureImeKeycap(btn, accent = true, palette = palette)
        }
    }

    private fun createKeyRow(bottomMarginDp: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            bottomMargin = dpToPx(bottomMarginDp)
        }
    }

    private fun createKeycapButton(
        label: String,
        accent: Boolean,
        palette: SecureImePalette,
        hapticIntent: VetraHapticIntent,
        onClick: () -> Unit,
    ): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        minHeight = dpToPx(52)
        minimumHeight = dpToPx(52)
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            setMargins(dpToPx(4), 0, dpToPx(4), 0)
        }
        styleSecureImeKeycap(this, accent = accent, palette = palette)
        setOnClickListener { view ->
            performSecureImeHaptic(view, currentHapticsLevel, hapticIntent)
            onClick()
        }
    }

    private fun switchBackToSystemIme() {
        val switched = runCatching { switchToPreviousInputMethod() }.getOrDefault(false)
        if (!switched) {
            runCatching {
                val imm = getSystemService(InputMethodManager::class.java)
                imm?.showInputMethodPicker()
            }
        }
    }

    private fun launchVetraForUnlock() {
        runCatching {
            val launch = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launch != null) startActivity(launch)
        }
    }

    companion object {
        private const val PANEL_HEIGHT_DP = 216
    }
}
