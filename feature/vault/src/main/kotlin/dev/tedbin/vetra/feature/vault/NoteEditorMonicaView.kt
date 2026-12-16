package dev.tedbin.vetra.feature.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraScreenRecordingBanner
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.GroupSummary

@Composable
fun MonicaNoteEditorView(
    isEditing: Boolean,
    title: String,
    onTitleChange: (String) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    tagsCsv: String,
    onTagsCsvChange: (String) -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    availableGroups: List<GroupSummary> = emptyList(),
    selectedGroupUuid: String = "",
    onSelectGroup: ((String) -> Unit)? = null,
    isSaving: Boolean = false,
    isScreenRecordingActive: Boolean = false,
    errorMessage: String? = null,
    onBackClick: () -> Unit,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val focusManager = LocalFocusManager.current
    var isFullScreen by rememberSaveable { mutableStateOf(false) }
    var isPreviewMode by rememberSaveable { mutableStateOf(false) }
    var editorValue by remember { mutableStateOf(TextFieldValue(notes, TextRange(notes.length))) }

    LaunchedEffect(notes) {
        if (editorValue.text != notes) {
            val clamped = editorValue.selection.end.coerceIn(0, notes.length)
            editorValue = TextFieldValue(notes, TextRange(clamped))
        }
    }

    val canSave = (title.isNotBlank() || notes.isNotBlank()) && !isSaving
    val selectableGroups = remember(availableGroups) { availableGroups.filter { !it.isRecycleBin } }
    val showGroupRow = selectableGroups.isNotEmpty() && onSelectGroup != null

    BackHandler(enabled = isFullScreen) { isFullScreen = false }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (isFullScreen) {
                    NoteExpressiveFullScreenTopBar(
                        isPreviewMode = isPreviewMode,
                        canSave = canSave,
                        onExitFullScreen = { isFullScreen = false },
                        onPreviewModeChange = { haptics.segmentTick(); isPreviewMode = it },
                        onSaveClick = onSaveClick,
                    )
                } else {
                    NoteExpressiveNormalTopBar(
                        isEditing = isEditing,
                        isFavorite = isFavorite,
                        isSaving = isSaving,
                        onBackClick = onBackClick,
                        onToggleFavorite = { haptics.segmentTick(); onToggleFavorite() },
                        onEnterFullScreen = { haptics.segmentTick(); isFullScreen = true },
                    )
                }
                VetraScreenRecordingBanner(visible = isScreenRecordingActive, message = stringResource(R.string.detail_screen_recording_warning))
            }
        },
        bottomBar = {
            NoteEditorBottomDock(
                toolbarEnabled = !isPreviewMode && !isSaving,
                canSave = canSave,
                onToolbarAction = { action ->
                    haptics.segmentTick()
                    val next = applyMarkdownToolbarAction(editorValue, action)
                    editorValue = next
                    onNotesChange(next.text)
                },
                onSaveClick = onSaveClick,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            errorMessage?.let { err ->
                VaultBannerCard(err, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            }

            if (isPreviewMode) {
                if (title.isNotBlank()) {
                    Text(title.trim(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                }
                if (notes.isBlank()) {
                    Text(stringResource(R.string.notes_monica_editor_preview_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    MonicaCommonMarkReaderColumn(
                        markdown = notes,
                        onToggleTaskItem = { lineIndex, checked ->
                            haptics.segmentTick()
                            val updated = toggleMarkdownTaskLine(notes, lineIndex, checked)
                            editorValue = TextFieldValue(updated, TextRange(updated.length))
                            onNotesChange(updated)
                        },
                    )
                }
            } else {
                BasicTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    enabled = !isSaving,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (title.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.notes_monica_editor_title_hint),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                )
                            }
                            inner()
                        }
                    },
                )

                BasicTextField(
                    value = editorValue,
                    onValueChange = { next ->
                        editorValue = next
                        if (next.text != notes) onNotesChange(next.text)
                    },
                    enabled = !isSaving,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onBackground),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (editorValue.text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.notes_monica_editor_content_hint),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                )
                            }
                            inner()
                        }
                    },
                )
            }

            if (!isFullScreen) {
                NoteEditorConnectedMetadataBlock(
                    tagsCsv = tagsCsv,
                    onTagsCsvChange = onTagsCsvChange,
                    selectableGroups = selectableGroups,
                    selectedGroupUuid = selectedGroupUuid,
                    showGroupRow = showGroupRow,
                    enabled = !isSaving,
                    onSelectGroup = { uuid -> onSelectGroup?.invoke(uuid) },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteExpressiveNormalTopBar(
    isEditing: Boolean,
    isFavorite: Boolean,
    isSaving: Boolean,
    onBackClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEnterFullScreen: () -> Unit,
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
        ),
        navigationIcon = {
            IconButton(enabled = !isSaving, onClick = onBackClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(VetraIcons.Back, contentDescription = stringResource(R.string.edit_cancel))
            }
        },
        title = {
            Text(
                text = stringResource(if (isEditing) R.string.notes_monica_editor_edit_title else R.string.notes_monica_editor_new_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        },
        actions = {
            IconButton(enabled = !isSaving, onClick = onToggleFavorite, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = stringResource(R.string.detail_toggle_favorite),
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(enabled = !isSaving, onClick = onEnterFullScreen, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(Icons.Default.Fullscreen, contentDescription = stringResource(R.string.notes_monica_editor_fullscreen_enter), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteExpressiveFullScreenTopBar(
    isPreviewMode: Boolean,
    canSave: Boolean,
    onExitFullScreen: () -> Unit,
    onPreviewModeChange: (Boolean) -> Unit,
    onSaveClick: () -> Unit,
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
        navigationIcon = {
            IconButton(onClick = onExitFullScreen, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(Icons.Default.FullscreenExit, contentDescription = stringResource(R.string.notes_monica_editor_fullscreen_exit))
            }
        },
        title = {
            SingleChoiceSegmentedButtonRow {
                SegmentedButton(selected = !isPreviewMode, onClick = { onPreviewModeChange(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text(stringResource(R.string.notes_monica_editor_tab_edit), maxLines = 1)
                }
                SegmentedButton(selected = isPreviewMode, onClick = { onPreviewModeChange(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text(stringResource(R.string.notes_monica_editor_tab_preview), maxLines = 1)
                }
            }
        },
        actions = {
            IconButton(enabled = canSave, onClick = onSaveClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = stringResource(R.string.notes_monica_editor_save),
                    tint = if (canSave) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun NoteEditorConnectedMetadataBlock(
    tagsCsv: String,
    onTagsCsvChange: (String) -> Unit,
    selectableGroups: List<GroupSummary>,
    selectedGroupUuid: String,
    showGroupRow: Boolean,
    enabled: Boolean,
    onSelectGroup: (String) -> Unit,
) {
    val tagsShape = if (showGroupRow) RoundedCornerShape(20.dp, 20.dp, 6.dp, 6.dp) else RoundedCornerShape(20.dp)
    val groupShape = RoundedCornerShape(6.dp, 6.dp, 20.dp, 20.dp)
    val tagsCd = stringResource(R.string.notes_monica_editor_tags_cd)

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Surface(shape = tagsShape, color = monicaFrostedCardColors(), border = monicaFrostedCardBorder(), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Tag, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                }
                BasicTextField(
                    value = tagsCsv,
                    onValueChange = onTagsCsvChange,
                    enabled = enabled,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f).semantics { contentDescription = tagsCd },
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (tagsCsv.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.notes_monica_editor_tags_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
        }

        if (showGroupRow) {
            var groupMenuExpanded by remember { mutableStateOf(false) }
            val selectedGroupName = selectableGroups.firstOrNull { it.uuid == selectedGroupUuid }?.name ?: selectableGroups.first().name
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = groupShape,
                    color = monicaFrostedCardColors(),
                    border = monicaFrostedCardBorder(),
                    modifier = Modifier.fillMaxWidth().clip(groupShape).clickable(enabled = enabled && selectableGroups.size > 1) { groupMenuExpanded = true },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.edit_save_to_group), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(selectedGroupName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (selectableGroups.size > 1) {
                            Icon(
                                imageVector = if (groupMenuExpanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                DropdownMenu(expanded = groupMenuExpanded, onDismissRequest = { groupMenuExpanded = false }) {
                    selectableGroups.forEach { group ->
                        DropdownMenuItem(text = { Text(group.name) }, onClick = { onSelectGroup(group.uuid); groupMenuExpanded = false })
                    }
                }
            }
        }
    }
}
