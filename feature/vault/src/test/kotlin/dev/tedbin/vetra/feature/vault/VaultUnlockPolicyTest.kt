package dev.tedbin.vetra.feature.vault

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import dev.tedbin.vetra.core.designsystem.VetraSecureFieldPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultUnlockPolicyTest {

    @Test
    fun autoBiometricTriggersOnlyWhenResumedFocusedAndUnattempted() {
        assertTrue(
            VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot = true,
                isUnlocking = false,
                showCreateDialog = false,
                hasAttemptedAutoBiometric = false,
                isWindowFocused = true,
                isResumed = true,
            ),
        )
        assertFalse(
            VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot = false,
                isUnlocking = false,
                showCreateDialog = false,
                hasAttemptedAutoBiometric = false,
                isWindowFocused = true,
                isResumed = true,
            ),
        )
        assertFalse(
            VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot = true,
                isUnlocking = true,
                showCreateDialog = false,
                hasAttemptedAutoBiometric = false,
                isWindowFocused = true,
                isResumed = true,
            ),
        )
        assertFalse(
            VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot = true,
                isUnlocking = false,
                showCreateDialog = true,
                hasAttemptedAutoBiometric = false,
                isWindowFocused = true,
                isResumed = true,
            ),
        )
        assertFalse(
            VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot = true,
                isUnlocking = false,
                showCreateDialog = false,
                hasAttemptedAutoBiometric = true,
                isWindowFocused = true,
                isResumed = true,
            ),
        )
        assertFalse(
            VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot = true,
                isUnlocking = false,
                showCreateDialog = false,
                hasAttemptedAutoBiometric = false,
                isWindowFocused = false,
                isResumed = true,
            ),
        )
        assertFalse(
            VaultUnlockAutoBiometricGate.shouldAutoTriggerBiometric(
                hasBiometricSlot = true,
                isUnlocking = false,
                showCreateDialog = false,
                hasAttemptedAutoBiometric = false,
                isWindowFocused = true,
                isResumed = false,
            ),
        )
    }

    @Test
    fun passwordSubmitBlockedWhileUnlocking() {
        assertTrue(VaultUnlockAutoBiometricGate.canSubmitPassword(isUnlocking = false))
        assertFalse(VaultUnlockAutoBiometricGate.canSubmitPassword(isUnlocking = true))
    }

    @Test
    fun sharedSecureFieldPolicyFollowsIssue118Defaults() {
        val doneOptions = VetraSecureFieldPolicy.keyboardOptions(ImeAction.Done)
        assertEquals(KeyboardType.Text, doneOptions.keyboardType)
        assertEquals(KeyboardCapitalization.None, doneOptions.capitalization)
        assertEquals(false, doneOptions.autoCorrectEnabled)
        assertEquals(ImeAction.Done, doneOptions.imeAction)

        val nextOptions = VetraSecureFieldPolicy.keyboardOptions(ImeAction.Next)
        assertEquals(ImeAction.Next, nextOptions.imeAction)
    }
}
