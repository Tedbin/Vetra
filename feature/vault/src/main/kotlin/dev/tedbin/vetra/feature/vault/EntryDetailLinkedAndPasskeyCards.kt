package dev.tedbin.vetra.feature.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.EntryDetail

private val LINKED_APP_ROW_SHAPE = RoundedCornerShape(12.dp)

internal fun drawableToSafeImageBitmap(drawable: Drawable?, sizePx: Int = 72): ImageBitmap? {
    if (drawable == null) return null
    return runCatching {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return@runCatching drawable.bitmap.asImageBitmap()
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
        val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        bmp.asImageBitmap()
    }.getOrNull()
}

internal fun loadInstalledAppIconSafe(context: Context, packageName: String?): ImageBitmap? {
    if (packageName.isNullOrBlank()) return null
    return runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        drawableToSafeImageBitmap(drawable)
    }.getOrNull()
}

/**
 * Monica `LinkedAppsCard` (`12.dp` frosted card, `14.dp` padding) resolving installed Android app
 * labels and icons via `PackageManager` with safe try/catch fallback in Robolectric/uninstalled.
 */
@Composable
internal fun LinkedAppsCard(
    facetUris: List<String>,
    onCopyUri: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cleanUris = remember(facetUris) { facetUris.map { it.trim() }.filter { it.isNotEmpty() }.distinct() }
    if (cleanUris.isEmpty()) return
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme

    MonicaDetailFrostedInfoCard(
        icon = Icons.Default.Apps,
        title = stringResource(R.string.detail_linked_apps_title),
        modifier = modifier,
    ) {
        cleanUris.forEach { rawUri ->
            val info = remember(rawUri) { EntryFacetAppResolver.resolve(context, rawUri) }
            val appIcon = remember(info.packageName) { loadInstalledAppIconSafe(context, info.packageName) }
            val displayName = info.installedAppLabel ?: info.packageName ?: rawUri
            Surface(
                shape = LINKED_APP_ROW_SHAPE,
                color = scheme.surfaceContainerLowest.copy(alpha = 0.82f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCopyUri(rawUri) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (appIcon != null) {
                        Image(
                            bitmap = appIcon,
                            contentDescription = displayName,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = scheme.secondaryContainer,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Apps,
                                    contentDescription = null,
                                    tint = scheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        info.packageName?.let { pkg ->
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
                    }
                    IconButton(
                        onClick = { onCopyUri(rawUri) },
                        modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp),
                    ) {
                        Icon(
                            imageVector = VetraIcons.Copy,
                            contentDescription = stringResource(R.string.detail_copy),
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

internal fun extractPasskeyCredentialIdPreview(detail: EntryDetail): String? {
    val raw = detail.customFields.firstOrNull {
        it.key == "KPEX_PASSKEY_CREDENTIAL_ID" ||
            it.key.equals("MonicaPasskeyCredentialId", ignoreCase = true) ||
            it.key.equals("Monica Passkey Credential ID", ignoreCase = true)
    }?.plainValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if (raw.length > 22) "${raw.take(10)}…${raw.takeLast(8)}" else raw
}

/**
 * Monica `PasskeyBoundCard` (`12.dp` frosted card): shown when a passkey is bound to the entry,
 * displaying RP ID, username, credential ID preview, and tap-to-inspect details.
 */
@Composable
internal fun PasskeyBoundCard(
    detail: EntryDetail,
    onInspectPasskey: (() -> Unit)? = null,
    onCopyValue: (label: String, value: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val passkeyInfo = remember(detail) { extractPasskeyDetailInfo(detail) } ?: return
    val credIdPreview = remember(detail) { extractPasskeyCredentialIdPreview(detail) }
    var expanded by remember(detail.summary.uuid) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme

    MonicaDetailFrostedInfoCard(
        icon = VetraIcons.Key,
        title = stringResource(R.string.detail_passkey_bound_title),
        modifier = modifier,
        trailingHeader = {
            VetraStatusPill(
                text = stringResource(R.string.detail_security_passkey_bound),
                containerColor = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
            )
        },
    ) {
        Surface(
            shape = LINKED_APP_ROW_SHAPE,
            color = scheme.surfaceContainerLowest.copy(alpha = 0.82f),
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    if (onInspectPasskey != null) {
                        onInspectPasskey()
                    } else {
                        expanded = !expanded
                    }
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        VetraForceLtr {
                            Text(
                                text = passkeyInfo.rpId,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (passkeyInfo.username.isNotBlank()) {
                            Text(
                                text = passkeyInfo.username,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = VetraIcons.ChevronRight,
                        contentDescription = stringResource(R.string.detail_passkey_inspect_hint),
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (credIdPreview != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.detail_passkey_credential_id),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                        VetraForceLtr {
                            Text(
                                text = credIdPreview,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = scheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                AnimatedVisibility(visible = expanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VetraStatusPill(
                                text = stringResource(
                                    if (passkeyInfo.backupEligible) R.string.detail_passkey_be_syncable else R.string.detail_passkey_be_device_bound,
                                ),
                            )
                            VetraStatusPill(
                                text = stringResource(
                                    if (passkeyInfo.backupState) R.string.detail_passkey_bs_synced else R.string.detail_passkey_bs_not_synced,
                                ),
                            )
                        }
                        if (passkeyInfo.rpId.isNotBlank()) {
                            val rpIdLabel = stringResource(R.string.detail_passkey_rp_id)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                IconButton(
                                    onClick = { onCopyValue(rpIdLabel, passkeyInfo.rpId) },
                                    modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp),
                                ) {
                                    Icon(
                                        imageVector = VetraIcons.Copy,
                                        contentDescription = stringResource(R.string.detail_copy),
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
