package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraElevatedCardSurface
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryDraft
import kotlin.math.log2

internal sealed interface CommonMarkBlock {
    data class Heading(val level: Int, val text: String) : CommonMarkBlock
    data class TaskItem(val lineIndex: Int, val checked: Boolean, val text: String) : CommonMarkBlock
    data class BulletItem(val text: String) : CommonMarkBlock
    data class OrderedItem(val number: String, val text: String) : CommonMarkBlock
    data class Quote(val text: String) : CommonMarkBlock
    data class CodeBlock(val language: String, val code: String) : CommonMarkBlock
    data object HorizontalRule : CommonMarkBlock
    data class Paragraph(val text: String) : CommonMarkBlock
}

internal sealed interface InlineMarkdownToken {
    data class Plain(val text: String) : InlineMarkdownToken
    data class Bold(val text: String) : InlineMarkdownToken
    data class Italic(val text: String) : InlineMarkdownToken
    data class Code(val text: String) : InlineMarkdownToken
    data class Strike(val text: String) : InlineMarkdownToken
    data class Link(val label: String, val url: String) : InlineMarkdownToken
}

internal fun parseCommonMarkBlocks(markdown: String): List<CommonMarkBlock> {
    val lines = markdown.lines()
    val blocks = mutableListOf<CommonMarkBlock>()
    val taskRegex = Regex("""^\s*[-*]\s+\[([ xX])]\s+(.*)$""")
    val orderedRegex = Regex("""^\s*(\d+\.)\s+(.*)$""")
    val hrRegex = Regex("""^\s*(?:---+|\*\*\*+|___+)\s*$""")
    var i = 0
    while (i < lines.size) {
        val raw = lines[i]
        val trimmed = raw.trimStart()
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i += 1
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                codeLines += lines[i]
                i += 1
            }
            if (i < lines.size) i += 1
            blocks += CommonMarkBlock.CodeBlock(language = lang, code = codeLines.joinToString("\n"))
            continue
        }
        val taskMatch = taskRegex.matchEntire(raw)
        val orderedMatch = orderedRegex.matchEntire(raw)
        when {
            trimmed.isEmpty() -> Unit
            hrRegex.matches(raw) -> blocks += CommonMarkBlock.HorizontalRule
            trimmed.startsWith("### ") -> blocks += CommonMarkBlock.Heading(3, trimmed.removePrefix("### ").trim())
            trimmed.startsWith("## ") -> blocks += CommonMarkBlock.Heading(2, trimmed.removePrefix("## ").trim())
            trimmed.startsWith("# ") -> blocks += CommonMarkBlock.Heading(1, trimmed.removePrefix("# ").trim())
            taskMatch != null -> blocks += CommonMarkBlock.TaskItem(
                lineIndex = i,
                checked = taskMatch.groupValues[1].equals("x", ignoreCase = true),
                text = taskMatch.groupValues[2],
            )
            trimmed.startsWith("- ") || trimmed.startsWith("* ") ->
                blocks += CommonMarkBlock.BulletItem(trimmed.drop(2))
            orderedMatch != null ->
                blocks += CommonMarkBlock.OrderedItem(orderedMatch.groupValues[1], orderedMatch.groupValues[2])
            trimmed.startsWith("> ") ->
                blocks += CommonMarkBlock.Quote(trimmed.removePrefix("> "))
            else -> blocks += CommonMarkBlock.Paragraph(raw)
        }
        i += 1
    }
    return blocks
}

