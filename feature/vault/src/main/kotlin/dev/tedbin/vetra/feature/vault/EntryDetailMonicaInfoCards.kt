package dev.tedbin.vetra.feature.vault

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.model.EntryDetail

private val MONICA_INFO_CARD_SHAPE = RoundedCornerShape(12.dp)
private val MONICA_INNER_ROW_SHAPE = RoundedCornerShape(12.dp)

@Composable
internal fun MonicaDetailFrostedInfoCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    trailingHeader: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = MONICA_INFO_CARD_SHAPE,
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                trailingHeader?.invoke()
            }
            content()
        }
    }
}

/**
 * Dedicated Monica `WebsiteCard` (`12.dp` frosted card, `14.dp` padding) displaying HTTP/HTTPS URLs
 * in clickable `RoundedCornerShape(12.dp)` `surfaceContainerLowest@0.82f` rows with OpenInNew + Copy.
 */
@Composable
internal fun WebsiteCard(
    urls: List<String>,
    onCopyUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cleanUrls = remember(urls) { urls.map { it.trim() }.filter { it.isNotEmpty() }.distinct() }
    if (cleanUrls.isEmpty()) return
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme

    MonicaDetailFrostedInfoCard(
        icon = Icons.Default.Language,
        title = stringResource(R.string.detail_website_title),
        modifier = modifier,
    ) {
        cleanUrls.forEach { url ->
            val launchable = remember(url) { normalizeLaunchableHttpUrl(url) }
            Surface(
                shape = MONICA_INNER_ROW_SHAPE,
                color = scheme.surfaceContainerLowest.copy(alpha = 0.82f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (launchable != null) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(launchable))) }
                        } else {
                            onCopyUrl(url)
                        }
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraForceLtr {
                        Text(
                            text = url,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (launchable != null) {
                        IconButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(launchable))) }
                            },
                            modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.OpenInNew,
                                contentDescription = stringResource(R.string.detail_open_url),
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = { onCopyUrl(url) },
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

/**
 * Monica `PasswordDetailSecurityAnalysisCard` (`12.dp` frosted card):
 * Passkey status, 2FA status, and Password Strength indicator.
 */
