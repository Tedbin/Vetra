package dev.tedbin.vetra

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.MonicaM3eProgressIndicator
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

/**
 * Monica Pass `TotpCodeCard` 1:1 port:
 * - `MonicaItemCard(shape = RoundedCornerShape(8.dp))`, `12.dp` padding, `spacedBy(8.dp)`
 * - Header: `40.dp` avatar + `12.dp` spacer + `titleMedium` Bold + `bodySmall` subtitle + Pin + `MoreVert` menu
 * - Code: `32.sp` (`28.sp` Steam) `FontFamily.Monospace` `ExtraBold`, `TextAutoSize(12.sp..codeFontSize)`
 * - `"Next"` column: `88.dp`, always `primary` label + `FontFamily.Monospace` auto-sized value
 * - Countdown: `12.dp` `MonicaM3eProgressIndicator` (elapsed fill `1f - smoothProgress`, `error` when `<= 5s`) + `bodySmall` seconds
 */
@Composable
internal fun AuthenticatorTotpCard(
    @Suppress("UNUSED_PARAMETER") index: Int = 0,
    @Suppress("UNUSED_PARAMETER") count: Int = 1,
    entry: EntrySummary,
    snapshot: OtpCodeSnapshot?,
    nextSnapshot: OtpCodeSnapshot?,
    isScreenRecordingActive: Boolean,
    onCardClick: () -> Unit,
    onCopyClick: () -> Unit,
    onCopyResolved: ((CopyableOtpResolution) -> Unit)? = null,
    onPinLiveNotification: (() -> Unit)? = null,
    isPinnedLiveNotification: Boolean = false,
    onEditClick: (() -> Unit)? = null,
    onShowQrClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    isSteam: Boolean = entry.kind == EntryKind.SteamGuard,
) {
    val code = snapshot?.code.orEmpty()
    val remaining = (snapshot?.remainingSec ?: 30).coerceAtLeast(0)
    val period = (snapshot?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = remaining in 1..5
    val displayCode = formatAuthenticatorDisplayCode(code, isSteam)
    val placeholderCode = if (isSteam) "•• •••" else "••• •••"
    val codeFontSize = if (isSteam) 28.sp else 32.sp
    val codeColor = when {
        isWarning -> MaterialTheme.colorScheme.error
        isSteam -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val reducedMotion = isVetraReducedMotionEnabled
    val smoothRemaining = rememberSmoothRemainingProgress(remaining, period, reducedMotion)

    ExpiringOtpVibrationEffect(isWarning && code.isNotBlank(), period, remaining)

    val handleCopy: () -> Unit = {
        val resolution = resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)
        if (onCopyResolved != null) onCopyResolved(resolution) else onCopyClick()
    }

    MonicaItemCard(
        shape = RoundedCornerShape(8.dp),
        onClick = if (isScreenRecordingActive) null else if (code.isNotBlank()) handleCopy else onCardClick,
        modifier = Modifier
            .fillMaxWidth()
            .vetraSharedEntryBounds(entry.uuid),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isSteam) {
                            VetraStatusPill(
                                text = "Steam",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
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
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onPinLiveNotification != null) {
                        PinLiveNotificationButton(isPinnedLiveNotification, onPinLiveNotification)
                    }
                    AuthenticatorTotpQuickActionMenu(
                        canCopy = !isScreenRecordingActive && code.isNotBlank(),
                        onCopy = handleCopy,
                        onEdit = onEditClick,
                        onShowQr = onShowQrClick,
                        onDelete = onDeleteClick,
                    )
                }
            }

            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    maskText = placeholderCode,
                    accessibilityDescription = stringResource(R.string.authenticator_masked_code_desc),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    DisableSelection {
                        VetraForceLtr {
                            BasicText(
                                text = displayCode.ifBlank { placeholderCode },
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    color = codeColor,
                                    fontSize = codeFontSize,
                                    lineHeight = (codeFontSize.value + 4).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFeatureSettings = "tnum, zero",
                                    letterSpacing = 1.4.sp,
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Visible,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 12.sp,
                                    maxFontSize = codeFontSize,
                                    stepSize = 1.sp,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .vetraOtpWarningPulse(isWarning && code.isNotBlank()),
                            )
                        }
                    }

                    val nextFormatted = nextSnapshot?.code
                        ?.takeIf { it.isNotBlank() }
                        ?.let { formatAuthenticatorDisplayCode(it, isSteam) }
                        ?: placeholderCode
                    Column(
                        modifier = Modifier
                            .width(88.dp)
                            .padding(start = 8.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = "Next",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                        DisableSelection {
                            VetraForceLtr {
                                BasicText(
                                    text = nextFormatted,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFeatureSettings = "tnum, zero",
                                        textAlign = TextAlign.End,
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Visible,
                                    autoSize = TextAutoSize.StepBased(
                                        minFontSize = 8.sp,
                                        maxFontSize = 12.sp,
                                        stepSize = 1.sp,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MonicaM3eProgressIndicator(
                    progress = (1f - smoothRemaining).coerceIn(0f, 1f),
                    isWarning = isWarning,
                    modifier = Modifier.weight(1f),
                )
                VetraForceLtr {
                    Text(
                        text = "${remaining}s",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum, zero",
                        ),
                        color = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
