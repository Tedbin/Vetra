package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors

/**
 * Structured multi-URL rows + Linked Apps selector backed by [AppSelectorDialog].
 */
@Composable
internal fun EntryEditStructuredUrlsAndAppsEditor(
    urlsMultiline: String,
    onUrlsChange: (String) -> Unit,
    enabled: Boolean,
    androidAppsMultiline: String = "",
    onAndroidAppsChange: ((String) -> Unit)? = null,
) {
    val fieldColors = entryEditBorderlessFieldColors()
    val urlRows = remember {
        mutableStateListOf<String>().apply {
            val initial = urlsMultiline.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            if (initial.isEmpty()) add("") else addAll(initial)
        }
    }
    var showAppPicker by remember { mutableStateOf(false) }

    fun syncUrlsToParent() {
        onUrlsChange(urlRows.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"))
    }

    val linkedPackages = remember(androidAppsMultiline) {
        androidAppsMultiline.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                urlRows.forEachIndexed { index, urlValue ->
                    OutlinedTextField(
                        value = urlValue,
                        onValueChange = { updated ->
                            urlRows[index] = updated
                            syncUrlsToParent()
                        },
                        label = { Text(stringResource(R.string.edit_url_item_label, index + 1)) },
                        placeholder = { Text(stringResource(R.string.edit_url_placeholder)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        trailingIcon = if (urlRows.size > 1 || urlValue.isNotBlank()) {
                            {
                                IconButton(
                                    enabled = enabled,
                                    onClick = {
                                        if (urlRows.size > 1) {
                                            urlRows.removeAt(index)
                                        } else {
                                            urlRows[0] = ""
                                        }
                                        syncUrlsToParent()
                                    },
                                    modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp),
                                ) {
                                    Icon(
                                        imageVector = VetraActionIcons.Delete,
                                        contentDescription = stringResource(R.string.edit_remove_url_desc),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        enabled = enabled,
                        shape = editorFieldShape(index = index, count = urlRows.size),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewOnFocus(),
                    )
                }
            }
            OutlinedButton(
                enabled = enabled,
                onClick = { urlRows.add("") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp),
            ) {
                Icon(VetraIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.edit_add_url_action),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }

        if (onAndroidAppsChange != null) {
            LinkedAppsEditorSection(
                linkedPackages = linkedPackages,
                enabled = enabled,
                onRemovePackage = { pkg ->
                    onAndroidAppsChange(linkedPackages.filterNot { it == pkg }.joinToString("\n"))
                },
                onOpenAppPicker = { showAppPicker = true },
            )
        }
    }

    if (showAppPicker && onAndroidAppsChange != null) {
        AppSelectorDialog(
            selectedPackages = linkedPackages.toSet(),
            onSelectPackage = { pkg ->
                val updated = (linkedPackages + pkg).distinct()
                onAndroidAppsChange(updated.joinToString("\n"))
            },
            onDismiss = { showAppPicker = false },
        )
    }
}

@Composable
private fun LinkedAppsEditorSection(
    linkedPackages: List<String>,
    enabled: Boolean,
    onRemovePackage: (String) -> Unit,
    onOpenAppPicker: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.edit_linked_apps_label),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
                modifier = Modifier.padding(start = 4.dp),
            )
            FilledTonalButton(
                enabled = enabled,
                onClick = onOpenAppPicker,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.edit_pick_app_action),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }

        linkedPackages.forEach { pkg ->
            val resolved = remember(pkg, context) {
                runCatching {
                    val pm = context.packageManager
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    val label = pm.getApplicationLabel(appInfo).toString().takeIf { it.isNotBlank() } ?: pkg
                    val icon = loadInstalledAppIconSafe(context, pkg)
                    label to icon
                }.getOrElse { pkg to null }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = monicaFrostedCardColors(),
                border = monicaFrostedCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val iconBitmap = resolved.second
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = resolved.first,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp)),
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = scheme.secondaryContainer,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Apps,
                                    contentDescription = null,
                                    tint = scheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = resolved.first,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        VetraForceLtr {
                            Text(
                                text = pkg,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        enabled = enabled,
                        onClick = { onRemovePackage(pkg) },
                        modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp),
                    ) {
                        Icon(
                            imageVector = VetraActionIcons.Delete,
                            contentDescription = stringResource(R.string.edit_app_remove_desc),
                            tint = scheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
