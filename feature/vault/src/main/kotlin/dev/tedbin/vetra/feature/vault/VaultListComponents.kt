package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.connectedCardShape
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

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

internal fun entryKindFallbackIcon(kind: EntryKind): ImageVector? = when (kind) {
    EntryKind.BankCard -> VetraActionIcons.CreditCard
    EntryKind.IdentityDoc -> VetraActionIcons.Badge
    EntryKind.SecureNote -> VetraActionIcons.Description
    else -> null
}

internal fun entryKindLabelRes(kind: EntryKind): Int = when (kind) {
    EntryKind.Login -> R.string.vault_kind_login
    EntryKind.TotpOnly -> R.string.vault_kind_totp
    EntryKind.Passkey -> R.string.vault_kind_passkey
    EntryKind.SteamGuard -> R.string.vault_kind_steam
    EntryKind.BankCard -> R.string.vault_kind_card
    EntryKind.IdentityDoc -> R.string.vault_kind_identity
    EntryKind.SecureNote -> R.string.vault_kind_note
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
    VaultSectionCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VaultThreeTierEntryAvatar(
                title = detail.summary.title,
                urls = detail.summary.urls,
                iconKey = detail.summary.iconKey,
                fallbackIcon = entryKindFallbackIcon(detail.summary.kind),
                size = 54.dp,
                cornerRadius = 16.dp,
            )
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
                        text = stringResource(entryKindLabelRes(detail.summary.kind)),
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

internal val LocalVaultEntryCardModifier = compositionLocalOf<@Composable (String) -> Modifier> { { Modifier } }

internal data class VaultQuickCopyConfig(
    val enabled: Boolean = true,
    val onCopyUsername: ((EntrySummary) -> Unit)? = null,
)

internal val LocalVaultQuickCopyConfig = compositionLocalOf { VaultQuickCopyConfig() }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VaultEntryRow(
    entry: EntrySummary,
    index: Int,
    totalCount: Int,
    otpSnapshot: OtpCodeSnapshot?,
    nextOtpCode: String?,
    density: VaultListDensity,
    isScreenRecordingActive: Boolean,
    isSelected: Boolean,
    isMultiSelectActive: Boolean = false,
    isRecycleBin: Boolean,
    isReadOnly: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onQuickCopy: () -> Unit,
    onQuickCopyUsername: (() -> Unit)? = null,
    showQuickCopyActions: Boolean = true,
    onCopyOtp: (String) -> Unit = {},
    onToggleFavorite: () -> Unit,
    onSwipeDelete: () -> Unit,
    onRestoreClick: () -> Unit,
    cardModifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val position = ConnectedCardPosition.fromIndex(index = index, count = totalCount)
    val shape = connectedCardShape(
        position = position,
        outerRadius = VetraM3eTokens.ConnectedCardOuterRadius,
        innerRadius = VetraM3eTokens.ConnectedCardInnerRadius,
    )
    val canSwipe = !isReadOnly && !isRecycleBin && !isMultiSelectActive
    val isCompact = density == VaultListDensity.COMPACT
    val dismissState = rememberSwipeToDismissBoxState()
    val maskedNoteSummary = stringResource(R.string.vault_note_masked_summary)
    val displaySubtitle = VaultListPrivacyFormatter.formatEntryListSubtitle(entry, maskedNoteSummary)

    LaunchedEffect(dismissState.currentValue) {
        when (dismissState.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> {
                haptics.confirm()
                onToggleFavorite()
                dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            }
            SwipeToDismissBoxValue.EndToStart -> {
                haptics.reject()
                onSwipeDelete()
                dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            }
            SwipeToDismissBoxValue.Settled -> Unit
        }
    }

    val sharedCardModifier = LocalVaultEntryCardModifier.current(entry.uuid)
    val rowCard: @Composable () -> Unit = {
        Surface(
            shape = shape,
            color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else VetraM3eTokens.listCardContainerColor(),
            tonalElevation = 1.dp,
            border = VetraM3eTokens.cardBorderStroke(),
            modifier = Modifier
                .then(sharedCardModifier)
                .then(cardModifier)
                .fillMaxWidth()
                .clip(shape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = if (isCompact) 8.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isMultiSelectActive) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onClick() },
                    )
                }
                VaultThreeTierEntryAvatar(
                    title = entry.title,
                    urls = entry.urls,
                    iconKey = entry.iconKey,
                    fallbackIcon = entryKindFallbackIcon(entry.kind),
                    size = if (isCompact) 38.dp else 44.dp,
                    cornerRadius = if (isCompact) 11.dp else 14.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (isCompact) 2.dp else 3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = entry.title,
                            style = if (isCompact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (entry.isFavorite) {
                            Icon(
                                imageVector = VetraIcons.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    if (displaySubtitle.isNotBlank()) {
                        Text(
                            text = displaySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (otpSnapshot != null || entry.hasPasskey || entry.hasAttachments) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (otpSnapshot != null) {
                                VaultEntryOtpBadge(
                                    otpSnapshot = otpSnapshot,
                                    nextOtpCode = nextOtpCode,
                                    isScreenRecordingActive = isScreenRecordingActive,
                                    isMultiSelectActive = isMultiSelectActive,
                                    onCopyOtp = onCopyOtp,
                                )
                            }
                            if (entry.hasPasskey) {
                                VetraStatusPill(text = stringResource(R.string.vault_kind_passkey))
                            }
                            if (entry.hasAttachments) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                ) {
                                    Icon(
                                        imageVector = VetraExtraIcons.Attachment,
                                        contentDescription = stringResource(R.string.detail_attachments_title),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp).size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (isRecycleBin && !isReadOnly) {
                    OutlinedButton(onClick = onRestoreClick) { Text(stringResource(R.string.vault_restore)) }
                } else if (!isMultiSelectActive && entry.kind == EntryKind.Login) {
                    val qcConfig = LocalVaultQuickCopyConfig.current
                    val copyUser = onQuickCopyUsername ?: qcConfig.onCopyUsername?.let { cb -> { cb(entry) } }
                    if (showQuickCopyActions && qcConfig.enabled) {
                        VaultEntryQuickCopyActions(
                            showUsernameAction = copyUser != null && entry.subtitle.isNotBlank(),
                            onQuickCopyUsername = { haptics.confirm(); copyUser?.invoke() },
                            onQuickCopyPassword = { haptics.confirm(); onQuickCopy() },
                        )
                    }
                }
            }
        }
    }

    if (!canSwipe) {
        rowCard()
    } else {
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = true,
            enableDismissFromEndToStart = true,
            backgroundContent = {
                val direction = dismissState.dismissDirection
                val isStartToEnd = direction == SwipeToDismissBoxValue.StartToEnd
                val bgColor = when (direction) {
                    SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primaryContainer
                    SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                    SwipeToDismissBoxValue.Settled -> Color.Transparent
                }
                val fgColor = if (isStartToEnd) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(bgColor)
                        .padding(horizontal = 20.dp),
                    contentAlignment = if (isStartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    if (direction != SwipeToDismissBoxValue.Settled) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isStartToEnd) VetraIcons.Star else VetraActionIcons.Delete,
                                contentDescription = stringResource(
                                    if (isStartToEnd) R.string.vault_swipe_favorite else R.string.vault_swipe_trash,
                                ),
                                tint = fgColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (isStartToEnd) R.string.vault_swipe_favorite else R.string.vault_swipe_trash,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = fgColor,
                            )
                        }
                    }
                }
            },
            content = { rowCard() },
        )
    }
}
