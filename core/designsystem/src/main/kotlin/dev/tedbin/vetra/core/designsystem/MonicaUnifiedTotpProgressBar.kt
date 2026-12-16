package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Monica Pass top unified TOTP progress bar pairing [MonicaM3eProgressIndicator] (M3E wavy track)
 * on the left with a bold tabular countdown label (`"${remainingSec}s"`) on the right.
 */
@Composable
fun MonicaUnifiedTotpProgressBar(
    progress: Float,
    remainingSec: Int,
    isWarning: Boolean,
    modifier: Modifier = Modifier,
) {
    val countdownColor = if (isWarning) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MonicaM3eProgressIndicator(
            progress = progress,
            isWarning = isWarning,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${remainingSec.coerceAtLeast(0)}s",
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = countdownColor,
            maxLines = 1,
        )
    }
}
