package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.model.EntryDetail
import java.text.DateFormat
import java.util.Date
import java.util.Locale

internal fun formatByteSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.getDefault(), "%.2f MB", bytes / (1024.0 * 1024.0))
}

internal fun formatEpochTimestamp(epochSec: Long): String {
    if (epochSec <= 0L) return "-"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
        .format(Date(epochSec * 1000L))
}

internal fun EntryDetail.plainField(key: String): String =
    customFields.firstOrNull { it.key == key && !it.isProtected }?.plainValue.orEmpty()

internal fun EntryDetail.hasProtectedField(key: String): Boolean =
    customFields.any { it.key == key && it.isProtected }

/**
 * Google Wallet–inspired 1.586:1 physical aspect-ratio bank card face with tap-to-reveal
 * masked number and anti-peep quick-copy rows for CVV, PIN, and billing address.
 */
@Composable
internal fun BankCardWalletView(
    detail: EntryDetail,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    onToggleRevealField: (String) -> Unit,
    onQuickCopyProtected: (String) -> Unit,
    onCopyPlain: (label: String, value: String) -> Unit,
) {
    val brand = detail.plainField("CardBrand").ifBlank { "BANK CARD" }
    val bank = detail.plainField("CardBank")
    val holder = detail.plainField("CardHolder")
    val expiry = detail.plainField("CardExpiry")
    val billing = detail.plainField("CardBillingAddress")

    val revealedNumber = if (isScreenRecordingActive) null else revealedProtectedFields["CardNumber"]
    val maskedNumber = if (revealedNumber != null) {
        revealedNumber.replace(" ", "").chunked(4).joinToString(" ")
    } else {
        "•••• •••• •••• ••••"
    }

    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.tertiary,
        ),
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .clip(RoundedCornerShape(22.dp))
            .background(gradient)
            .clickable {
                if (!isScreenRecordingActive && detail.hasProtectedField("CardNumber")) {
                    onToggleRevealField("CardNumber")
                }
            }
            .padding(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bank.ifBlank { detail.summary.title },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Text(
                    text = brand.uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = maskedNumber,
                    style = VetraSecretTypography.cardNumberMono,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                if (revealedNumber == null && !isScreenRecordingActive) {
                    Text(
                        text = stringResource(R.string.card_tap_reveal),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.card_holder),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                    )
                    Text(
                        text = holder.ifBlank { "-" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.card_expiry),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                    )
                    Text(
                        text = expiry.ifBlank { "--/--" },
                        style = VetraSecretTypography.otpInline,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }

    // Anti-peep quick-copy card for CardNumber, CVV, PIN, Billing Address
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (detail.hasProtectedField("CardNumber")) {
                    OutlinedButton(onClick = { onQuickCopyProtected("CardNumber") }) {
                        Text(stringResource(R.string.card_number))
                    }
                }
                if (detail.hasProtectedField("CardCvv")) {
                    OutlinedButton(onClick = { onQuickCopyProtected("CardCvv") }) {
                        Text(stringResource(R.string.card_cvv))
                    }
                }
                if (detail.hasProtectedField("CardPin")) {
                    OutlinedButton(onClick = { onQuickCopyProtected("CardPin") }) {
                        Text(stringResource(R.string.card_pin))
                    }
                }
            }
            if (billing.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.card_billing), style = MaterialTheme.typography.labelMedium)
                        Text(billing, style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedButton(onClick = { onCopyPlain("Billing", billing) }) {
                        Text(stringResource(R.string.detail_copy))
                    }
                }
            }
        }
    }
}

/**
 * Structured ribbon card for IdentityDoc entries (ID Card / Passport / Driver License).
 */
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = docType,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (country.isNotBlank()) {
                    Text(
                        text = country,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (fullName.isNotBlank()) {
                Text(
                    text = fullName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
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
            val metaLines = listOfNotNull(
                authority.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_authority)}: $it" },
                birthDate.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_birth_date)}: $it" },
                issueDate.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_issue_date)}: $it" },
            )
            metaLines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                )
            }
        }
    }
}

/**
 * Comfortable SecureNote reader with lightweight inline Markdown rendering (headings,
 * bullets, bold **text**) and one-tap copy.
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
                OutlinedButton(
                    enabled = detail.notes.isNotBlank(),
                    onClick = { onCopyNotes(detail.notes) },
                ) {
                    Text(stringResource(R.string.detail_copy))
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            if (isMarkdown) {
                MarkdownPreviewText(detail.notes)
            } else {
                Text(
                    text = detail.notes.ifBlank { "-" },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun MarkdownPreviewText(markdown: String) {
    val lines = markdown.lines()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.forEach { rawLine ->
            val trimmed = rawLine.trimStart()
            when {
                trimmed.startsWith("### ") -> Text(
                    text = trimmed.removePrefix("### "),
                    style = MaterialTheme.typography.titleSmall,
                )
                trimmed.startsWith("## ") -> Text(
                    text = trimmed.removePrefix("## "),
                    style = MaterialTheme.typography.titleMedium,
                )
                trimmed.startsWith("# ") -> Text(
                    text = trimmed.removePrefix("# "),
                    style = MaterialTheme.typography.titleLarge,
                )
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Text(
                    text = renderInlineBold("• " + trimmed.drop(2)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                else -> Text(
                    text = renderInlineBold(rawLine),
                    style = MaterialTheme.typography.bodyLarge,
                )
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
