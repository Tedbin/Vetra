package dev.tedbin.vetra.feature.vault

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors

enum class MarkdownToolbarAction(
    val icon: ImageVector,
    @param:StringRes val labelRes: Int,
) {
    BULLET_LIST(Icons.AutoMirrored.Filled.FormatListBulleted, R.string.notes_monica_md_bullet),
    CHECKBOX(Icons.Default.CheckBox, R.string.notes_monica_md_checkbox),
    HEADING(Icons.Default.Title, R.string.notes_monica_md_heading),
    BOLD(Icons.Default.FormatBold, R.string.notes_monica_md_bold),
    ITALIC(Icons.Default.FormatItalic, R.string.notes_monica_md_italic),
    UNDERLINE(Icons.Default.FormatUnderlined, R.string.notes_monica_md_underline),
    STRIKETHROUGH(Icons.Default.FormatStrikethrough, R.string.notes_monica_md_strikethrough),
    QUOTE(Icons.Default.FormatQuote, R.string.notes_monica_md_quote),
    CODE_BLOCK(Icons.Default.Code, R.string.notes_monica_md_code_block),
    DIVIDER(Icons.Default.HorizontalRule, R.string.notes_monica_md_divider),
}

fun applyMarkdownToolbarAction(
    value: TextFieldValue,
    action: MarkdownToolbarAction,
): TextFieldValue = when (action) {
    MarkdownToolbarAction.BULLET_LIST -> prefixLines(value, "- ")
    MarkdownToolbarAction.CHECKBOX -> prefixLines(value, "- [ ] ")
    MarkdownToolbarAction.HEADING -> cycleHeadingPrefix(value)
    MarkdownToolbarAction.BOLD -> wrapSelection(value, "**", "**")
    MarkdownToolbarAction.ITALIC -> wrapSelection(value, "*", "*")
    MarkdownToolbarAction.UNDERLINE -> wrapSelection(value, "<u>", "</u>")
    MarkdownToolbarAction.STRIKETHROUGH -> wrapSelection(value, "~~", "~~")
    MarkdownToolbarAction.QUOTE -> prefixLines(value, "> ")
    MarkdownToolbarAction.CODE_BLOCK -> wrapCodeBlock(value)
    MarkdownToolbarAction.DIVIDER -> insertDivider(value)
}

private fun wrapSelection(
    value: TextFieldValue,
    prefix: String,
    suffix: String,
): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(start, text.length)
    val selected = text.substring(start, end)
    val before = text.substring(0, start)
    val after = text.substring(end)
    val nextText = "$before$prefix$selected$suffix$after"
    val nextSelection = if (start == end) {
        val cursor = start + prefix.length
        TextRange(cursor, cursor)
    } else {
        TextRange(start + prefix.length, end + prefix.length)
    }
    return value.copy(text = nextText, selection = nextSelection)
}

private fun prefixLines(
    value: TextFieldValue,
    prefix: String,
): TextFieldValue {
    val text = value.text
    val selStart = value.selection.min.coerceIn(0, text.length)
    val selEnd = value.selection.max.coerceIn(selStart, text.length)
    val lineStart = text.lastIndexOf('\n', startIndex = (selStart - 1).coerceAtLeast(0))
        .let { if (selStart == 0 || it < 0) 0 else it + 1 }
    val lineEnd = text.indexOf('\n', startIndex = selEnd).let { if (it < 0) text.length else it }
    val block = text.substring(lineStart, lineEnd)
    val lines = block.split('\n')
    val allPrefixed = lines.all { it.startsWith(prefix) }
    val transformed = lines.joinToString("\n") { line ->
        if (allPrefixed) line.removePrefix(prefix) else "$prefix$line"
    }
    val nextText = text.substring(0, lineStart) + transformed + text.substring(lineEnd)
    val cursorEnd = lineStart + transformed.length
    return value.copy(text = nextText, selection = TextRange(cursorEnd, cursorEnd))
}

private fun cycleHeadingPrefix(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val selStart = value.selection.min.coerceIn(0, text.length)
    val lineStart = text.lastIndexOf('\n', startIndex = (selStart - 1).coerceAtLeast(0))
        .let { if (selStart == 0 || it < 0) 0 else it + 1 }
    val lineEnd = text.indexOf('\n', startIndex = selStart).let { if (it < 0) text.length else it }
    val line = text.substring(lineStart, lineEnd)
    val updatedLine = when {
        line.startsWith("### ") -> line.removePrefix("### ")
        line.startsWith("## ") -> "### ${line.removePrefix("## ")}"
        line.startsWith("# ") -> "## ${line.removePrefix("# ")}"
        else -> "## $line"
    }
    val nextText = text.substring(0, lineStart) + updatedLine + text.substring(lineEnd)
    val cursor = lineStart + updatedLine.length
    return value.copy(text = nextText, selection = TextRange(cursor, cursor))
}

private fun wrapCodeBlock(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(start, text.length)
    val selected = text.substring(start, end)
    val leadingNewline = if (start > 0 && text[start - 1] != '\n') "\n" else ""
    val trailingNewline = if (end < text.length && text[end] != '\n') "\n" else ""
    val inserted = if (selected.isEmpty()) {
        "${leadingNewline}```\n\n```$trailingNewline"
    } else {
        "${leadingNewline}```\n$selected\n```$trailingNewline"
    }
    val nextText = text.substring(0, start) + inserted + text.substring(end)
    val cursor = start + leadingNewline.length + 4 + selected.length
    return value.copy(text = nextText, selection = TextRange(cursor, cursor))
}

private fun insertDivider(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(start, text.length)
    val leading = if (start > 0 && text[start - 1] != '\n') "\n" else ""
    val inserted = "${leading}---\n"
    val nextText = text.substring(0, start) + inserted + text.substring(end)
    val cursor = start + inserted.length
    return value.copy(text = nextText, selection = TextRange(cursor, cursor))
}

@Composable
internal fun MarkdownQuickToolbar(
    enabled: Boolean,
    onAction: (MarkdownToolbarAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MarkdownToolbarAction.entries.forEach { action ->
                IconButton(
                    enabled = enabled,
                    onClick = { onAction(action) },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = stringResource(action.labelRes),
                        tint = if (enabled) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun NoteEditorBottomDock(
    toolbarEnabled: Boolean,
    canSave: Boolean,
    onToolbarAction: (MarkdownToolbarAction) -> Unit,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MarkdownQuickToolbar(
            enabled = toolbarEnabled,
            onAction = onToolbarAction,
            modifier = Modifier.weight(1f),
        )
        FloatingActionButton(
            onClick = { if (canSave) onSaveClick() },
            shape = RoundedCornerShape(18.dp),
            containerColor = if (canSave) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            contentColor = if (canSave) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            },
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = if (canSave) 4.dp else 0.dp,
            ),
            modifier = Modifier.size(56.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(R.string.notes_monica_editor_save),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