@Composable
internal fun PasswordDetailSecurityAnalysisCard(
    hasPasskey: Boolean,
    hasTotp: Boolean,
    passwordStrengthTier: Int?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    MonicaDetailFrostedInfoCard(
        icon = Icons.Default.Security,
        title = stringResource(R.string.detail_security_analysis_title),
        modifier = modifier,
    ) {
        MonicaSecurityStatusRow(
            label = stringResource(R.string.detail_security_passkey_label),
            statusText = stringResource(
                if (hasPasskey) R.string.detail_security_passkey_bound else R.string.detail_security_passkey_not_bound,
            ),
            containerColor = if (hasPasskey) scheme.primaryContainer else scheme.surfaceContainerHigh,
            contentColor = if (hasPasskey) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        )
        MonicaSecurityStatusRow(
            label = stringResource(R.string.detail_security_2fa_label),
            statusText = stringResource(
                if (hasTotp) R.string.detail_security_2fa_enabled else R.string.detail_security_2fa_disabled,
            ),
            containerColor = if (hasTotp) scheme.secondaryContainer else scheme.surfaceContainerHigh,
            contentColor = if (hasTotp) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.detail_security_strength_label),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            if (passwordStrengthTier != null) {
                val res = when (passwordStrengthTier) {
                    0 -> R.string.strength_weak
                    1 -> R.string.strength_fair
                    2 -> R.string.strength_good
                    else -> R.string.strength_strong
                }
                VetraPasswordStrengthBadge(tier = passwordStrengthTier, label = stringResource(res))
            } else {
                Text(
                    text = stringResource(R.string.detail_security_strength_unverified),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MonicaSecurityStatusRow(
    label: String,
    statusText: String,
    containerColor: Color,
    contentColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        VetraStatusPill(
            text = statusText,
            containerColor = containerColor,
            contentColor = contentColor,
        )
    }
}

/**
 * Monica `StorageInfoCard` (`12.dp` frosted card):
 * Current Location, Database Source (`KeePass (.kdbx)`), Folder/Group path, clickable Edit/Move.
 */
@Composable
internal fun StorageInfoCard(
    groupName: String,
    canMoveGroup: Boolean,
    isReadOnly: Boolean,
    isInRecycleBin: Boolean,
    onMoveGroupClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    MonicaDetailFrostedInfoCard(
        icon = VetraIcons.Folder,
        title = stringResource(R.string.detail_storage_info_title),
        modifier = modifier,
        trailingHeader = if (canMoveGroup && !isReadOnly && !isInRecycleBin) {
            {
                TextButton(
                    onClick = onMoveGroupClick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(stringResource(R.string.detail_storage_edit_move))
                }
            }
        } else {
            null
        },
    ) {
        MonicaInfoKeyValueRow(
            label = stringResource(R.string.detail_storage_current_location),
            value = groupName,
        )
        MonicaInfoKeyValueRow(
            label = stringResource(R.string.detail_storage_database_source),
            value = stringResource(R.string.detail_storage_keepass_kdbx),
        )
        MonicaInfoKeyValueRow(
            label = stringResource(R.string.detail_storage_folder_path),
            value = "/$groupName",
            valueColor = scheme.onSurface,
        )
    }
}

/**
 * Monica `TimeInfoCard` (`12.dp` frosted card):
 * Created, Last Modified, and Expires (when set).
 */
@Composable
internal fun TimeInfoCard(
    detail: EntryDetail,
    modifier: Modifier = Modifier,
) {
    val createdText = remember(detail.createdAtEpochSec) {
        detail.createdAtEpochSec.takeIf { it > 0L }?.let(::formatEpochTimestamp)
    }
    val modifiedText = remember(detail.summary.updatedAtEpochSec) {
        detail.summary.updatedAtEpochSec.takeIf { it > 0L }?.let(::formatEpochTimestamp)
    }
    val expiryText = remember(detail.summary.expires, detail.summary.expiryTimeEpochSec) {
        if (detail.summary.expires && detail.summary.expiryTimeEpochSec != null && detail.summary.expiryTimeEpochSec!! > 0L) {
            formatEpochTimestamp(detail.summary.expiryTimeEpochSec!!)
        } else {
            null
        }
    }
    if (createdText == null && modifiedText == null && expiryText == null) return

    MonicaDetailFrostedInfoCard(
        icon = VetraExtraIcons.History,
        title = stringResource(R.string.detail_time_info_title),
        modifier = modifier,
    ) {
        createdText?.let {
            MonicaInfoKeyValueRow(label = stringResource(R.string.detail_time_created), value = it)
        }
        modifiedText?.let {
            MonicaInfoKeyValueRow(label = stringResource(R.string.detail_time_last_modified), value = it)
        }
        expiryText?.let {
            MonicaInfoKeyValueRow(
                label = stringResource(R.string.detail_time_expires),
                value = it,
                valueColor = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
internal fun MonicaInfoKeyValueRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun EntryDetailMonicaSupplementalCards(
    detail: EntryDetail,
    groupName: String,
    passwordStrengthTier: Int?,
    hasTotp: Boolean,
    canMoveGroup: Boolean,
    isReadOnly: Boolean,
    isInRecycleBin: Boolean,
    onMoveGroupClick: () -> Unit,
    onInspectPasskey: (() -> Unit)?,
    onCopyValue: (label: String, value: String) -> Unit,
) {
    PasskeyBoundCard(
        detail = detail,
        onInspectPasskey = onInspectPasskey,
        onCopyValue = onCopyValue,
    )
    PasswordDetailSecurityAnalysisCard(
        hasPasskey = detail.summary.hasPasskey || extractPasskeyDetailInfo(detail) != null,
        hasTotp = hasTotp || detail.summary.hasTotp,
        passwordStrengthTier = passwordStrengthTier,
    )
    StorageInfoCard(
        groupName = groupName,
        canMoveGroup = canMoveGroup,
        isReadOnly = isReadOnly,
        isInRecycleBin = isInRecycleBin,
        onMoveGroupClick = onMoveGroupClick,
    )
    TimeInfoCard(detail = detail)
}
