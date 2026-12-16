package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.model.CustomIconMeta
import dev.tedbin.vetra.core.model.GroupSummary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryEditTopBar(
    isEditing: Boolean,
    isSaving: Boolean,
    isLoadingExisting: Boolean,
    isFavorite: Boolean = false,
    onCancel: () -> Unit,
    onToggleFavorite: () -> Unit = {},
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
        ),
        navigationIcon = {
            IconButton(
                enabled = !isSaving,
                onClick = onCancel,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(VetraIcons.Back, contentDescription = stringResource(R.string.edit_cancel))
            }
        },
        title = {
            Text(
                text = stringResource(if (isEditing) R.string.edit_edit_entry else R.string.edit_new_entry),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        },
        actions = {
            if (!isLoadingExisting) {
                IconButton(
                    enabled = !isSaving,
                    onClick = onToggleFavorite,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(R.string.detail_toggle_favorite),
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

@Composable
internal fun EntryEditSaveFab(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val policy = LocalVetraVisualPolicy.current
    val isSolidFallback = policy.isSolidSurfaceForced || policy.isPowerSaveMode
    val shape = RoundedCornerShape(24.dp)
    val containerColor = if (isSolidFallback) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    }
    val contentColor = if (isSolidFallback) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderStroke = if (isSolidFallback) VetraM3eTokens.chromeBorderStroke() else monicaFrostedCardBorder()
    ExtendedFloatingActionButton(
        onClick = { if (enabled) onClick() },
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = if (isSolidFallback) 6.dp else 0.dp,
            pressedElevation = if (isSolidFallback) 8.dp else 0.dp,
        ),
        icon = { Icon(Icons.Default.Save, contentDescription = null) },
        text = { Text(stringResource(R.string.edit_save)) },
        modifier = modifier
            .navigationBarsPadding()
            .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryEditAddContentSheet(
    addableBlocks: List<EntryContentBlock>,
    onSelectBlock: (EntryContentBlock) -> Unit,
    onDismiss: () -> Unit,
    onOpenExpiryPicker: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val totalCount = addableBlocks.size + if (onOpenExpiryPicker != null) 1 else 0
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VetraM3eTokens.modalSurfaceContainerColor(),
        shape = RoundedCornerShape(topStart = VetraM3eTokens.ModalSheetTopRadius, topEnd = VetraM3eTokens.ModalSheetTopRadius),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.edit_add_content_sheet_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            if (totalCount == 0) {
                Text(
                    text = stringResource(R.string.edit_add_content_all_added),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            } else {
                VetraConnectedCardGroup(horizontalPadding = 0.dp) {
                    addableBlocks.forEachIndexed { idx, block ->
                        VetraConnectedCard(index = idx, count = totalCount, onClick = { onSelectBlock(block); onDismiss() }) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text(stringResource(block.labelRes()), style = MaterialTheme.typography.bodyLarge)
                                Icon(VetraIcons.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    if (onOpenExpiryPicker != null) {
                        VetraConnectedCard(index = addableBlocks.size, count = totalCount, onClick = { onDismiss(); onOpenExpiryPicker() }) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text(stringResource(R.string.edit_expiry_label), style = MaterialTheme.typography.bodyLarge)
                                Icon(VetraIcons.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryIconPickerDialog(
    selectedIconKey: String?,
    availableCustomIcons: List<CustomIconMeta>,
    onSelectIconKey: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.edit_select_icon),
        icon = VetraIcons.Palette,
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.edit_cancel))
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            EntryIconPickerRow(
                selectedIconKey = selectedIconKey,
                onSelectIconKey = { key ->
                    onSelectIconKey(key)
                    onDismiss()
                },
                availableCustomIcons = availableCustomIcons,
            )
        }
    }
}

@Composable
internal fun EntryTotpQrInputRow(
    totpState: TextFieldState,
    errorText: String? = null,
    enabled: Boolean,
    isScreenRecordingActive: Boolean,
    onOpenScanner: () -> Unit,
) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            VetraSecurePasswordField(
                state = totpState,
                label = stringResource(R.string.edit_totp_label),
                errorText = errorText,
                enabled = enabled,
                isScreenRecordingActive = isScreenRecordingActive,
                imeAction = ImeAction.Next,
                onKeyboardAction = { focus.moveFocus(FocusDirection.Down) },
                revealLabel = stringResource(R.string.detail_reveal),
                hideLabel = stringResource(R.string.detail_hide),
                modifier = Modifier.weight(1f).bringIntoViewOnFocus(),
            )
        }
        IconButton(
            enabled = enabled,
            onClick = onOpenScanner,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(
                VetraIcons.QrCode,
                contentDescription = stringResource(R.string.edit_scan_qr),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun EntryEditDiscardChangesDialog(
    onConfirmDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onKeepEditing,
        title = stringResource(R.string.edit_discard_title),
        icon = VetraActionIcons.Warning,
        confirmButton = {
            Button(
                onClick = onConfirmDiscard,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.edit_discard_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.edit_discard_keep))
            }
        },
    ) {
        Text(stringResource(R.string.edit_discard_message), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun EntryEditSheets(
    showGeneratorSheet: Boolean,
    showTotpQrSheet: Boolean,
    passwordState: TextFieldState,
    totpState: TextFieldState,
    isScreenRecordingActive: Boolean,
    onBeforeLaunchExternalPicker: () -> Unit,
    onExternalPickerLaunchFailed: () -> Unit,
    onTotpScanned: () -> Unit,
    onDismissGenerator: () -> Unit,
    onDismissTotpQr: () -> Unit,
) {
    if (showGeneratorSheet) {
        GeneratorSheet(targetState = passwordState, isScreenRecordingActive = isScreenRecordingActive, onDismiss = onDismissGenerator)
    }
    if (showTotpQrSheet) {
        QrScannerSheet(
            isScreenRecordingActive = isScreenRecordingActive,
            statusMessage = null,
            errorMessage = null,
            onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
            onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            onSubmitUri = { chars ->
                val text = String(chars).trim()
                chars.fill('\u0000')
                if (text.isNotEmpty()) {
                    totpState.setTextAndPlaceCursorAtEnd(text)
                    onTotpScanned()
                }
                onDismissTotpQr()
            },
            onDismiss = onDismissTotpQr,
        )
    }
}

@Composable
internal fun EntryEditGroupSelectorRow(
    availableGroups: List<GroupSummary>,
    selectedGroupUuid: String,
    onSelectGroup: (String) -> Unit,
) {
    val selectableGroups = availableGroups.filter { !it.isRecycleBin }
    if (selectableGroups.isEmpty()) return
    var menuExpanded by remember { mutableStateOf(false) }
    val selectedName = selectableGroups.firstOrNull { it.uuid == selectedGroupUuid }?.name ?: selectableGroups.first().name

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = null,
            modifier = Modifier.fillMaxWidth().clickable(enabled = selectableGroups.size > 1) { menuExpanded = true },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.edit_save_to_group), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selectedName, style = MaterialTheme.typography.bodyMedium)
                }
                if (selectableGroups.size > 1) {
                    Icon(
                        imageVector = if (menuExpanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            selectableGroups.forEach { group ->
                DropdownMenuItem(text = { Text(group.name) }, onClick = { onSelectGroup(group.uuid); menuExpanded = false })
            }
        }
    }
}
