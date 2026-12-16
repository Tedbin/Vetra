package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable

/**
 * Thin compatibility wrapper delegating directly to the unified [GeneratorSheet].
 */
@Composable
internal fun EntryPasswordGeneratorDialog(
    targetState: TextFieldState,
    isScreenRecordingActive: Boolean,
    onDismiss: () -> Unit,
) {
    GeneratorSheet(
        targetState = targetState,
        isScreenRecordingActive = isScreenRecordingActive,
        onDismiss = onDismiss,
    )
}
