package dev.tedbin.vetra.feature.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.iconloader.KeePassBuiltinIcons
import dev.tedbin.vetra.core.model.CustomIconMeta
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_CUSTOM_ICON_DIM_PX = 128

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryIconPickerRow(
    selectedIconKey: String?,
    onSelectIconKey: (String) -> Unit,
    availableCustomIcons: List<CustomIconMeta> = emptyList(),
) {
    var showAllBuiltin by remember { mutableStateOf(false) }
    val allBuiltin = remember { KeePassBuiltinIcons.all() }
    val quickIds = remember { listOf(0, 1, 9, 13, 19, 29, 37, 39, 44, 48, 52, 66) }
    val visibleIcons = if (showAllBuiltin) allBuiltin else quickIds.mapNotNull { KeePassBuiltinIcons.findById(it) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(stringResource(R.string.edit_icon_picker), style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = { showAllBuiltin = !showAllBuiltin }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (showAllBuiltin) stringResource(R.string.edit_icon_show_less) else stringResource(R.string.edit_icon_show_all, allBuiltin.size))
            }
        }
        visibleIcons.chunked(4).forEach { rowMetas ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                rowMetas.forEach { meta ->
                    val key = meta.id.toString()
                    val selected = selectedIconKey == key
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable { onSelectIconKey(key) },
                    ) {
                        Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                            Text(text = meta.glyph, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = meta.label.substringBefore(' ').take(8), style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                repeat(4 - rowMetas.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
        if (availableCustomIcons.isNotEmpty()) {
            Text(stringResource(R.string.edit_icon_custom_section), style = MaterialTheme.typography.labelSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                availableCustomIcons.forEach { icon ->
                    val key = "custom:${icon.uuid}"
                    FilterChip(selected = selectedIconKey == key, onClick = { onSelectIconKey(key) }, label = { Text(icon.name?.take(12) ?: icon.uuid.take(8)) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryEditMonicaIconPickerDialog(
    selectedIconKey: String?,
    availableCustomIcons: List<CustomIconMeta>,
    importedCustomIcons: Map<String, ByteArray>,
    customIconBytesProvider: ((String) -> ByteArray?)? = null,
    onSelectIconKey: (String?) -> Unit,
    onClearIcon: () -> Unit,
    onImportCustomIcon: (uuid: String, pngBytes: ByteArray) -> Unit,
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var showAllBuiltin by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf(false) }
    val allBuiltin = remember { KeePassBuiltinIcons.all() }
    val quickIds = remember { listOf(0, 1, 9, 13, 19, 29, 37, 39, 44, 48, 52, 66) }
    val visibleIcons = if (showAllBuiltin) allBuiltin else quickIds.mapNotNull { KeePassBuiltinIcons.findById(it) }

    val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pngBytes = decodeAndScaleIconToPngBytes(context, uri)
        if (pngBytes != null) {
            importError = false
            val newUuid = UUID.randomUUID().toString()
            onImportCustomIcon(newUuid, pngBytes)
            onSelectIconKey("custom:$newUuid")
            onDismiss()
        } else {
            importError = true
        }
    }

    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.edit_select_icon),
        icon = VetraIcons.Palette,
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.edit_cancel)) }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        onBeforeLaunchExternalPicker()
                        runCatching { imagePickerLauncher.launch("image/*") }.onFailure { onExternalPickerLaunchFailed() }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(VetraActionIcons.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.edit_icon_import_image), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(
                    onClick = { onClearIcon(); onDismiss() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(VetraIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.edit_icon_clear), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
                }
            }

            if (importError) {
                Text(stringResource(R.string.edit_icon_import_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            val mergedCustomEntries = remember(availableCustomIcons, importedCustomIcons) {
                val map = LinkedHashMap<String, Pair<String, ByteArray?>>()
                importedCustomIcons.forEach { (uuid, bytes) -> map[uuid] = "" to bytes }
                availableCustomIcons.forEach { meta ->
                    val existing = map[meta.uuid]
                    map[meta.uuid] = (meta.name?.take(12) ?: meta.uuid.take(8)) to (existing?.second ?: customIconBytesProvider?.invoke(meta.uuid))
                }
                map.entries.toList()
            }

            if (mergedCustomEntries.isNotEmpty()) {
                Text(stringResource(R.string.edit_icon_custom_section), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    mergedCustomEntries.forEach { (uuid, nameAndBytes) ->
                        val key = "custom:$uuid"
                        val label = nameAndBytes.first.ifBlank { stringResource(R.string.edit_icon_imported_label) }
                        val thumb = remember(nameAndBytes.second) { decodeBytesToImageBitmap(nameAndBytes.second) }
                        CustomIconTile(label = label, bitmap = thumb, selected = selectedIconKey == key) { onSelectIconKey(key); onDismiss() }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.edit_icon_picker), style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = { showAllBuiltin = !showAllBuiltin }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (showAllBuiltin) stringResource(R.string.edit_icon_show_less) else stringResource(R.string.edit_icon_show_all, allBuiltin.size))
                }
            }

            visibleIcons.chunked(4).forEach { rowMetas ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                    rowMetas.forEach { meta ->
                        val key = meta.id.toString()
                        val selected = selectedIconKey == key || (selectedIconKey == null && meta.id == 0)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectIconKey(key); onDismiss() }
                                .semantics { contentDescription = meta.label; role = Role.Button },
                        ) {
                            Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                                Text(text = meta.glyph, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = meta.label.substringBefore(' ').take(8), style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    repeat(4 - rowMetas.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CustomIconTile(label: String, bitmap: ImageBitmap?, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .semantics { contentDescription = label; role = Role.Button },
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (bitmap != null) {
                Image(bitmap = bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)))
            } else {
                Icon(VetraIcons.Palette, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun decodeBytesToImageBitmap(bytes: ByteArray?): ImageBitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
}

private fun decodeAndScaleIconToPngBytes(context: Context, uri: Uri): ByteArray? = runCatching {
    val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
    val maxDim = max(decoded.width, decoded.height)
    val scaled = if (maxDim > MAX_CUSTOM_ICON_DIM_PX && maxDim > 0) {
        val ratio = MAX_CUSTOM_ICON_DIM_PX.toFloat() / maxDim.toFloat()
        Bitmap.createScaledBitmap(decoded, (decoded.width * ratio).roundToInt().coerceAtLeast(1), (decoded.height * ratio).roundToInt().coerceAtLeast(1), true)
            .also { if (it !== decoded) decoded.recycle() }
    } else decoded
    try {
        ByteArrayOutputStream().use { out -> if (!scaled.compress(Bitmap.CompressFormat.PNG, 100, out)) null else out.toByteArray() }
    } finally {
        scaled.recycle()
    }
}.getOrNull()
