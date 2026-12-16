package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.VaultTemplateContract

private val SearchHighlightColor = Color(0x66FFD54F)
private const val AUTO_COLLAPSE_CODE_LINE_THRESHOLD = 8

internal fun resolveMonicaNoteTitle(title: String, notes: String, untitledFallback: String): String {
    val trimmedTitle = title.trim()
    if (trimmedTitle.isNotEmpty()) return trimmedTitle
    return notes.lineSequence()
        .map { line ->
            line.trim()
                .replace(Regex("""^#{1,6}\s+"""), "")
                .replace(Regex("""^[-*]\s+\[[ xX]]\s+"""), "")
                .replace(Regex("""^[-*>]\s+"""), "")
                .trim()
        }
        .firstOrNull { it.isNotEmpty() }
        ?: untitledFallback
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonicaNoteDetailView(
    detail: EntryDetail,
    isScreenRecordingActive: Boolean = false,
    isBusy: Boolean = false,
    isReadOnly: Boolean = false,
    highlightQuery: String = "",
    onCopyText: (label: String, text: String) -> Unit,
    onToggleTaskItem: ((lineIndex: Int, checked: Boolean) -> Unit)? = null,
    onAddAttachment: ((entryUuid: String) -> Unit)? = null,
    onPreviewAttachment: ((entryUuid: String, attachmentName: String) -> Unit)? = null,
    onDeleteAttachment: ((attachmentName: String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val untitledFallback = stringResource(R.string.vault_entry_untitled)
    val noteCopyLabel = stringResource(R.string.notes_monica_detail_copy_note)
    val codeCopyLabel = stringResource(R.string.notes_monica_detail_copy_code)
    val resolvedTitle = remember(detail.summary.title, detail.notes, untitledFallback) {
        resolveMonicaNoteTitle(detail.summary.title, detail.notes, untitledFallback)
    }
    val tags = remember(detail.summary.tags) { detail.summary.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct() }
    val isExplicitPlain = remember(detail.customFields) {
        detail.plainField(VaultTemplateContract.NOTE_FORMAT_KEY).equals(VaultTemplateContract.NOTE_FORMAT_PLAIN, ignoreCase = true)
    }
    val updatedLabel = remember(detail.summary.updatedAtEpochSec) {
        if (detail.summary.updatedAtEpochSec > 0L) formatEpochTimestamp(detail.summary.updatedAtEpochSec) else ""
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = applySearchHighlight(AnnotatedString(resolvedTitle), highlightQuery),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (detail.notes.isNotBlank() && !isScreenRecordingActive) {
                IconButton(
                    onClick = { onCopyText(noteCopyLabel, detail.notes) },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = noteCopyLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }

        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        contentColor = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        when {
            isScreenRecordingActive -> VetraMaskedSecretBox(accessibilityDescription = stringResource(R.string.notes_monica_detail_recording_masked))
            detail.notes.isBlank() -> Text(
                text = stringResource(R.string.notes_monica_detail_empty_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            isExplicitPlain -> SelectionContainer {
                Text(
                    text = applySearchHighlight(AnnotatedString(detail.notes), highlightQuery),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            else -> SelectionContainer {
                MonicaCommonMarkReaderColumn(
                    markdown = detail.notes,
                    highlightQuery = highlightQuery,
                    onCopyCode = { code -> onCopyText(codeCopyLabel, code) },
                    onToggleTaskItem = onToggleTaskItem,
                )
            }
        }

        if (detail.attachments.isNotEmpty() && onAddAttachment != null && onPreviewAttachment != null && onDeleteAttachment != null) {
            Spacer(modifier = Modifier.height(4.dp))
            EntryDetailAttachmentsCard(detail, isBusy, isReadOnly, onAddAttachment, onPreviewAttachment, onDeleteAttachment)
        }

        if (updatedLabel.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Text(
                text = stringResource(R.string.notes_monica_detail_updated_at, updatedLabel),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

@Composable
internal fun MonicaCommonMarkReaderColumn(
    markdown: String,
    highlightQuery: String = "",
    onCopyCode: ((String) -> Unit)? = null,
    onToggleTaskItem: ((lineIndex: Int, checked: Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseCommonMarkBlocks(markdown) }
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val linkColor = MaterialTheme.colorScheme.primary

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is CommonMarkBlock.Heading -> Text(
                    text = renderMonicaInlineMarkdown(block.text, codeBg, linkColor, highlightQuery),
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                is CommonMarkBlock.TaskItem -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Checkbox(
                        checked = block.checked,
                        enabled = onToggleTaskItem != null,
                        onCheckedChange = { nextChecked -> onToggleTaskItem?.invoke(block.lineIndex, nextChecked) },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    )
                    Text(
                        text = renderMonicaInlineMarkdown(block.text, codeBg, linkColor, highlightQuery),
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (block.checked) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (block.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                }
                is CommonMarkBlock.BulletItem -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                    Text(renderMonicaInlineMarkdown(block.text, codeBg, linkColor, highlightQuery), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                }
                is CommonMarkBlock.OrderedItem -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(block.number, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                    Text(renderMonicaInlineMarkdown(block.text, codeBg, linkColor, highlightQuery), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                }
                is CommonMarkBlock.Quote -> Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Box(modifier = Modifier.width(3.dp).height(22.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(renderMonicaInlineMarkdown(block.text, codeBg, linkColor, highlightQuery), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                }
                is CommonMarkBlock.CodeBlock -> CollapsibleCodeBlockCard(
                    blockKey = "${index}_${block.language}_${block.code.length}",
                    language = block.language,
                    code = block.code,
                    highlightQuery = highlightQuery,
                    onCopyCode = onCopyCode,
                )
                CommonMarkBlock.HorizontalRule -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
                is CommonMarkBlock.Paragraph -> Text(
                    text = renderMonicaInlineMarkdown(block.text, codeBg, linkColor, highlightQuery),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

@Composable
private fun CollapsibleCodeBlockCard(
    blockKey: String,
    language: String,
    code: String,
    highlightQuery: String,
    onCopyCode: ((String) -> Unit)?,
) {
    val lineCount = remember(code) { if (code.isEmpty()) 0 else code.lines().size }
    var isExpanded by rememberSaveable(blockKey) { mutableStateOf(lineCount <= AUTO_COLLAPSE_CODE_LINE_THRESHOLD) }
    val headerLabel = language.ifBlank { stringResource(R.string.notes_monica_detail_code_block) }

    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Default.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Text(headerLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = stringResource(R.string.notes_monica_detail_code_lines, lineCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.weight(1f),
                )
                if (onCopyCode != null && code.isNotEmpty()) {
                    IconButton(onClick = { onCopyCode(code) }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.notes_monica_detail_copy_code), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
                IconButton(onClick = { isExpanded = !isExpanded }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = stringResource(if (isExpanded) R.string.notes_monica_detail_code_collapse else R.string.notes_monica_detail_code_expand),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            AnimatedVisibility(visible = isExpanded) {
                Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    Text(
                        text = applySearchHighlight(AnnotatedString(code), highlightQuery),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun renderMonicaInlineMarkdown(text: String, codeBg: Color, linkColor: Color, highlightQuery: String): AnnotatedString {
    val underlineRegex = Regex("""<u>(.*?)</u>""")
    val styled = buildAnnotatedString {
        parseInlineMarkdownTokens(text).forEach { token ->
            when (token) {
                is InlineMarkdownToken.Plain -> {
                    var cursor = 0
                    for (match in underlineRegex.findAll(token.text)) {
                        if (match.range.first > cursor) append(token.text.substring(cursor, match.range.first))
                        withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(match.groupValues[1]) }
                        cursor = match.range.last + 1
                    }
                    if (cursor < token.text.length) append(token.text.substring(cursor))
                }
                is InlineMarkdownToken.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(token.text) }
                is InlineMarkdownToken.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(token.text) }
                is InlineMarkdownToken.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(token.text) }
                is InlineMarkdownToken.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(token.text) }
                is InlineMarkdownToken.Link -> withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) { append(token.label) }
            }
        }
    }
    return applySearchHighlight(styled, highlightQuery)
}

internal fun applySearchHighlight(source: AnnotatedString, query: String): AnnotatedString {
    val q = query.trim()
    if (q.isEmpty() || source.text.isEmpty()) return source
    val text = source.text
    return buildAnnotatedString {
        append(source)
        var startIndex = 0
        while (startIndex < text.length) {
            val found = text.indexOf(q, startIndex = startIndex, ignoreCase = true)
            if (found < 0) break
            addStyle(SpanStyle(background = SearchHighlightColor), found, found + q.length)
            startIndex = found + q.length
        }
    }
}
