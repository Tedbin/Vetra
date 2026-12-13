package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.model.EntryDetail

@Composable
internal fun IdentityDocCardView(
    detail: EntryDetail,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    onToggleRevealField: (String) -> Unit,
    onQuickCopyProtected: (String) -> Unit,
) {
    val docType = detail.plainField("DocType").ifBlank { detail.summary.title }
    val fullName = detail.plainField("DocFullName")
    val country = detail.plainField("DocIssuingCountry")
    val authority = detail.plainField("DocIssuingAuthority")
    val issueDate = detail.plainField("DocIssueDate")
    val birthDate = detail.plainField("DocBirthDate")
    val revealedDocNum = if (isScreenRecordingActive) null else revealedProtectedFields["DocNumber"]

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(docType, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                if (country.isNotBlank()) {
                    Text(country, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (fullName.isNotBlank()) {
                Text(fullName, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Text(
                text = revealedDocNum ?: "••••••••••••",
                style = VetraSecretTypography.passwordMono,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (detail.hasProtectedField("DocNumber")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isScreenRecordingActive) {
                        OutlinedButton(onClick = { onToggleRevealField("DocNumber") }) {
                            Text(stringResource(if (revealedDocNum == null) R.string.detail_reveal else R.string.detail_hide))
                        }
                    }
                    OutlinedButton(onClick = { onQuickCopyProtected("DocNumber") }) {
                        Text(stringResource(R.string.detail_copy))
                    }
                }
            }
            listOfNotNull(
                authority.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_authority)}: $it" },
                birthDate.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_birth_date)}: $it" },
                issueDate.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_issue_date)}: $it" },
            ).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f))
            }
        }
    }
}

/**
 * Comfortable SecureNote reader with lightweight inline Markdown rendering and one-tap copy.
 */
@Composable
internal fun SecureNoteReaderView(
    detail: EntryDetail,
    onCopyNotes: (String) -> Unit,
) {
    val isMarkdown = detail.plainField("VETRA_NOTE_FORMAT").equals("markdown", ignoreCase = true)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(if (isMarkdown) R.string.note_format_markdown else R.string.note_format_plain),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedButton(enabled = detail.notes.isNotBlank(), onClick = { onCopyNotes(detail.notes) }) {
                    Text(stringResource(R.string.detail_copy))
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            if (isMarkdown) {
                MarkdownPreviewText(detail.notes)
            } else {
                Text(text = detail.notes.ifBlank { "-" }, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun MarkdownPreviewText(markdown: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        markdown.lines().forEach { rawLine ->
            val trimmed = rawLine.trimStart()
            when {
                trimmed.startsWith("### ") -> Text(trimmed.removePrefix("### "), style = MaterialTheme.typography.titleSmall)
                trimmed.startsWith("## ") -> Text(trimmed.removePrefix("## "), style = MaterialTheme.typography.titleMedium)
                trimmed.startsWith("# ") -> Text(trimmed.removePrefix("# "), style = MaterialTheme.typography.titleLarge)
                trimmed.startsWith("- ") || trimmed.startsWith("* ") ->
                    Text(renderInlineBold("• " + trimmed.drop(2)), style = MaterialTheme.typography.bodyLarge)
                else -> Text(renderInlineBold(rawLine), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

private fun renderInlineBold(line: String) = buildAnnotatedString {
    var cursor = 0
    while (cursor < line.length) {
        val start = line.indexOf("**", cursor)
        if (start < 0) {
            append(line.substring(cursor))
            break
        }
        val end = line.indexOf("**", start + 2)
        if (end < 0) {
            append(line.substring(cursor))
            break
        }
        append(line.substring(cursor, start))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.Unspecified)) {
            append(line.substring(start + 2, end))
        }
        cursor = end + 2
    }
}
