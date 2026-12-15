package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraFaviconEnabled
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class VaultWalletSubFilter {
    ALL_WALLET,
    BANK_CARD,
    IDENTITY_DOC,
}

fun filterVaultEntriesForWallet(
    entries: List<EntrySummary>,
    walletFilterActive: Boolean,
    walletSubFilter: VaultWalletSubFilter,
): List<EntrySummary> {
    if (!walletFilterActive) return entries
    return when (walletSubFilter) {
        VaultWalletSubFilter.ALL_WALLET -> entries.filter {
            it.kind == EntryKind.BankCard || it.kind == EntryKind.IdentityDoc
        }
        VaultWalletSubFilter.BANK_CARD -> entries.filter { it.kind == EntryKind.BankCard }
        VaultWalletSubFilter.IDENTITY_DOC -> entries.filter { it.kind == EntryKind.IdentityDoc }
    }
}

private val SCROLLBAR_MONTH_YEAR_FMT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM yy", Locale.getDefault())

internal fun extractEntryDomain(entry: EntrySummary): String {
    val firstUrl = entry.urls.firstOrNull { it.isNotBlank() } ?: return entry.title
    val normalized = if ("://" in firstUrl) firstUrl else "https://$firstUrl"
    return runCatching { URI(normalized).host?.removePrefix("www.") }.getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: entry.title
}

internal fun resolveVaultScrollbarSectionLabel(
    lazyIndex: Int,
    sortOrder: VaultSortOrder,
    groupMode: VaultGroupMode,
    groupedSections: List<Pair<EntryKind, List<EntrySummary>>>,
    smartStackedSlots: List<VaultListSlot>,
    leadingItemOffset: Int,
    untitledFallback: String,
    kindLabelProvider: (EntryKind) -> String,
): String? {
    val contentIdx = lazyIndex - leadingItemOffset
    if (contentIdx < 0) return null

    if (groupMode == VaultGroupMode.BY_KIND) {
        var cursor = 0
        for ((kind, entries) in groupedSections) {
            val sectionSize = 1 + entries.size
            if (contentIdx < cursor + sectionSize) {
                return kindLabelProvider(kind)
            }
            cursor += sectionSize
        }
        return null
    }

    val slot = smartStackedSlots.getOrNull(contentIdx) ?: return null
    val entry = when (slot) {
        is VaultListSlot.Single -> slot.entry
        is VaultListSlot.DomainStack -> slot.entries.firstOrNull() ?: return null
    }
    return when (sortOrder) {
        VaultSortOrder.TITLE_ASC,
        VaultSortOrder.TITLE_DESC,
        -> entryAlphabetBucket(resolveEntryDisplayTitle(entry, untitledFallback)).toString()
        VaultSortOrder.DOMAIN -> entryAlphabetBucket(extractEntryDomain(entry)).toString()
        VaultSortOrder.MODIFIED_NEWEST,
        VaultSortOrder.MODIFIED_OLDEST,
        -> {
            val epoch = entry.updatedAtEpochSec
            if (epoch <= 0L) "—"
            else Instant.ofEpochSecond(epoch).atZone(ZoneId.systemDefault()).format(SCROLLBAR_MONTH_YEAR_FMT)
        }
    }
}

