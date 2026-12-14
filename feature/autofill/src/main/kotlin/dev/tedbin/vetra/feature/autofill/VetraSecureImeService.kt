package dev.tedbin.vetra.feature.autofill

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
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
 * Optional dedicated secure autofill keyboard (KeePassDX Magikeyboard fallback style).
 * - Unlocked vault: displays package-matched entry + Fill Username / Fill Password / Fill OTP / Switch IME keys.
 * - Locked vault: displays only an unlock prompt + Switch IME key.
 * - Zero network, zero keystroke logging, immediate secret zeroization.
 */
class VetraSecureImeService : InputMethodService() {

    private val controller = SecureImeController()
    private var rootContainer: LinearLayout? = null
    private var headerText: TextView? = null
    private var unlockedActionsRow: LinearLayout? = null
    private var lockedActionsRow: LinearLayout? = null
    private var btnFillUsername: Button? = null
    private var btnFillPassword: Button? = null
    private var btnFillOtp: Button? = null

    override fun onCreateInputView(): View {
        val dp = { value: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                resources.displayMetrics,
            ).toInt()
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#161A20"))
            setPadding(dp(12), dp(12), dp(12), dp(16))
        }
        val header = TextView(this).apply {
            setTextColor(Color.parseColor("#E6ECF5"))
            textSize = 14f
            setPadding(dp(4), dp(4), dp(4), dp(10))
            setOnClickListener {
                val next = controller.cycleNextEntry()
                renderState(next)
            }
        }
        root.addView(header)
        headerText = header

        val unlockedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val userBtn = createActionKey(getString(R.string.ime_action_fill_username)) {
            controller.commitUsername { text -> currentInputConnection?.commitText(text, 1) == true }
        }
        val passBtn = createActionKey(getString(R.string.ime_action_fill_password)) {
            controller.commitPassword { text -> currentInputConnection?.commitText(text, 1) == true }
        }
        val otpBtn = createActionKey(getString(R.string.ime_action_fill_otp)) {
            controller.commitOtp { text -> currentInputConnection?.commitText(text, 1) == true }
        }
        val switchBtn = createActionKey(getString(R.string.ime_action_switch_keyboard)) {
            switchBackToSystemIme()
        }
        unlockedRow.addView(userBtn)
        unlockedRow.addView(passBtn)
        unlockedRow.addView(otpBtn)
        unlockedRow.addView(switchBtn)
        root.addView(unlockedRow)
        unlockedActionsRow = unlockedRow
        btnFillUsername = userBtn
        btnFillPassword = passBtn
        btnFillOtp = otpBtn

        val lockedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val unlockBtn = createActionKey(getString(R.string.ime_action_unlock_vault)) {
            launchVetraForUnlock()
        }
        val lockedSwitchBtn = createActionKey(getString(R.string.ime_action_switch_keyboard)) {
            switchBackToSystemIme()
        }
        lockedRow.addView(unlockBtn)
        lockedRow.addView(lockedSwitchBtn)
        root.addView(lockedRow)
        lockedActionsRow = lockedRow

        rootContainer = root
        refreshState(currentInputEditorInfo)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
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
                headerText?.text = getString(R.string.ime_locked_prompt)
                unlockedActionsRow?.visibility = View.GONE
                lockedActionsRow?.visibility = View.VISIBLE
            }
            is SecureImeUiState.UnlockedEmpty -> {
                headerText?.text = getString(R.string.ime_unlocked_no_entries)
                unlockedActionsRow?.visibility = View.GONE
                lockedActionsRow?.visibility = View.VISIBLE
            }
            is SecureImeUiState.UnlockedMatched -> {
                val entry = state.currentEntry
                val suffix = if (state.entries.size > 1) {
                    " (${state.selectedIndex + 1}/${state.entries.size})"
                } else {
                    ""
                }
                headerText?.text = getString(R.string.ime_matched_header, "${entry.title}$suffix")
                unlockedActionsRow?.visibility = View.VISIBLE
                lockedActionsRow?.visibility = View.GONE
                btnFillUsername?.isEnabled = true
                btnFillPassword?.isEnabled = true
                btnFillOtp?.isEnabled = true
            }
        }
    }

    private fun createActionKey(label: String, onClick: () -> Unit): Button {
        val marginPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            4f,
            resources.displayMetrics,
        ).toInt()
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 12f
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A313D"))
                cornerRadius = marginPx * 3f
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(marginPx, 0, marginPx, 0)
            }
            setOnClickListener { onClick() }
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
}
