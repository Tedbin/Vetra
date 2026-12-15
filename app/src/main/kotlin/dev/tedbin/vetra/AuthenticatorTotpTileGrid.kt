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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraFilterPill
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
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
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = monicaTotpCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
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
    gridState: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    headerContent: (LazyGridScope.() -> Unit)? = null,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        headerContent?.invoke(this)
        items(
            items = entries,
            key = { it.uuid },
        ) { entry ->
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
            )
        }
    }
}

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
    val code = snapshot?.code.orEmpty()
    val remaining = (snapshot?.remainingSec ?: 30).coerceAtLeast(0)
    val period = (snapshot?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = remaining in 1..5
    val displayCode = formatAuthenticatorDisplayCode(code, isSteam)
    val placeholderCode = if (isSteam) "•••••" else "••• •••"
    val codeColor = when {
        isWarning -> MaterialTheme.colorScheme.error
        isSteam -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    ExpiringOtpVibrationEffect(isWarning && code.isNotBlank(), period, remaining)

    Surface(
        onClick = {
            val resolved = resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)
            if (resolved.code.isNotBlank()) onCopyResolved(resolved) else onCardClick()
        },
        enabled = !isScreenRecordingActive,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = monicaTotpCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .vetraSharedEntryBounds(entry.uuid),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                    size = 40.dp,
                    cornerRadius = VetraAvatarTokens.ListRowCornerRadius,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    VetraForceLtr {
                        Text(
                            text = "${remaining}s",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum, zero",
                                fontWeight = FontWeight.Medium,
                            ),
                            color = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (onPinLiveNotification != null) {
                        PinLiveNotificationButton(isPinnedLiveNotification, onPinLiveNotification, iconSize = 16.dp)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        text = entry.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    maskText = placeholderCode,
                    accessibilityDescription = stringResource(R.string.authenticator_masked_code_desc),
                )
            } else {
                DisableSelection {
                    VetraForceLtr {
                        BasicText(
                            text = displayCode.ifBlank { placeholderCode },
                            style = VetraSecretTypography.otpInline.copy(
                                color = codeColor,
                                fontSize = 28.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.2.sp,
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                            autoSize = TextAutoSize.StepBased(
                                minFontSize = 12.sp,
                                maxFontSize = 28.sp,
                                stepSize = 1.sp,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .vetraOtpWarningPulse(isWarning && code.isNotBlank()),
                        )
                    }
                }
            }
            val nextFormatted = nextSnapshot?.code
                ?.takeIf { it.isNotBlank() }
                ?.let { formatAuthenticatorDisplayCode(it, isSteam) }
                ?: placeholderCode
            if (!isScreenRecordingActive) {
                DisableSelection {
                    VetraForceLtr {
                        BasicText(
                            text = stringResource(R.string.authenticator_next_code, nextFormatted),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (isWarning) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontFeatureSettings = "tnum, zero",
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                            autoSize = TextAutoSize.StepBased(
                                minFontSize = 8.sp,
                                maxFontSize = 11.sp,
                                stepSize = 1.sp,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            VetraOtpLinearProgress(
                remainingSeconds = remaining,
                periodSeconds = period,
                height = 3.dp,
            )
        }
    }
}
