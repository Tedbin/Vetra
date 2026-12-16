package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors

internal enum class UrlMatchMode(val labelRes: Int) {
    BASE_DOMAIN(R.string.edit_url_match_base_domain),
    HOST(R.string.edit_url_match_host),
    STARTS_WITH(R.string.edit_url_match_starts_with),
    EXACT(R.string.edit_url_match_exact),
    REGEX(R.string.edit_url_match_regex),
    NEVER(R.string.edit_url_match_never),
}

/**
 * Structured multi-URL rows (with move up/down ordering and match-mode badge)
 * plus Linked Apps selector backed by [AppSelectorDialog].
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
    val matchModes = remember { mutableStateMapOf<Int, UrlMatchMode>() }
    var showAppPicker by remember { mutableStateOf(false) }

    fun syncUrlsToParent() {
        onUrlsChange(urlRows.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"))
    }

    fun swapUrlRows(a: Int, b: Int) {
        if (a !in urlRows.indices || b !in urlRows.indices) return
        val tmpUrl = urlRows[a]
        urlRows[a] = urlRows[b]
        urlRows[b] = tmpUrl
        val modeA = matchModes[a] ?: UrlMatchMode.BASE_DOMAIN
        val modeB = matchModes[b] ?: UrlMatchMode.BASE_DOMAIN
        matchModes[a] = modeB
        matchModes[b] = modeA
        syncUrlsToParent()
    }

    val linkedPackages = remember(androidAppsMultiline) {
        androidAppsMultiline.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            urlRows.forEachIndexed { index, urlValue ->
                val mode = matchModes[index] ?: UrlMatchMode.BASE_DOMAIN
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
                                                matchModes.remove(index)
                                            } else {
                                                urlRows[0] = ""
                                            }
                                            syncUrlsToParent()
                                        },
                                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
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
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UrlMatchModeBadge(
                            selectedMode = mode,
                            enabled = enabled,
                            onSelectMode = { matchModes[index] = it },
                        )
                        if (urlRows.size > 1) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    enabled = enabled && index > 0,
                                    onClick = { swapUrlRows(index, index - 1) },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = stringResource(R.string.edit_url_move_up_desc),
                                        tint = if (index > 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outlineVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    enabled = enabled && index < urlRows.lastIndex,
                                    onClick = { swapUrlRows(index, index + 1) },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.edit_url_move_down_desc),
                                        tint = if (index < urlRows.lastIndex) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outlineVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            OutlinedButton(
                enabled = enabled,
                onClick = { urlRows.add("") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(VetraIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(text = stringResource(R.string.edit_add_url_action), modifier = Modifier.padding(start = 6.dp))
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
private fun UrlMatchModeBadge(
    selectedMode: UrlMatchMode,
    enabled: Boolean,
    onSelectMode: (UrlMatchMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val desc = stringResource(R.string.edit_url_match_mode_desc)
    Box {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = enabled) { expanded = true }
                .semantics {
                    contentDescription = desc
                    role = Role.DropdownList
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(selectedMode.labelRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = VetraExtraIcons.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            UrlMatchMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(stringResource(mode.labelRes)) },
                    onClick = {
                        onSelectMode(mode)
                        expanded = false
                    },
                )
            }
        }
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
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(text = stringResource(R.string.edit_pick_app_action), modifier = Modifier.padding(start = 6.dp))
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val iconBitmap = resolved.second
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = resolved.first,
                            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)),
                        )
                    } else {
                        Surface(shape = RoundedCornerShape(6.dp), color = scheme.secondaryContainer, modifier = Modifier.size(28.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Apps, contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(resolved.first, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        VetraForceLtr {
                            Text(pkg, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconButton(
                        enabled = enabled,
                        onClick = { onRemovePackage(pkg) },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(VetraActionIcons.Delete, contentDescription = stringResource(R.string.edit_app_remove_desc), tint = scheme.error, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
