package dev.tedbin.vetra.feature.steam

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraGroupedSection
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import java.util.Locale

private fun Modifier.steamOtpWarningPulse(isWarning: Boolean): Modifier = composed {
    val reducedMotion = isVetraReducedMotionEnabled
    if (!isWarning || reducedMotion) {
        this
    } else {
        val transition = rememberInfiniteTransition(label = "steam_otp_warning_pulse")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "steam_otp_warning_alpha",
        )
        val scale by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.985f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "steam_otp_warning_scale",
        )
        this.graphicsLayer {
            this.alpha = alpha
            this.scaleX = scale
            this.scaleY = scale
        }
    }
}

/**
 * Ente Auth minimalist Steam Guard card:
 * - Zero-shadow `14.dp` neutral container (no colored hero banner).
 * - Compact `34.dp` neutral icon container + crisp issuer & account subtitle.
 * - Large tabular monospace 5-char code (`overflow = TextOverflow.Visible`, never ellipsized).
 * - Slim `2.dp` horizontal progress bar + countdown seconds + whole-card tap-to-copy.
 */
@Composable
internal fun SteamTokenHeroCard(
    account: SteamGuardMetadata,
    otp: OtpCodeSnapshot?,
    timeOffsetSec: Long,
    isScreenRecordingActive: Boolean,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extendedColors = LocalVetraExtendedColors.current
    val remaining = (otp?.remainingSec ?: 0).coerceAtLeast(0)
    val period = (otp?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = otp != null && remaining in 1..5
    val codeColor = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.onSurface
    val countdownColor = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.onSurfaceVariant

    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        modifier = modifier,
        onClick = if (isScreenRecordingActive || otp == null) {
            null
        } else {
            { onCopyCode(otp.code.uppercase(Locale.US)) }
        },
        containerColor = VetraM3eTokens.listCardContainerColor(),
        border = VetraM3eTokens.cardBorderStroke(),
        shadowElevation = 0.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_steam_guard),
                        contentDescription = stringResource(R.string.steam_title),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = stringResource(R.string.steam_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = account.accountName.ifBlank { account.steamId },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (otp != null) {
                    VetraForceLtr {
                        Text(
                            text = "${remaining}s",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum, zero",
                                fontWeight = FontWeight.Medium,
                            ),
                            color = countdownColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    maskText = "•••••",
                    label = stringResource(R.string.steam_guard_badge),
                    accessibilityDescription = stringResource(R.string.steam_masked_code_desc),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val displayCode = (otp?.code ?: "-----").uppercase(Locale.US)
                    VetraForceLtr {
                        BasicText(
                            text = displayCode,
                            style = VetraSecretTypography.otpHero.copy(
                                color = codeColor,
                                fontSize = 30.sp,
                                lineHeight = 34.sp,
                                letterSpacing = 2.4.sp,
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                            autoSize = TextAutoSize.StepBased(
                                minFontSize = 20.sp,
                                maxFontSize = 30.sp,
                                stepSize = 1.sp,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .steamOtpWarningPulse(isWarning),
                        )
                    }
                    if (otp != null) {
                        Icon(
                            imageVector = VetraIcons.Copy,
                            contentDescription = stringResource(R.string.steam_copy_code),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (otp != null) {
                VetraOtpLinearProgress(
                    remainingSeconds = remaining,
                    periodSeconds = period,
                    height = 2.dp,
                )
                Text(
                    text = stringResource(
                        R.string.steam_remaining_offset,
                        remaining,
                        timeOffsetSec,
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum, zero"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun SteamIdentityAndRecoveryCard(
    steamIdRaw: String,
    revealedRecoveryCode: String?,
    isScreenRecordingActive: Boolean,
    onCopyValue: (String) -> Unit,
    onRequestRevealRecoveryCode: () -> Unit,
    onHideRecoveryCode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bundle = SteamIdFormatter.formatFromAny(steamIdRaw)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
    ) {
        if (bundle != null) {
            VetraGroupedSection {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.steam_identity_section),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
                    )
                    SteamIdentityRow(
                        label = stringResource(R.string.steam_friend_code_label),
                        value = bundle.friendCode,
                        onCopy = { onCopyValue(bundle.friendCode) },
                    )
                    VetraHairlineDivider()
                    SteamIdentityRow(
                        label = stringResource(R.string.steam_id64_label),
                        value = bundle.steamId64,
                        onCopy = { onCopyValue(bundle.steamId64) },
                    )
                    VetraHairlineDivider()
                    SteamIdentityRow(
                        label = stringResource(R.string.steam_id3_label),
                        value = bundle.steamId3,
                        onCopy = { onCopyValue(bundle.steamId3) },
                    )
                    VetraHairlineDivider()
                    SteamIdentityRow(
                        label = stringResource(R.string.steam_id2_label),
                        value = bundle.steamId2,
                        onCopy = { onCopyValue(bundle.steamId2) },
                    )
                }
            }
        }

        VetraGroupedSection {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                if (isScreenRecordingActive) {
                    VetraMaskedSecretBox(
                        maskText = "R•••••",
                        label = stringResource(R.string.steam_recovery_code_label),
                        accessibilityDescription = stringResource(R.string.steam_masked_recovery_desc),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.steam_recovery_code_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val shownRecovery = revealedRecoveryCode?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.steam_recovery_masked)
                            VetraForceLtr {
                                Text(
                                    text = shownRecovery,
                                    style = VetraSecretTypography.passwordMono,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        if (!revealedRecoveryCode.isNullOrBlank()) {
                            TextButton(
                                onClick = { onCopyValue(revealedRecoveryCode) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.steam_copy_value), maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = onHideRecoveryCode,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.steam_recovery_hide), maxLines = 1, softWrap = false)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onRequestRevealRecoveryCode,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.steam_recovery_reveal), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SteamIdentityRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VetraForceLtr {
                Text(
                    text = value,
                    style = VetraSecretTypography.otpInline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TextButton(
            onClick = onCopy,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.steam_copy_value), maxLines = 1, softWrap = false)
        }
    }
}

@Composable
internal fun SteamConfirmationCard(
    index: Int,
    count: Int,
    item: SteamConfirmationItem,
    isBusy: Boolean,
    onReject: () -> Unit,
    onAllow: () -> Unit,
) {
    VetraConnectedCard(
        index = index,
        count = count,
        containerColor = VetraM3eTokens.listCardContainerColor(),
        border = VetraM3eTokens.cardBorderStroke(),
        shadowElevation = 0.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.headline,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                VetraStatusPill(
                    text = stringResource(R.string.steam_confirmation_badge),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.summary.isNotBlank()) {
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = onReject,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.steam_reject),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    enabled = !isBusy,
                    onClick = onAllow,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.steam_allow),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
