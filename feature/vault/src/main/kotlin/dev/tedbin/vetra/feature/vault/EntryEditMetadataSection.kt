package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.model.EntryKind

@Composable
internal fun EditorSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp).semantics { heading() },
    )
}

internal fun editorFieldShape(@Suppress("UNUSED_PARAMETER") index: Int, @Suppress("UNUSED_PARAMETER") count: Int): RoundedCornerShape =
    RoundedCornerShape(14.dp)

@Composable
internal fun entryEditBorderlessFieldColors(): TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = scheme.surfaceContainerLowest.copy(alpha = 0.85f),
        unfocusedContainerColor = scheme.surfaceContainerLowest.copy(alpha = 0.65f),
        disabledContainerColor = scheme.surfaceContainerLow,
        errorContainerColor = scheme.surfaceContainerLowest.copy(alpha = 0.85f),
        focusedBorderColor = scheme.primary,
        unfocusedBorderColor = scheme.outlineVariant.copy(alpha = 0.7f),
        disabledBorderColor = scheme.outlineVariant.copy(alpha = 0.35f),
        errorBorderColor = scheme.error,
    )
}

internal fun entryContentBlockIcon(block: EntryContentBlock): ImageVector = when (block) {
    EntryContentBlock.CREDENTIALS -> VetraIcons.Key
    EntryContentBlock.TOTP -> VetraIcons.Authenticator
    EntryContentBlock.URLS -> VetraExtraIcons.Globe
    EntryContentBlock.NOTES -> VetraActionIcons.Description
    EntryContentBlock.CUSTOM_FIELDS -> VetraActionIcons.Badge
}

@Composable
internal fun MonicaEditSectionCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            }
            content()
        }
    }
}

@Composable
internal fun EntryEditTitleAvatarCard(
    title: String,
    onTitleChange: (String) -> Unit,
    titleErrorText: String?,
    urls: List<String>,
    selectedKind: EntryKind,
    selectedIconKey: String?,
    customAvatarBitmap: ImageBitmap?,
    enabled: Boolean,
    onOpenIconPicker: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val selectIconDesc = stringResource(R.string.edit_select_icon)
    Surface(shape = RoundedCornerShape(24.dp), color = monicaFrostedCardColors(), border = monicaFrostedCardBorder(), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onOpenIconPicker).semantics { contentDescription = selectIconDesc }) {
                if (customAvatarBitmap != null) {
                    Image(bitmap = customAvatarBitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)))
                } else {
                    VaultThreeTierEntryAvatar(
                        title = title.ifBlank { "?" }, urls = urls,
                        iconKey = selectedIconKey, fallbackIcon = entryKindFallbackIcon(selectedKind), size = 56.dp, cornerRadius = 16.dp,
                    )
                }
            }
            OutlinedTextField(
                value = title, onValueChange = onTitleChange, label = { Text(stringResource(R.string.edit_title_label)) },
                leadingIcon = { Icon(Icons.Default.Label, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                isError = titleErrorText != null, supportingText = titleErrorText?.let { msg -> { Text(msg) } },
                singleLine = true, enabled = enabled, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                shape = RoundedCornerShape(14.dp), colors = entryEditBorderlessFieldColors(), modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
    }
}

@Composable
internal fun CollapsibleEditSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dur = if (isVetraReducedMotionEnabled) 0 else VetraMotionTokens.SHARED_AXIS_DURATION_MS
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onToggle).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(if (expanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(dur)) + fadeIn(tween(dur)),
            exit = shrinkVertically(tween(dur)) + fadeOut(tween(dur)),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@Composable
internal fun EntryEditMetadataSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    tagsCsv: String,
    onTagsChange: (String) -> Unit,
    expiryDaysOption: Int,
    onSelectExpiryDays: (Int) -> Unit,
    enabled: Boolean,
    customExpiryEpochSec: Long? = null,
    onOpenCustomDatePicker: (() -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    CollapsibleEditSection(title = stringResource(R.string.edit_section_advanced), expanded = expanded, onToggle = onToggle) {
        OutlinedTextField(
            value = tagsCsv, onValueChange = onTagsChange, label = { Text(stringResource(R.string.detail_tags)) },
            leadingIcon = { Icon(Icons.Default.Label, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            singleLine = true, enabled = enabled, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            shape = RoundedCornerShape(24.dp), colors = entryEditBorderlessFieldColors(), modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        EntryExpirySelectorRow(expiryDaysOption, onSelectExpiryDays, customExpiryEpochSec, onOpenCustomDatePicker)
    }
}

@Composable
internal fun EntryEditSavingFab(
    isSaving: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val policy = LocalVetraVisualPolicy.current
    val isSolidFallback = policy.isSolidSurfaceForced || policy.isPowerSaveMode
    val shape = RoundedCornerShape(24.dp)
    val containerColor = if (isSolidFallback) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    val contentColor = if (isSolidFallback) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val borderStroke = if (isSolidFallback) VetraM3eTokens.chromeBorderStroke() else monicaFrostedCardBorder()
    ExtendedFloatingActionButton(
        onClick = { if (!isSaving) onClick() },
        shape = shape, containerColor = containerColor, contentColor = contentColor,
        elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = if (isSolidFallback) 6.dp else 0.dp,
            pressedElevation = if (isSolidFallback) 8.dp else 0.dp,
        ),
        icon = {
            if (isSaving) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = contentColor)
            else Icon(Icons.Default.Save, contentDescription = null)
        },
        text = { Text(stringResource(if (isSaving) R.string.edit_saving else R.string.edit_save)) },
        modifier = modifier.navigationBarsPadding().then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier),
    )
}

@Composable
internal fun EntryEditLoadErrorState(
    errorMessage: String?,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(VetraActionIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp))
            Text(stringResource(R.string.edit_load_existing_failed_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(errorMessage ?: stringResource(R.string.edit_load_existing_failed_message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.edit_cancel)) }
                Button(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.edit_load_existing_retry)) }
            }
        }
    }
}
