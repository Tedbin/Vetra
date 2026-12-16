package dev.tedbin.vetra.feature.settings

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
internal data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
)

internal fun filterInstalledApps(
    apps: List<InstalledAppEntry>,
    query: String,
    excludedPackages: Set<String>,
): List<InstalledAppEntry> {
    val trimmed = query.trim()
    val filtered = if (trimmed.isEmpty()) {
        apps
    } else {
        apps.filter {
            it.label.contains(trimmed, ignoreCase = true) ||
                it.packageName.contains(trimmed, ignoreCase = true)
        }
    }
    return filtered.sortedWith(
        compareByDescending<InstalledAppEntry> { it.packageName in excludedPackages }
            .thenBy { it.label.lowercase() },
    )
}

private fun drawableToImageBitmap(drawable: Drawable, sizePx: Int = 72): ImageBitmap? = runCatching {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return@runCatching drawable.bitmap.asImageBitmap()
    }
    val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
    val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    bitmap.asImageBitmap()
}.getOrNull()

private fun loadInstalledApps(context: Context): List<InstalledAppEntry> = runCatching {
    val pm = context.packageManager
    val selfPkg = context.packageName
    pm.getInstalledApplications(0)
        .asSequence()
        .filter { info ->
            info.packageName != selfPkg &&
                (pm.getLaunchIntentForPackage(info.packageName) != null || (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0)
        }
        .map { info ->
            val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
            val icon = runCatching { drawableToImageBitmap(pm.getApplicationIcon(info)) }.getOrNull()
            InstalledAppEntry(packageName = info.packageName, label = label, icon = icon)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
        .toList()
}.getOrDefault(emptyList())

@Composable
internal fun AutofillInstalledAppsBlacklistSection(
    excludedPackages: Set<String>,
    onAddExcludedPackage: (String) -> Unit,
    onRemoveExcludedPackage: (String) -> Unit,
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var manualPackageInput by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(context) {
        installedApps = withContext(Dispatchers.IO) { loadInstalledApps(context) }
        isLoading = false
    }

    val filteredApps = remember(installedApps, searchQuery, excludedPackages) {
        filterInstalledApps(installedApps, searchQuery, excludedPackages)
    }
    val installedPackageSet = remember(installedApps) { installedApps.mapTo(HashSet()) { it.packageName } }
    val manualOnlyExcluded = remember(excludedPackages, installedPackageSet) {
        excludedPackages.filter { it !in installedPackageSet }.sorted()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SettingsSectionHeader(stringResource(R.string.subpage_autofill_section_blacklist))
            if (excludedPackages.isNotEmpty()) {
                VetraStatusPill(
                    text = stringResource(R.string.subpage_autofill_blacklist_count, excludedPackages.size),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        Text(
            text = stringResource(R.string.subpage_autofill_blacklist_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.subpage_autofill_blacklist_search_hint)) },
            leadingIcon = { Icon(VetraIcons.Search, contentDescription = null, modifier = Modifier.size(VetraIconSize.InlineStatus)) },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = VetraIcons.Close,
                            contentDescription = stringResource(R.string.subpage_autofill_blacklist_search_clear),
                            modifier = Modifier.size(VetraIconSize.InlineStatus),
                        )
                    }
                }
            } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (isLoading) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.subpage_autofill_blacklist_loading), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (filteredApps.isEmpty()) {
            Text(
                text = stringResource(R.string.subpage_autofill_blacklist_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        } else {
            val visibleApps = remember(filteredApps) { filteredApps.take(40) }
            Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
                visibleApps.forEachIndexed { idx, app ->
                    val isExcluded = app.packageName in excludedPackages
                    val toggleCd = stringResource(R.string.subpage_autofill_blacklist_toggle_cd, app.label)
                    VetraSegmentedCard(
                        index = idx,
                        count = visibleApps.size,
                        onClick = {
                            if (isExcluded) onRemoveExcludedPackage(app.packageName) else onAddExcludedPackage(app.packageName)
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (app.icon != null) {
                                Image(
                                    bitmap = app.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)),
                                )
                            } else {
                                VetraIconBadge(icon = VetraIcons.Settings)
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Checkbox(
                                checked = isExcluded,
                                onCheckedChange = { checked ->
                                    if (checked) onAddExcludedPackage(app.packageName) else onRemoveExcludedPackage(app.packageName)
                                },
                                modifier = Modifier.semantics { contentDescription = toggleCd },
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.subpage_autofill_blacklist_manual_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = manualPackageInput,
                onValueChange = { manualPackageInput = it },
                label = { Text(stringResource(R.string.settings_autofill_exclude_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = {
                    val trimmed = manualPackageInput.trim()
                    if (trimmed.isNotEmpty()) {
                        onAddExcludedPackage(trimmed)
                        manualPackageInput = ""
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.settings_autofill_exclude_add))
            }
        }
        if (manualOnlyExcluded.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                manualOnlyExcluded.forEach { pkg ->
                    val removeCd = stringResource(R.string.subpage_autofill_blacklist_remove_cd, pkg)
                    FilterChip(
                        selected = true,
                        onClick = { onRemoveExcludedPackage(pkg) },
                        label = { Text(pkg) },
                        trailingIcon = {
                            Icon(
                                imageVector = VetraIcons.Close,
                                contentDescription = removeCd,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
    }
}
