package dev.tedbin.vetra.feature.steam

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraOledPureBlack
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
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

@Composable
internal fun SteamTokenHeroCard(
    account: SteamGuardMetadata,
    otp: OtpCodeSnapshot?,
    timeOffsetSec: Long,
    theme: SteamCardTheme,
    isScreenRecordingActive: Boolean,
    onSelectTheme: (SteamCardTheme) -> Unit,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visualPolicy = LocalVetraVisualPolicy.current
    val showBorder = LocalVetraOledPureBlack.current ||
        visualPolicy.isOledPureBlack ||
        visualPolicy.isSolidSurfaceForced ||
        theme == SteamCardTheme.MIDNIGHT
    val isWarning = otp != null && otp.remainingSec in 1..5
    Box(
        modifier = modifier
            .fillMaxWidth()
            .steamCardBackdrop(theme = theme, showBorder = showBorder)
            .padding(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = theme.accent.copy(alpha = 0.16f),
                    border = if (showBorder) BorderStroke(1.dp, theme.accent.copy(alpha = 0.42f)) else null,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_steam_guard),
                            contentDescription = stringResource(R.string.steam_title),
                            tint = theme.accent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.steam_header_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = account.accountName.ifBlank { account.steamId },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (otp != null) {
                    VetraOtpCountdownRing(
                        remainingSeconds = otp.remainingSec.coerceAtLeast(0),
                        periodSeconds = otp.periodSec.coerceAtLeast(1),
                    )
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
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val displayCode = (otp?.code ?: "-----").uppercase(Locale.US)
                        val codeColor = if (isWarning) theme.warningColor else theme.accent
                        VetraForceLtr {
                            BasicText(
                                text = displayCode,
                                style = VetraSecretTypography.otpHero.copy(color = codeColor),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 20.sp,
                                    maxFontSize = 32.sp,
                                    stepSize = 1.sp,
                                ),
                                modifier = Modifier.steamOtpWarningPulse(isWarning),
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.steam_remaining_offset,
                                otp?.remainingSec ?: 0,
                                timeOffsetSec,
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum, zero"),
                            color = theme.subtleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (otp != null) {
                        Button(
                            onClick = { onCopyCode(otp.code.uppercase(Locale.US)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.accent,
                                contentColor = theme.onAccent,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.steam_copy_code),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            if (otp != null) {
                VetraOtpLinearProgress(
                    remainingSeconds = otp.remainingSec,
                    periodSeconds = otp.periodSec,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SteamCardTheme.entries.forEach { option ->
                    val labelRes = when (option) {
                        SteamCardTheme.CLASSIC -> R.string.steam_card_theme_classic
                        SteamCardTheme.CYBER -> R.string.steam_card_theme_cyber
                        SteamCardTheme.MIDNIGHT -> R.string.steam_card_theme_midnight
                    }
                    val isSelected = theme == option
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectTheme(option) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.08f),
                            labelColor = theme.subtleText,
                            selectedContainerColor = theme.accent,
                            selectedLabelColor = theme.onAccent,
                        ),
                        border = if (showBorder || isSelected) {
                            FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = theme.accent.copy(alpha = 0.35f),
                                selectedBorderColor = theme.accent,
                            )
                        } else {
                            null
                        },
                        label = {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                    )
                }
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
        verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing),
    ) {
        if (bundle != null) {
            VetraConnectedCard(
                position = ConnectedCardPosition.First,
                containerColor = VetraM3eTokens.listCardContainerColor(),
                border = VetraM3eTokens.cardBorderStroke(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.steam_identity_section),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    SteamIdentityRow(
                        label = stringResource(R.string.steam_friend_code_label),
                        value = bundle.friendCode,
                        onCopy = { onCopyValue(bundle.friendCode) },
                    )
                    SteamIdentityRow(
                        label = stringResource(R.string.steam_id64_label),
                        value = bundle.steamId64,
                        onCopy = { onCopyValue(bundle.steamId64) },
                    )
                    SteamIdentityRow(
                        label = stringResource(R.string.steam_id3_label),
                        value = bundle.steamId3,
                        onCopy = { onCopyValue(bundle.steamId3) },
                    )
                    SteamIdentityRow(
                        label = stringResource(R.string.steam_id2_label),
                        value = bundle.steamId2,
                        onCopy = { onCopyValue(bundle.steamId2) },
                    )
                }
            }
        }

        VetraConnectedCard(
            position = if (bundle != null) ConnectedCardPosition.Last else ConnectedCardPosition.Single,
            containerColor = VetraM3eTokens.listCardContainerColor(),
            border = VetraM3eTokens.cardBorderStroke(),
            contentPadding = PaddingValues(16.dp),
        ) {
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

@Composable
private fun SteamIdentityRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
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
