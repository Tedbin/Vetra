package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.CustomIconMeta
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.VaultTemplateContract

@Composable
internal fun EntryEditKindChipsRow(
    selectedKind: EntryKind,
    isFavorite: Boolean,
    onSelectKind: (EntryKind) -> Unit,
    onToggleFavorite: () -> Unit,
    templateSubtype: String? = null,
    onSelectTemplateSubtype: ((String?) -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            EntryKind.Login to R.string.vault_kind_login,
            EntryKind.TotpOnly to R.string.vault_kind_totp,
            EntryKind.Passkey to R.string.vault_kind_passkey,
            EntryKind.SteamGuard to R.string.vault_kind_steam,
            EntryKind.BankCard to R.string.vault_kind_card,
            EntryKind.IdentityDoc to R.string.vault_kind_identity,
            EntryKind.SecureNote to R.string.vault_kind_note,
        ).forEach { (kind, labelRes) ->
            FilterChip(
                selected = selectedKind == kind && templateSubtype == null,
                onClick = { onSelectTemplateSubtype?.invoke(null); onSelectKind(kind) },
                label = { Text(stringResource(labelRes)) },
            )
        }
        if (onSelectTemplateSubtype != null) {
            FilterChip(
                selected = selectedKind == EntryKind.Login && templateSubtype == VaultTemplateContract.TEMPLATE_SSH,
                onClick = { onSelectKind(EntryKind.Login); onSelectTemplateSubtype(VaultTemplateContract.TEMPLATE_SSH) },
                label = { Text(stringResource(R.string.edit_kind_ssh)) },
            )
            FilterChip(
                selected = selectedKind == EntryKind.Login && templateSubtype == VaultTemplateContract.TEMPLATE_WIFI,
                onClick = { onSelectKind(EntryKind.Login); onSelectTemplateSubtype(VaultTemplateContract.TEMPLATE_WIFI) },
                label = { Text(stringResource(R.string.edit_kind_wifi)) },
            )
        }
        val favLabel = stringResource(R.string.detail_toggle_favorite)
        FilterChip(
            selected = isFavorite, onClick = onToggleFavorite,
            label = { Icon(if (isFavorite) VetraIcons.Star else VetraExtraIcons.StarOutline, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier.semantics { contentDescription = favLabel },
        )
    }
}

@Composable
internal fun EntryEditLoginCredentialsFields(
    isEditing: Boolean,
    isSaving: Boolean,
    isScreenRecordingActive: Boolean,
    username: String,
    onUsernameChange: (String) -> Unit,
    passwordState: TextFieldState,
    onOpenGenerator: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = username, onValueChange = onUsernameChange, label = { Text(stringResource(R.string.detail_username)) },
        singleLine = true, enabled = !isSaving, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        VetraSecurePasswordField(
            state = passwordState,
            label = if (!isEditing) {
                stringResource(R.string.detail_password)
            } else {
                "${stringResource(R.string.detail_password)} (${stringResource(R.string.edit_password_hint)})"
            },
            enabled = !isSaving,
            isScreenRecordingActive = isScreenRecordingActive,
            showStrengthMeter = true,
            imeAction = ImeAction.Next,
            onKeyboardAction = { focusManager.moveFocus(FocusDirection.Down) },
            revealLabel = stringResource(R.string.detail_reveal),
            hideLabel = stringResource(R.string.detail_hide),
            modifier = Modifier.bringIntoViewOnFocus(),
            trailingAction = {
                IconButton(enabled = !isSaving, onClick = onOpenGenerator) {
                    Icon(VetraExtraIcons.AutoAwesome, contentDescription = stringResource(R.string.gen_dialog_title), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            },
        )
    }
}

@Composable
internal fun EntryEditTotpBlockFields(
    isSaving: Boolean,
    isScreenRecordingActive: Boolean,
    totpState: TextFieldState,
    totpErrorText: String?,
    hasExistingTotp: Boolean,
    clearExistingTotp: Boolean,
    onToggleClearTotp: () -> Unit,
    onOpenScanner: () -> Unit,
) {
    EntryTotpQrInputRow(totpState, totpErrorText, !isSaving && !clearExistingTotp, isScreenRecordingActive, onOpenScanner)
    if (hasExistingTotp) {
        FilterChip(selected = clearExistingTotp, onClick = onToggleClearTotp, label = { Text(stringResource(R.string.edit_clear_totp)) })
    }
}

@Composable
internal fun EntryEditUrlsBlockFields(
    urlsMultiline: String,
    onUrlsChange: (String) -> Unit,
    enabled: Boolean,
    androidAppsMultiline: String = "",
    onAndroidAppsChange: ((String) -> Unit)? = null,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        OutlinedTextField(
            value = urlsMultiline, onValueChange = onUrlsChange, label = { Text(stringResource(R.string.detail_urls)) },
            placeholder = { Text(stringResource(R.string.edit_urls_multiline_hint)) }, enabled = enabled, minLines = 2,
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        if (onAndroidAppsChange != null) {
            OutlinedTextField(
                value = androidAppsMultiline, onValueChange = onAndroidAppsChange, label = { Text(stringResource(R.string.edit_android_apps_label)) },
                placeholder = { Text(stringResource(R.string.edit_android_apps_hint)) }, enabled = enabled, minLines = 1,
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
            )
        }
    }
}

@Composable
internal fun EntryEditNotesBlockFields(
    isSecureNote: Boolean,
    noteMarkdown: Boolean,
    onNoteMarkdownChange: (Boolean) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    enabled: Boolean,
) {
    var previewMarkdown by remember(isSecureNote) { mutableStateOf(false) }
    if (isSecureNote) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !noteMarkdown,
                onClick = { onNoteMarkdownChange(false); previewMarkdown = false },
                label = { Text(stringResource(R.string.note_format_plain)) },
            )
            FilterChip(
                selected = noteMarkdown && !previewMarkdown,
                onClick = { onNoteMarkdownChange(true); previewMarkdown = false },
                label = { Text(stringResource(R.string.note_format_markdown)) },
            )
            if (noteMarkdown) {
                FilterChip(
                    selected = previewMarkdown,
                    onClick = { previewMarkdown = !previewMarkdown },
                    label = { Text(stringResource(if (previewMarkdown) R.string.note_edit_toggle else R.string.note_preview_toggle)) },
                )
            }
        }
    }
    if (isSecureNote && noteMarkdown && previewMarkdown) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = VetraM3eTokens.cardBorderStroke(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (notes.isBlank()) {
                    Text(stringResource(R.string.note_preview_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    notes.lines().forEach { rawLine ->
                        val line = rawLine.trimEnd()
                        when {
                            line.startsWith("### ") -> Text(line.removePrefix("### "), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            line.startsWith("## ") -> Text(line.removePrefix("## "), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            line.startsWith("# ") -> Text(line.removePrefix("# "), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            line.startsWith("- [x] ") || line.startsWith("- [X] ") -> Text("☑ ${line.drop(6)}", style = MaterialTheme.typography.bodyMedium)
                            line.startsWith("- [ ] ") -> Text("☐ ${line.drop(6)}", style = MaterialTheme.typography.bodyMedium)
                            line.startsWith("- ") || line.startsWith("* ") -> Text("• ${line.drop(2)}", style = MaterialTheme.typography.bodyMedium)
                            else -> Text(line, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    } else {
        OutlinedTextField(
            value = notes, onValueChange = onNotesChange, label = { Text(stringResource(R.string.detail_notes)) },
            enabled = enabled, minLines = if (isSecureNote) 7 else 3, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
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
    VetraConnectedCard(position = ConnectedCardPosition.Single, contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onToggle),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Icon(
                    imageVector = if (expanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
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
}

@Composable
internal fun EntryEditMetadataSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    tagsCsv: String,
    onTagsChange: (String) -> Unit,
    selectedIconKey: String?,
    onSelectIconKey: (String?) -> Unit,
    expiryDaysOption: Int,
    onSelectExpiryDays: (Int) -> Unit,
    enabled: Boolean,
    customExpiryEpochSec: Long? = null,
    onOpenCustomDatePicker: (() -> Unit)? = null,
    availableCustomIcons: List<CustomIconMeta> = emptyList(),
) {
    val focusManager = LocalFocusManager.current
    CollapsibleEditSection(
        title = stringResource(R.string.edit_section_advanced),
        expanded = expanded,
        onToggle = onToggle,
    ) {
        OutlinedTextField(
            value = tagsCsv, onValueChange = onTagsChange, label = { Text(stringResource(R.string.detail_tags)) },
            singleLine = true, enabled = enabled, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
        )
        EntryIconPickerRow(selectedIconKey, onSelectIconKey, availableCustomIcons)
        EntryExpirySelectorRow(expiryDaysOption, onSelectExpiryDays, customExpiryEpochSec, onOpenCustomDatePicker)
    }
}
