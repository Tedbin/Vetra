package dev.tedbin.vetra.core.designsystem

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import org.junit.Assert.assertEquals
import org.junit.Test

class VetraSecureFieldPolicyTest {

    @Test
    fun singleLineUsesIssue118DefaultsAndRequestedImeAction() {
        val doneOptions = VetraSecureFieldPolicy.keyboardOptions(imeAction = ImeAction.Done, singleLine = true)
        assertEquals(KeyboardType.Text, doneOptions.keyboardType)
        assertEquals(KeyboardCapitalization.None, doneOptions.capitalization)
        assertEquals(false, doneOptions.autoCorrectEnabled)
        assertEquals(ImeAction.Done, doneOptions.imeAction)

        val nextOptions = VetraSecureFieldPolicy.keyboardOptions(imeAction = ImeAction.Next, singleLine = true)
        assertEquals(ImeAction.Next, nextOptions.imeAction)
    }

    @Test
    fun multiLineUsesDefaultImeActionForNewlineWrapping() {
        val multilineOptions = VetraSecureFieldPolicy.keyboardOptions(imeAction = ImeAction.Done, singleLine = false)
        assertEquals(KeyboardType.Text, multilineOptions.keyboardType)
        assertEquals(KeyboardCapitalization.None, multilineOptions.capitalization)
        assertEquals(false, multilineOptions.autoCorrectEnabled)
        assertEquals(ImeAction.Default, multilineOptions.imeAction)
    }
}
