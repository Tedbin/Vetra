package dev.tedbin.vetra.feature.steam

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.LocalVetraOledPureBlack
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.MonicaItemCardShape
import dev.tedbin.vetra.core.designsystem.MonicaM3eProgressIndicator
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SteamGuardMetadata
import java.util.Locale

internal fun formatSteamCodeSpaced(rawCode: String): String {
    val clean = rawCode.trim().uppercase(Locale.US)
    return if (clean.length == 5) "${clean.substring(0, 2)} ${clean.substring(2)}" else clean
}

private fun Modifier.steamOtpWarningPulse(isWarning: Boolean): Modifier = composed {
    if (!isWarning || isVetraReducedMotionEnabled) return@composed this
        val transition = rememberInfiniteTransition(label = "steam_otp_warning_pulse")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "steam_otp_warning_alpha",
        )
    this.graphicsLayer { this.alpha = alpha }
}

@Composable
internal fun monicaSteamCardBorder(): BorderStroke? {
    val policy = LocalVetraVisualPolicy.current
    val forceBorder = LocalVetraOledPureBlack.current || policy.isOledPureBlack || policy.isSolidSurfaceForced
    return if (forceBorder) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null
}

@Composable
internal fun SteamTokenHeroCard(
    account: SteamGuardMetadata,
    otp: OtpCodeSnapshot?,
    timeOffsetSec: Long,
    isScreenRecordingActive: Boolean,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier,
    nextCode: String? = null,
) {
    val remaining = (otp?.remainingSec ?: 0).coerceAtLeast(0)
    val period = (otp?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = otp != null && remaining in 1..5
    val elapsedProgress = if (otp != null) ((period - remaining).toFloat() / period.toFloat()).coerceIn(0f, 1f) else 0f
    val codeColor = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val countdownColor = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

    MonicaItemCard(
        shape = MonicaItemCardShape,
        onClick = if (!isScreenRecordingActive && otp != null) ({ onCopyCode(otp.code.uppercase(Locale.US)) }) else null,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_steam_guard),
                        contentDescription = stringResource(R.string.steam_title),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.steam_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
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
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum, zero"),
                            color = countdownColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    maskText = "•• •••",
                    label = stringResource(R.string.steam_guard_badge),
                    accessibilityDescription = stringResource(R.string.steam_masked_code_desc),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val displayCode = formatSteamCodeSpaced(otp?.code ?: "-----")
                    DisableSelection {
                        VetraForceLtr {
                            BasicText(
                                text = displayCode,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    color = codeColor,
                                    fontSize = 28.sp,
                                    lineHeight = 34.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.5.sp,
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
                                    .weight(1f)
                                    .steamOtpWarningPulse(isWarning),
                            )
                        }
                    }
                    if (!nextCode.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .width(88.dp)
                                .padding(start = 8.dp),
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.steam_next_code_label),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                            DisableSelection {
                                VetraForceLtr {
                                    BasicText(
                                        text = formatSteamCodeSpaced(nextCode),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.End,
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        autoSize = TextAutoSize.StepBased(
                                            minFontSize = 8.sp,
                                            maxFontSize = 12.sp,
                                            stepSize = 1.sp,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (otp != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MonicaM3eProgressIndicator(
                        progress = elapsedProgress,
                        isWarning = isWarning,
                    )
                    Text(
                        text = stringResource(R.string.steam_remaining_offset, remaining, timeOffsetSec),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum, zero"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
        verticalArrangement = Arrangement.spacedBy(VetraSpacing.CardGap),
    ) {
        if (bundle != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = monicaSteamCardBorder(),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.steam_identity_section),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
                    )
                    val rows = listOf(
                        stringResource(R.string.steam_friend_code_label) to bundle.friendCode,
                        stringResource(R.string.steam_id64_label) to bundle.steamId64,
                        stringResource(R.string.steam_id3_label) to bundle.steamId3,
                        stringResource(R.string.steam_id2_label) to bundle.steamId2,
                    )
                    rows.forEachIndexed { idx, (label, value) ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SteamIdentityRow(label, value) { onCopyValue(value) }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = monicaSteamCardBorder(),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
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
                            TextButton(onClick = { onCopyValue(revealedRecoveryCode) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.steam_copy_value), maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(onClick = onHideRecoveryCode, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.steam_recovery_hide), maxLines = 1, softWrap = false)
                            }
                        } else {
                            OutlinedButton(onClick = onRequestRevealRecoveryCode, modifier = Modifier.heightIn(min = 48.dp)) {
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
private fun SteamIdentityRow(label: String, value: String, onCopy: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            VetraForceLtr {
                Text(text = value, style = VetraSecretTypography.otpInline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        TextButton(onClick = onCopy, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.steam_copy_value), maxLines = 1, softWrap = false)
        }
    }
}

@Composable
internal fun SteamConfirmationCard(
    @Suppress("UNUSED_PARAMETER") index: Int,
    @Suppress("UNUSED_PARAMETER") count: Int,
    item: SteamConfirmationItem,
    isBusy: Boolean,
    onReject: () -> Unit,
    onAllow: () -> Unit,
    isSelected: Boolean = false,
    showSelectionCheckbox: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = monicaSteamCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (showSelectionCheckbox && onToggleSelect != null) {
                    Checkbox(checked = isSelected, enabled = !isBusy, onCheckedChange = { onToggleSelect() })
                }
                Text(item.headline, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                VetraStatusPill(text = stringResource(R.string.steam_confirmation_badge), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (item.summary.isNotBlank()) {
                Text(text = item.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    enabled = !isBusy,
                    onClick = onReject,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.steam_reject), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    enabled = !isBusy,
                    onClick = onAllow,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.steam_allow), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