internal fun parseInlineMarkdownTokens(text: String): List<InlineMarkdownToken> {
    val tokens = mutableListOf<InlineMarkdownToken>()
    val pattern = Regex("""(`[^`]+`|\*\*[^*]+\*\*|~~[^~]+~~|\*[^*]+\*|\[[^\]]+]\([^)]+\))""")
    var cursor = 0
    for (match in pattern.findAll(text)) {
        if (match.range.first > cursor) {
            tokens += InlineMarkdownToken.Plain(text.substring(cursor, match.range.first))
        }
        val value = match.value
        tokens += when {
            value.startsWith("`") && value.endsWith("`") -> InlineMarkdownToken.Code(value.drop(1).dropLast(1))
            value.startsWith("**") && value.endsWith("**") -> InlineMarkdownToken.Bold(value.drop(2).dropLast(2))
            value.startsWith("~~") && value.endsWith("~~") -> InlineMarkdownToken.Strike(value.drop(2).dropLast(2))
            value.startsWith("*") && value.endsWith("*") -> InlineMarkdownToken.Italic(value.drop(1).dropLast(1))
            value.startsWith("[") && "](" in value && value.endsWith(")") -> {
                val sep = value.indexOf("](")
                InlineMarkdownToken.Link(
                    label = value.substring(1, sep),
                    url = value.substring(sep + 2, value.length - 1),
                )
            }
            else -> InlineMarkdownToken.Plain(value)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        tokens += InlineMarkdownToken.Plain(text.substring(cursor))
    }
    return tokens
}

internal fun toggleMarkdownTaskLine(
    markdown: String,
    lineIndex: Int,
    checked: Boolean,
): String {
    val lines = markdown.lines().toMutableList()
    if (lineIndex !in lines.indices) return markdown
    val taskRegex = Regex("""^(\s*[-*]\s+\[)[ xX](]\s+.*)$""")
    val match = taskRegex.matchEntire(lines[lineIndex]) ?: return markdown
    val marker = if (checked) "x" else " "
    lines[lineIndex] = "${match.groupValues[1]}$marker${match.groupValues[2]}"
    return lines.joinToString("\n")
}

internal fun buildNotesUpdateDraft(
    detail: EntryDetail,
    updatedNotes: String,
): EntryDraft {
    val plainMap = LinkedHashMap<String, String>()
    for (field in detail.customFields) {
        if (!field.isProtected) {
            plainMap[field.key] = field.plainValue.orEmpty()
        }
    }
    return EntryDraft(
        groupUuid = detail.summary.groupUuid,
        kind = detail.summary.kind,
        title = detail.summary.title,
        username = detail.username,
        passwordUtf8 = null,
        totpUriUtf8 = null,
        urls = detail.summary.urls,
        tags = detail.summary.tags,
        notes = updatedNotes,
        isFavorite = detail.summary.isFavorite,
        iconKey = detail.summary.iconKey,
        plainCustomFields = plainMap,
        protectedCustomFieldsUtf8 = emptyMap(),
        preserveUnlistedProtectedFields = true,
        expires = detail.summary.expires,
        expiryTimeEpochSec = detail.summary.expiryTimeEpochSec,
    )
}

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
    val expiryInfo = remember(detail) { parseCardOrDocExpiry(detail) }
    val showExpiryAlert = expiryInfo != null && expiryInfo.status != WalletExpiryStatus.VALID

    VetraElevatedCardSurface(
        shape = RoundedCornerShape(VetraM3eTokens.CardCornerRadius),
        contentPadding = PaddingValues(VetraSpacing.HeroCardPadding),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = docType,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showExpiryAlert) CardExpiryStatusBadge(expiryInfo = expiryInfo)
                    if (country.isNotBlank()) {
                        Text(country, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (fullName.isNotBlank()) {
                Text(fullName, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            }
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    accessibilityDescription = stringResource(R.string.wallet_doc_number_hidden),
                )
            } else {
                VetraForceLtr {
                    Text(
                        text = revealedDocNum ?: extractMaskedDocLastFour(detail),
                        style = VetraSecretTypography.passwordMono,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (detail.hasProtectedField("DocNumber")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isScreenRecordingActive) {
                        TextButton(
                            onClick = { onToggleRevealField("DocNumber") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(if (revealedDocNum == null) R.string.detail_reveal else R.string.detail_hide))
                        }
                    }
                    TextButton(
                        onClick = { onQuickCopyProtected("DocNumber") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.detail_copy))
                    }
                }
            }
            listOfNotNull(
                authority.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_authority)}: $it" },
                birthDate.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_birth_date)}: $it" },
                issueDate.takeIf { it.isNotBlank() }?.let { "${stringResource(R.string.id_issue_date)}: $it" },
            ).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun SecureNoteReaderView(
    detail: EntryDetail,
    onCopyNotes: (String) -> Unit,
    onToggleTaskItem: ((lineIndex: Int, checked: Boolean) -> Unit)? = null,
) {
    val isMarkdown = detail.plainField("VETRA_NOTE_FORMAT").equals("markdown", ignoreCase = true)
    VetraElevatedCardSurface(
        shape = RoundedCornerShape(VetraM3eTokens.CardCornerRadius),
        contentPadding = PaddingValues(
            horizontal = VetraSpacing.CardPaddingHorizontal,
            vertical = VetraSpacing.CardPaddingVertical,
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(if (isMarkdown) R.string.note_format_markdown else R.string.note_format_plain),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    enabled = detail.notes.isNotBlank(),
                    onClick = { onCopyNotes(detail.notes) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.detail_copy))
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            SelectionContainer {
                if (isMarkdown) {
                    CommonMarkReaderColumn(markdown = detail.notes, onToggleTaskItem = onToggleTaskItem)
                } else {
                    Text(text = detail.notes.ifBlank { "-" }, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun CommonMarkReaderColumn(
    markdown: String,
    onToggleTaskItem: ((lineIndex: Int, checked: Boolean) -> Unit)?,
) {
    val blocks = remember(markdown) { parseCommonMarkBlocks(markdown) }
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val linkColor = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is CommonMarkBlock.Heading -> Text(
                    text = renderInlineMarkdown(block.text, codeBg, linkColor),
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                is CommonMarkBlock.TaskItem -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Checkbox(
                        checked = block.checked,
                        enabled = onToggleTaskItem != null,
                        onCheckedChange = { nextChecked -> onToggleTaskItem?.invoke(block.lineIndex, nextChecked) },
                    )
                    Text(
                        text = renderInlineMarkdown(block.text, codeBg, linkColor),
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (block.checked) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (block.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
                is CommonMarkBlock.BulletItem -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("•", style = MaterialTheme.typography.bodyLarge)
                    Text(renderInlineMarkdown(block.text, codeBg, linkColor), style = MaterialTheme.typography.bodyLarge)
                }
                is CommonMarkBlock.OrderedItem -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(block.number, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(renderInlineMarkdown(block.text, codeBg, linkColor), style = MaterialTheme.typography.bodyLarge)
                }
                is CommonMarkBlock.Quote -> Row(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(22.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = renderInlineMarkdown(block.text, codeBg, linkColor),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is CommonMarkBlock.CodeBlock -> Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = codeBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = block.code,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(10.dp),
                    )
                }
                CommonMarkBlock.HorizontalRule -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                is CommonMarkBlock.Paragraph -> Text(
                    text = renderInlineMarkdown(block.text, codeBg, linkColor),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

private fun renderInlineMarkdown(
    text: String,
    codeBg: Color,
    linkColor: Color,
): AnnotatedString = buildAnnotatedString {
    parseInlineMarkdownTokens(text).forEach { token ->
        when (token) {
            is InlineMarkdownToken.Plain -> append(token.text)
            is InlineMarkdownToken.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(token.text) }
            is InlineMarkdownToken.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(token.text) }
            is InlineMarkdownToken.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(token.text) }
            is InlineMarkdownToken.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(token.text) }
            is InlineMarkdownToken.Link -> withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) { append(token.label) }
        }
    }
}

internal fun computePasswordStrengthTier(utf8Bytes: ByteArray): Int {
    if (utf8Bytes.isEmpty()) return 0
    var hasLower = false
    var hasUpper = false
    var hasDigit = false
    var hasSymbol = false
    var charCount = 0
    for (b in utf8Bytes) {
        val v = b.toInt() and 0xFF
        if ((v and 0xC0) != 0x80) charCount += 1
        when (v) {
            in 'a'.code..'z'.code -> hasLower = true
            in 'A'.code..'Z'.code -> hasUpper = true
            in '0'.code..'9'.code -> hasDigit = true
            else -> if (v >= 0x20) hasSymbol = true
        }
    }
    var pool = 0
    if (hasLower) pool += 26
    if (hasUpper) pool += 26
    if (hasDigit) pool += 10
    if (hasSymbol) pool += 32
    val entropyBits = if (pool > 0) charCount * log2(pool.toDouble()) else 0.0
    return when {
        charCount < 8 || entropyBits < 40.0 -> 0
        entropyBits < 60.0 -> 1
        entropyBits < 82.0 -> 2
        else -> 3
    }
}
