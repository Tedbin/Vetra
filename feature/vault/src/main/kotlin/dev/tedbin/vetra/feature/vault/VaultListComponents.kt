package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.connectedCardShape
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

private const val EXPIRING_SOON_WINDOW_SEC: Long = 30L * 24L * 3600L
private val MONICA_STANDALONE_CARD_RADIUS = 16.dp

@Composable
internal fun VaultSectionCard(
    modifier: Modifier = Modifier,
    verticalSpacing: Int = 12,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visualPolicy = LocalVetraVisualPolicy.current
    val scheme = MaterialTheme.colorScheme
    val isLight = scheme.background.luminance() >= 0.5f
    val shadow = if (isLight && !visualPolicy.isOledPureBlack && !visualPolicy.isSolidSurfaceForced) 2.dp else 0.dp
    Surface(
        shape = RoundedCornerShape(MONICA_STANDALONE_CARD_RADIUS),
        color = scheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = shadow,
        border = visualPolicy.cardBorderStroke(scheme),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = VetraSpacing.CardPaddingHorizontal,
                    vertical = VetraSpacing.CardPaddingVertical,
                ),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing.dp),
            content = content,
        )
    }
}

@Composable
internal fun VaultBannerCard(text: String, containerColor: Color, contentColor: Color) {
    Surface(shape = RoundedCornerShape(MONICA_STANDALONE_CARD_RADIUS), color = containerColor, modifier = Modifier.fillMaxWidth()) {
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
    val resolvedTitle = resolveEntryDisplayTitle(detail.summary, stringResource(R.string.vault_entry_untitled))
    VaultSectionCard {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            VaultThreeTierEntryAvatar(
                title = resolvedTitle,
                urls = detail.summary.urls,
                iconKey = detail.summary.iconKey,
                fallbackIcon = entryKindFallbackIcon(detail.summary.kind),
                size = VetraIconSize.DetailAvatar,
                cornerRadius = 16.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = resolvedTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            text = stringResource(R.string.detail_expires_on, formatEpochTimestamp(detail.summary.expiryTimeEpochSec!!)),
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
                    Button(enabled = !isBusy, onClick = onRestoreClick) { Text(stringResource(R.string.vault_restore)) }
                }
                if (canMoveGroup) {
                    OutlinedButton(enabled = !isBusy, onClick = onMoveGroupClick) { Text(stringResource(R.string.detail_move_group)) }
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
    @Suppress("UNUSED_PARAMETER") onQuickCopyUsername: (() -> Unit)? = null,
    showQuickCopyActions: Boolean = true,
    onCopyOtp: (String) -> Unit = {},
    onToggleFavorite: () -> Unit,
    onSwipeDelete: () -> Unit,
    onRestoreClick: () -> Unit,
    cardModifier: Modifier = Modifier,
) {
    val haptics = rememberVetraHaptics()
    val extended = LocalVetraExtendedColors.current
    val visualPolicy = LocalVetraVisualPolicy.current
    val scheme = MaterialTheme.colorScheme
    val isLight = scheme.background.luminance() >= 0.5f
    val isStandalone = totalCount <= 1
    val shape = if (isStandalone) {
        RoundedCornerShape(MONICA_STANDALONE_CARD_RADIUS)
    } else {
        connectedCardShape(
            position = ConnectedCardPosition.fromIndex(index = index, count = totalCount),
            outerRadius = VetraM3eTokens.ConnectedCardOuterRadius,
            innerRadius = VetraM3eTokens.ConnectedCardInnerRadius,
        )
    }
    val shadowElevation = if (isLight && !visualPolicy.isOledPureBlack && !visualPolicy.isSolidSurfaceForced) {
        2.dp
    } else {
        0.dp
    }
    val canSwipe = !isReadOnly && !isRecycleBin && !isMultiSelectActive
    val isCompact = density == VaultListDensity.COMPACT
    val dismissState = rememberSwipeToDismissBoxState()
    val untitledFallback = stringResource(R.string.vault_entry_untitled)
    val maskedNoteSummary = stringResource(R.string.vault_note_masked_summary)
    val resolvedTitle = remember(entry, untitledFallback) { resolveEntryDisplayTitle(entry, untitledFallback) }
    val rawSubtitle = remember(entry, maskedNoteSummary) { VaultListPrivacyFormatter.formatEntryListSubtitle(entry, maskedNoteSummary) }
    val displaySubtitle = remember(entry, resolvedTitle, rawSubtitle) {
        if (entry.title.isBlank() && rawSubtitle.equals(resolvedTitle, ignoreCase = true)) {
            normalizeEntryDomain(entry)?.takeIf { !it.equals(resolvedTitle, ignoreCase = true) }.orEmpty()
        } else {
            rawSubtitle
        }
    }
    val expiryRingColor = remember(entry.expires, entry.expiryTimeEpochSec, extended) {
        val expirySec = entry.expiryTimeEpochSec
        if (!entry.expires || expirySec == null) {
            null
        } else {
            val nowSec = System.currentTimeMillis() / 1000L
            when {
                expirySec <= nowSec -> extended.strengthWeak
                expirySec - nowSec <= EXPIRING_SOON_WINDOW_SEC -> extended.strengthFair
                else -> null
            }
        }
    }

    LaunchedEffect(dismissState.currentValue) {
        when (dismissState.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> {
                haptics.confirm(); onToggleFavorite(); dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            }
            SwipeToDismissBoxValue.EndToStart -> {
                haptics.reject(); onSwipeDelete(); dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            }
            SwipeToDismissBoxValue.Settled -> Unit
        }
    }

    val sharedCardModifier = LocalVaultEntryCardModifier.current(entry.uuid)
    val rowCard: @Composable () -> Unit = {
        Surface(
            shape = shape,
            color = if (isSelected) scheme.secondaryContainer else scheme.surfaceContainerLow,
            tonalElevation = 0.dp,
            shadowElevation = shadowElevation,
            border = visualPolicy.cardBorderStroke(scheme),
            modifier = Modifier
                .then(sharedCardModifier)
                .then(cardModifier)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (isCompact) 54.dp else 64.dp)
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(
                        horizontal = VetraSpacing.CardPaddingHorizontal,
                        vertical = if (isCompact) 8.dp else VetraSpacing.CardPaddingVertical,
                    ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val avatarShape = RoundedCornerShape(VetraAvatarTokens.ListRowCornerRadius)
                Box(
                    modifier = Modifier
                        .size(VetraIconSize.RowAvatar)
                        .then(if (expiryRingColor != null) Modifier.border(2.dp, expiryRingColor, avatarShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    VaultThreeTierEntryAvatar(
                        title = resolvedTitle,
                        urls = entry.urls,
                        iconKey = entry.iconKey,
                        fallbackIcon = entryKindFallbackIcon(entry.kind),
                        size = VetraIconSize.RowAvatar,
                        cornerRadius = VetraAvatarTokens.ListRowCornerRadius,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (isCompact) 1.dp else 2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = resolvedTitle,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = if (isCompact) 15.sp else 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (entry.isFavorite) {
                            Icon(
                                imageVector = VetraIcons.Star,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(VetraIconSize.InlineStatus),
                            )
                        }
                    }
                    if (displaySubtitle.isNotBlank()) {
                        VetraForceLtr {
                            Text(
                                text = displaySubtitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Box(contentAlignment = Alignment.CenterEnd) {
                    when {
                        isMultiSelectActive -> Checkbox(checked = isSelected, onCheckedChange = { onClick() })
                        isRecycleBin && !isReadOnly -> OutlinedButton(
                            onClick = onRestoreClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(stringResource(R.string.vault_restore), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        otpSnapshot != null -> VaultEntryOtpBadge(
                            otpSnapshot = otpSnapshot,
                            nextOtpCode = nextOtpCode,
                            isScreenRecordingActive = isScreenRecordingActive,
                            isMultiSelectActive = false,
                            onCopyOtp = onCopyOtp,
                        )
                        entry.kind == EntryKind.Login -> {
                            val qcConfig = LocalVaultQuickCopyConfig.current
                            if (showQuickCopyActions && qcConfig.enabled) {
                                IconButton(
                                    onClick = { haptics.confirm(); onQuickCopy() },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = VetraIcons.Copy,
                                        contentDescription = stringResource(R.string.vault_copy_password),
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(VetraIconSize.Action),
                                    )
                                }
                            }
                        }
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
                    SwipeToDismissBoxValue.StartToEnd -> scheme.primaryContainer
                    SwipeToDismissBoxValue.EndToStart -> scheme.errorContainer
                    SwipeToDismissBoxValue.Settled -> Color.Transparent
                }
                val fgColor = if (isStartToEnd) scheme.onPrimaryContainer else scheme.onErrorContainer
                Box(
                    modifier = Modifier.fillMaxSize().clip(shape).background(bgColor).padding(horizontal = 20.dp),
                    contentAlignment = if (isStartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    if (direction != SwipeToDismissBoxValue.Settled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val label = stringResource(if (isStartToEnd) R.string.vault_swipe_favorite else R.string.vault_swipe_trash)
                            Icon(
                                imageVector = if (isStartToEnd) VetraIcons.Star else VetraActionIcons.Delete,
                                contentDescription = label,
                                tint = fgColor,
                                modifier = Modifier.size(VetraIconSize.Action),
                            )
                            Text(label, style = MaterialTheme.typography.labelLarge, color = fgColor)
                        }
                    }
                }
            },
            content = { rowCard() },
        )
    }
}