@Composable
internal fun VaultBatchDialogs(
    showBatchMoveDialog: Boolean,
    showBatchTagDialog: Boolean,
    batchTagInput: String,
    onBatchTagInputChange: (String) -> Unit,
    groups: List<GroupSummary>,
    selectedUuids: Set<String>,
    onMoveToGroup: (groupUuid: String) -> Unit,
    onAddTag: (tag: String) -> Unit,
    onDismissMove: () -> Unit,
    onDismissTag: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    if (showBatchMoveDialog) {
        VetraDialog(
            onDismissRequest = onDismissMove,
            title = stringResource(R.string.vault_batch_move),
            icon = VetraExtraIcons.MoveFolder,
            confirmButton = {
                TextButton(onClick = onDismissMove) { Text(stringResource(R.string.group_cancel)) }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.filter { !it.isRecycleBin }.forEach { grp ->
                    OutlinedButton(
                        onClick = { haptics.confirm(); onMoveToGroup(grp.uuid) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(grp.name) }
                }
            }
        }
    }

    if (showBatchTagDialog) {
        VetraDialog(
            onDismissRequest = onDismissTag,
            title = stringResource(R.string.vault_batch_tag),
            icon = VetraExtraIcons.Tag,
            confirmButton = {
                Button(
                    enabled = batchTagInput.isNotBlank() && selectedUuids.isNotEmpty(),
                    onClick = { haptics.confirm(); onAddTag(batchTagInput.trim()) },
                ) { Text(stringResource(R.string.group_save)) }
            },
            dismissButton = {
                TextButton(onClick = onDismissTag) { Text(stringResource(R.string.group_cancel)) }
            },
        ) {
            OutlinedTextField(
                value = batchTagInput,
                onValueChange = onBatchTagInputChange,
                label = { Text(stringResource(R.string.group_tag_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun VaultKdbx3UpgradeBanner(
    onUpgradeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visualPolicy = LocalVetraVisualPolicy.current
    val scheme = MaterialTheme.colorScheme
    val isLight = scheme.background.luminance() >= 0.5f
    val shadow = if (isLight && !visualPolicy.isOledPureBlack && !visualPolicy.isSolidSurfaceForced) 2.dp else 0.dp
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = scheme.tertiaryContainer,
        contentColor = scheme.onTertiaryContainer,
        border = visualPolicy.cardBorderStroke(scheme),
        shadowElevation = shadow,
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VetraSpacing.CardPaddingHorizontal, vertical = VetraSpacing.CardPaddingVertical),
            horizontalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = VetraActionIcons.Warning, contentDescription = null, modifier = Modifier.size(VetraIconSize.Action))
            Text(text = stringResource(R.string.vault_upgrade_kdbx3_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Button(onClick = onUpgradeClick) { Text(stringResource(R.string.vault_upgrade_kdbx3_action)) }
        }
    }
}

@Composable
internal fun VaultEntryOtpBadge(
    otpSnapshot: OtpCodeSnapshot,
    @Suppress("UNUSED_PARAMETER") nextOtpCode: String?,
    isScreenRecordingActive: Boolean,
    isMultiSelectActive: Boolean,
    onCopyOtp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canCopy = !isScreenRecordingActive && !isMultiSelectActive
    val isWarning = otpSnapshot.remainingSec <= 5
    val extended = LocalVetraExtendedColors.current
    val containerColor = if (isWarning) extended.otpWarning.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val contentColor = if (isWarning) extended.otpWarning else MaterialTheme.colorScheme.onSurface
    val formattedOtp = remember(otpSnapshot.code, isScreenRecordingActive) {
        if (isScreenRecordingActive) "••••••" else formatOtpCode(otpSnapshot.code)
    }
    val compactOtpStyle = VetraSecretTypography.otpInline.copy(fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp)
    VetraForceLtr {
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = canCopy, role = Role.Button) { onCopyOtp(otpSnapshot.code) },
            contentAlignment = Alignment.Center,
        ) {
            Surface(shape = RoundedCornerShape(10.dp), color = containerColor, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraOtpCountdownRing(
                        remainingSeconds = otpSnapshot.remainingSec,
                        periodSeconds = otpSnapshot.periodSec,
                        size = VetraIconSize.InlineStatus,
                        strokeWidth = 2.dp,
                        showSecondsText = false,
                    )
                    Text(text = formattedOtp, style = compactOtpStyle, color = contentColor, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
                }
            }
        }
    }
}

@Composable
internal fun VaultHomeQuickShortcutsRow(
    onOpenWalletCards: () -> Unit,
    onOpenSecureNotes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssistChip(
            onClick = onOpenWalletCards,
            leadingIcon = { Icon(VetraActionIcons.CreditCard, contentDescription = null, modifier = Modifier.size(VetraIconSize.InlineStatus)) },
            label = { Text(stringResource(R.string.vault_shortcut_wallet)) },
        )
        AssistChip(
            onClick = onOpenSecureNotes,
            leadingIcon = { Icon(VetraActionIcons.Description, contentDescription = null, modifier = Modifier.size(VetraIconSize.InlineStatus)) },
            label = { Text(stringResource(R.string.vault_shortcut_notes)) },
        )
    }
}

@Composable
internal fun VaultThreeTierEntryAvatar(
    title: String,
    urls: List<String> = emptyList(),
    iconKey: String? = null,
    fallbackIcon: ImageVector? = null,
    faviconEnabled: Boolean = LocalVetraFaviconEnabled.current,
    size: Dp = VetraIconSize.RowAvatar,
    cornerRadius: Dp = VetraAvatarTokens.ListRowCornerRadius,
    modifier: Modifier = Modifier,
    primaryUrl: String? = urls.firstOrNull(),
) {
    val effectiveUrls = remember(urls, primaryUrl) {
        when {
            primaryUrl.isNullOrBlank() -> urls
            primaryUrl in urls -> urls
            else -> listOf(primaryUrl) + urls
        }
    }
    VetraEntryAvatar(
        title = title,
        modifier = modifier,
        urls = effectiveUrls,
        iconKey = iconKey,
        fallbackIcon = fallbackIcon,
        faviconEnabled = faviconEnabled,
        size = size,
        cornerRadius = cornerRadius,
    )
}

internal fun sortVaultEntries(
    entries: List<EntrySummary>,
    sortOrder: VaultSortOrder,
    untitledFallback: String,
): List<EntrySummary> = when (sortOrder) {
    VaultSortOrder.TITLE_ASC -> entries.sortedWith(
        compareByDescending<EntrySummary> { it.isFavorite }.thenBy { resolveEntryDisplayTitle(it, untitledFallback).lowercase() },
    )
    VaultSortOrder.TITLE_DESC -> entries.sortedWith(
        compareByDescending<EntrySummary> { it.isFavorite }.thenByDescending { resolveEntryDisplayTitle(it, untitledFallback).lowercase() },
    )
    VaultSortOrder.MODIFIED_NEWEST -> entries.sortedByDescending { it.updatedAtEpochSec }
    VaultSortOrder.MODIFIED_OLDEST -> entries.sortedBy { it.updatedAtEpochSec }
    VaultSortOrder.DOMAIN -> entries.sortedBy { extractEntryDomain(it).lowercase() }
}

internal fun computeVaultLeadingItemCount(
    isScreenRecordingActive: Boolean,
    showKdbx3Banner: Boolean,
    showEmptyBinButton: Boolean,
    hasStatusMessage: Boolean,
    hasErrorMessage: Boolean,
): Int {
    var count = 1
    if (isScreenRecordingActive) count += 1
    if (showKdbx3Banner) count += 1
    if (showEmptyBinButton) count += 1
    if (hasStatusMessage) count += 1
    if (hasErrorMessage) count += 1
    return count
}
