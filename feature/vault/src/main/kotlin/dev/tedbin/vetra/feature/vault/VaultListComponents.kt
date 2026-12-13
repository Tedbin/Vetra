package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.segmentedItemShape
import dev.tedbin.vetra.core.iconloader.KeePassBuiltinIcons
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary

@Composable
internal fun VaultSectionCard(
    modifier: Modifier = Modifier,
    verticalSpacing: Int = 12,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing.dp),
            content = content,
        )
    }
}

@Composable
internal fun VaultBannerCard(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            color = contentColor,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryDetailHeroCard(
    detail: EntryDetail,
    groupName: String,
    isBusy: Boolean,
    isReadOnly: Boolean,
    isInRecycleBin: Boolean,
    canMoveGroup: Boolean,
    onRestoreClick: () -> Unit,
    onMoveGroupClick: () -> Unit,
) {
    val iconGlyph = remember(detail.summary.iconKey, detail.summary.title) {
        detail.summary.iconKey?.toIntOrNull()?.let { KeePassBuiltinIcons.findById(it)?.glyph }
            ?: detail.summary.title.firstOrNull()?.uppercaseChar()?.toString()
            ?: "K"
    }
    VaultSectionCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when (detail.summary.kind) {
                        EntryKind.BankCard -> Icon(VetraActionIcons.CreditCard, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        EntryKind.IdentityDoc -> Icon(VetraActionIcons.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        EntryKind.SecureNote -> Icon(VetraActionIcons.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        else -> Text(text = iconGlyph, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = detail.summary.title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VetraStatusPill(text = groupName)
                    VetraStatusPill(
                        text = stringResource(
                            when (detail.summary.kind) {
                                EntryKind.Login -> R.string.vault_kind_login
                                EntryKind.TotpOnly -> R.string.vault_kind_totp
                                EntryKind.Passkey -> R.string.vault_kind_passkey
                                EntryKind.SteamGuard -> R.string.vault_kind_steam
                                EntryKind.BankCard -> R.string.vault_kind_card
                                EntryKind.IdentityDoc -> R.string.vault_kind_identity
                                EntryKind.SecureNote -> R.string.vault_kind_note
                            },
                        ),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    if (detail.summary.hasPasskey) {
                        VetraStatusPill(
                            text = stringResource(R.string.vault_kind_passkey),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                    if (detail.summary.expires && detail.summary.expiryTimeEpochSec != null) {
                        VetraStatusPill(
                            text = stringResource(
                                R.string.detail_expires_on,
                                formatEpochTimestamp(detail.summary.expiryTimeEpochSec!!),
                            ),
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
        if (!isReadOnly && (isInRecycleBin || canMoveGroup)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isInRecycleBin) {
                    Button(enabled = !isBusy, onClick = onRestoreClick) {
                        Text(stringResource(R.string.vault_restore))
                    }
                }
                if (canMoveGroup) {
                    OutlinedButton(enabled = !isBusy, onClick = onMoveGroupClick) {
                        Text(stringResource(R.string.detail_move_group))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VaultEntryRow(
    entry: EntrySummary,
    index: Int,
    totalCount: Int,
    otpCode: String?,
    isScreenRecordingActive: Boolean,
    isSelected: Boolean,
    isRecycleBin: Boolean,
    isReadOnly: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onQuickCopy: () -> Unit,
    onRestoreClick: () -> Unit,
) {
    val shape = segmentedItemShape(index = index, count = totalCount)
    val iconGlyph = remember(entry.iconKey, entry.title) {
        entry.iconKey?.toIntOrNull()?.let { KeePassBuiltinIcons.findById(it)?.glyph }
            ?: entry.title.firstOrNull()?.uppercaseChar()?.toString()
            ?: "K"
    }
    val avatarBg = when (entry.kind) {
        EntryKind.BankCard -> MaterialTheme.colorScheme.secondaryContainer
        EntryKind.IdentityDoc, EntryKind.SecureNote -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val avatarFg = when (entry.kind) {
        EntryKind.BankCard -> MaterialTheme.colorScheme.onSecondaryContainer
        EntryKind.IdentityDoc, EntryKind.SecureNote -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = shape,
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = avatarBg,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when (entry.kind) {
                        EntryKind.BankCard -> Icon(VetraActionIcons.CreditCard, contentDescription = null, tint = avatarFg, modifier = Modifier.size(22.dp))
                        EntryKind.IdentityDoc -> Icon(VetraActionIcons.Badge, contentDescription = null, tint = avatarFg, modifier = Modifier.size(22.dp))
                        EntryKind.SecureNote -> Icon(VetraActionIcons.Description, contentDescription = null, tint = avatarFg, modifier = Modifier.size(22.dp))
                        else -> Text(text = iconGlyph, style = MaterialTheme.typography.titleMedium, color = avatarFg)
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (entry.isFavorite) {
                        Icon(
                            imageVector = VetraIcons.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        text = entry.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (otpCode != null || entry.hasPasskey || entry.hasAttachments) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (otpCode != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            ) {
                                Text(
                                    text = if (isScreenRecordingActive) "••••••" else formatOtpCode(otpCode),
                                    style = VetraSecretTypography.otpInline,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (entry.hasPasskey) VetraStatusPill(text = stringResource(R.string.vault_kind_passkey))
                        if (entry.hasAttachments) VetraStatusPill(text = "📎")
                    }
                }
            }
            if (isRecycleBin && !isReadOnly) {
                OutlinedButton(onClick = onRestoreClick) { Text(stringResource(R.string.vault_restore)) }
            } else if (entry.kind == EntryKind.Login) {
                FilledTonalIconButton(onClick = onQuickCopy) {
                    Icon(
                        imageVector = VetraIcons.Copy,
                        contentDescription = stringResource(R.string.vault_copy_password),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun VaultAdaptivePaneLayout(
    hasDetail: Boolean,
    listPane: @Composable (isTwoPane: Boolean) -> Unit,
    detailPane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 840.dp
        if (isTwoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(0.42f).fillMaxHeight()) { listPane(true) }
                VerticalDivider(modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp))
                Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) { detailPane() }
            }
        } else if (hasDetail) {
            detailPane()
        } else {
            listPane(false)
        }
    }
}
