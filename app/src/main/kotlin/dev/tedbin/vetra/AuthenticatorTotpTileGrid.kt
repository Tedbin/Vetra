package dev.tedbin.vetra

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

@Composable
internal fun AuthenticatorFilterRow(
    selectedFilter: String,
    allCount: Int,
    totpCount: Int,
    steamCount: Int,
    onSelectFilter: (String) -> Unit,
) {
    val haptics = rememberVetraHaptics()
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            Triple("ALL", R.string.authenticator_filter_all, allCount),
            Triple("TOTP", R.string.authenticator_filter_totp, totpCount),
            Triple("STEAM", R.string.authenticator_filter_steam, steamCount),
        ).forEach { (key, resId, count) ->
            VetraFilterPill(
                label = "${stringResource(resId)} · $count",
                selected = selectedFilter == key,
                onClick = {
                    haptics.segmentTick()
                    onSelectFilter(key)
                },
            )
        }
    }
}

@Composable
internal fun AuthenticatorEmptyStateCard(
    isSearchActive: Boolean,
    isSteamFilter: Boolean,
    onActionClick: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VetraEmptyIllustration(
                kind = if (isSearchActive) {
                    VetraEmptyIllustrationKind.NO_SEARCH_RESULTS
                } else {
                    VetraEmptyIllustrationKind.EMPTY_AUTHENTICATOR
                },
            )
            Text(
                text = stringResource(R.string.authenticator_empty_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.authenticator_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = {
                    haptics.confirm()
                    onActionClick()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(if (isSteamFilter) R.string.authenticator_open_steam_guard else R.string.authenticator_import_qr))
            }
        }
    }
}

/**
 * Compact 2-column tile grid for Authenticator TOTP / Steam Guard items.
 */
@Composable
internal fun AuthenticatorTotpTileGrid(
    entries: List<EntrySummary>,
    snapshots: Map<String, OtpCodeSnapshot>,
    nextSnapshots: Map<String, OtpCodeSnapshot>,
    isScreenRecordingActive: Boolean,
    pinnedEntryId: String? = null,
    steamEntryUuids: Set<String> = emptySet(),
    onCardClick: (EntrySummary) -> Unit,
    onCopyResolved: (EntrySummary, CopyableOtpResolution) -> Unit,
    onPinLiveNotification: ((EntrySummary) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.chunked(2).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { entry ->
                    AuthenticatorTotpTileCard(
                        entry = entry,
                        isSteam = isSteamAuthenticatorEntry(entry, steamEntryUuids),
                        snapshot = snapshots[entry.uuid],
                        nextSnapshot = nextSnapshots[entry.uuid],
                        isScreenRecordingActive = isScreenRecordingActive,
                        isPinnedLiveNotification = pinnedEntryId == entry.uuid,
                        onCardClick = { onCardClick(entry) },
                        onCopyResolved = { resolution -> onCopyResolved(entry, resolution) },
                        onPinLiveNotification = onPinLiveNotification?.let { cb -> { cb(entry) } },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Single compact tile card for the 2-column Authenticator grid view.
 */
@Composable
internal fun AuthenticatorTotpTileCard(
    entry: EntrySummary,
    snapshot: OtpCodeSnapshot?,
    nextSnapshot: OtpCodeSnapshot?,
    isScreenRecordingActive: Boolean,
    isPinnedLiveNotification: Boolean = false,
    onCardClick: () -> Unit,
    onCopyResolved: (CopyableOtpResolution) -> Unit,
    onPinLiveNotification: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    isSteam: Boolean = entry.kind == EntryKind.SteamGuard,
) {
    val extendedColors = LocalVetraExtendedColors.current
    val code = snapshot?.code.orEmpty()
    val remaining = snapshot?.remainingSec ?: 30
    val period = (snapshot?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = remaining in 1..5
    val displayCode = formatAuthenticatorDisplayCode(code, isSteam)
    val placeholderCode = if (isSteam) "•••••" else "••• •••"

    ExpiringOtpVibrationEffect(isWarning && code.isNotBlank(), period, remaining)

    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        modifier = modifier.vetraSharedEntryBounds(entry.uuid),
        onClick = if (isScreenRecordingActive) null else ({
            val resolved = resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)
            if (resolved.code.isNotBlank()) onCopyResolved(resolved) else onCardClick()
        }),
        containerColor = VetraM3eTokens.listCardContainerColor(),
        border = VetraM3eTokens.cardBorderStroke(),
        contentPadding = PaddingValues(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VetraEntryAvatar(
                    title = entry.title,
                    urls = entry.urls,
                    iconKey = entry.iconKey,
                    fallbackIcon = if (isSteam) VetraIcons.Authenticator else null,
                    size = 32.dp,
                    cornerRadius = 10.dp,
                )
                if (onPinLiveNotification != null) {
                    PinLiveNotificationButton(isPinnedLiveNotification, onPinLiveNotification, iconSize = 18.dp)
                }
            }
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    maskText = placeholderCode,
                    accessibilityDescription = stringResource(R.string.authenticator_masked_code_desc),
                )
            } else {
                VetraForceLtr {
                    Text(
                        text = displayCode.ifBlank { placeholderCode },
                        style = VetraSecretTypography.otpInline,
                        color = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val tileNextCode = nextSnapshot?.code
            if (isWarning && !isScreenRecordingActive && !tileNextCode.isNullOrBlank()) {
                VetraForceLtr {
                    Text(
                        text = stringResource(
                            R.string.authenticator_next_code,
                            formatAuthenticatorDisplayCode(tileNextCode, isSteam),
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum, zero"),
                        color = extendedColors.otpWarning,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            VetraOtpLinearProgress(
                remainingSeconds = remaining.coerceAtLeast(0),
                periodSeconds = period,
                height = 2.5.dp,
            )
        }
    }
}
