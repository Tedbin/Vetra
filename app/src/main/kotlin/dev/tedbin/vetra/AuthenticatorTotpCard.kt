package dev.tedbin.vetra

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraOledPureBlack
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

enum class AuthenticatorLayoutMode { LIST, TILE_GRID }

data class CopyableOtpResolution(
    val code: String,
    val copiedNextCycle: Boolean,
)

fun resolveCopyableOtpCode(
    currentCode: String,
    nextCode: String?,
    remainingSeconds: Int,
    thresholdSeconds: Int = 5,
): CopyableOtpResolution =
    if (remainingSeconds in 1..thresholdSeconds && !nextCode.isNullOrBlank()) {
        CopyableOtpResolution(code = nextCode, copiedNextCycle = true)
    } else {
        CopyableOtpResolution(code = currentCode, copiedNextCycle = false)
    }

class OtpExpiringVibrationGuard(private val minIntervalMs: Long = 4_000L) {
    private var lastTriggeredCycleKey: String? = null
    private var lastTriggeredElapsedMs: Long = Long.MIN_VALUE

    @Synchronized
    fun shouldTrigger(cycleKey: String, elapsedRealtimeMs: Long): Boolean {
        if (cycleKey == lastTriggeredCycleKey) return false
        if (lastTriggeredElapsedMs != Long.MIN_VALUE && elapsedRealtimeMs - lastTriggeredElapsedMs < minIntervalMs) {
            return false
        }
        lastTriggeredCycleKey = cycleKey
        lastTriggeredElapsedMs = elapsedRealtimeMs
        return true
    }

    @Synchronized
    fun reset() {
        lastTriggeredCycleKey = null
        lastTriggeredElapsedMs = Long.MIN_VALUE
    }
}

val GlobalOtpExpiringVibrationGuard = OtpExpiringVibrationGuard()

private fun performGentleExpiringVibration(context: Context) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        if (!vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        } else {
            vibrator.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}

@Composable
internal fun ExpiringOtpVibrationEffect(
    isWarning: Boolean,
    periodSeconds: Int,
    remainingSeconds: Int,
    guard: OtpExpiringVibrationGuard = GlobalOtpExpiringVibrationGuard,
) {
    val context = LocalContext.current
    val reducedMotion = isVetraReducedMotionEnabled
    LaunchedEffect(isWarning, periodSeconds) {
        if (!isWarning || reducedMotion) return@LaunchedEffect
        val safePeriod = periodSeconds.coerceAtLeast(1)
        val cycleBucket = (System.currentTimeMillis() / 1_000L + remainingSeconds.coerceAtLeast(0)) / safePeriod
        if (guard.shouldTrigger("${safePeriod}s_$cycleBucket", SystemClock.elapsedRealtime())) {
            performGentleExpiringVibration(context)
        }
    }
}

/**
 * Draw-phase-only expiry alpha pulse (`graphicsLayer { alpha = ... }`) for the final 5 seconds.
 * Zero recomposition churn; disabled cleanly when reduced motion is active.
 */
internal fun Modifier.vetraOtpWarningPulse(isWarning: Boolean): Modifier = composed {
    val reducedMotion = isVetraReducedMotionEnabled
    if (!isWarning || reducedMotion) {
        this
    } else {
        val transition = rememberInfiniteTransition(label = "otp_warning_pulse")
        val pulseAlpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "otp_warning_alpha",
        )
        this.graphicsLayer { alpha = pulseAlpha }
    }
}

@Composable
internal fun monicaTotpCardBorder(): BorderStroke? {
    val visualPolicy = LocalVetraVisualPolicy.current
    val isOled = LocalVetraOledPureBlack.current || visualPolicy.isOledPureBlack
    return if (isOled || visualPolicy.isSolidSurfaceForced) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    } else {
        null
    }
}

@Composable
internal fun PinLiveNotificationButton(
    isPinned: Boolean,
    onClick: () -> Unit,
    iconSize: Dp = 18.dp,
) {
    val haptics = rememberVetraHaptics()
    IconButton(
        onClick = {
            haptics.segmentTick()
            onClick()
        },
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            imageVector = if (isPinned) VetraIcons.Star else VetraExtraIcons.StarOutline,
            contentDescription = stringResource(
                if (isPinned) R.string.authenticator_unpin_live_notification else R.string.authenticator_pin_live_notification,
            ),
            tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Monica `TotpCodeCard` port:
 * - `RoundedCornerShape(20.dp)` `surfaceContainerLow` card (`1.dp` border only in OLED/High-Contrast)
 * - `40.dp` avatar + `16.dp` spacing
 * - `BasicText` + `TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 32.sp)` (`TextOverflow.Visible`)
 * - Always-reserved `88.dp` right-aligned `"Next"` code column + slim `3.dp` `VetraOtpLinearProgress` + countdown seconds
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
    isSteam: Boolean = entry.kind == EntryKind.SteamGuard,
) {
    val extendedColors = LocalVetraExtendedColors.current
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

    val handleCopy: () -> Unit = {
        val resolution = resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)
        if (onCopyResolved != null) onCopyResolved(resolution) else onCopyClick()
    }

    Surface(
        onClick = if (code.isNotBlank()) handleCopy else onCardClick,
        enabled = !isScreenRecordingActive,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = monicaTotpCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .vetraSharedEntryBounds(entry.uuid),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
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
                            fontWeight = FontWeight.SemiBold,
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
                if (onPinLiveNotification != null) {
                    PinLiveNotificationButton(isPinnedLiveNotification, onPinLiveNotification)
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
                                style = VetraSecretTypography.otpInline.copy(
                                    color = codeColor,
                                    fontSize = 32.sp,
                                    lineHeight = 36.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.6.sp,
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Visible,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 12.sp,
                                    maxFontSize = 32.sp,
                                    stepSize = 1.sp,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .vetraOtpWarningPulse(isWarning && code.isNotBlank()),
                            )
                        }
                    }

                    // Dedicated always-reserved 88.dp "Next" code column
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
                            color = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                        DisableSelection {
                            VetraForceLtr {
                                BasicText(
                                    text = nextFormatted,
                                    style = MaterialTheme.typography.labelSmall.copy(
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
                VetraOtpLinearProgress(
                    remainingSeconds = remaining,
                    periodSeconds = period,
                    height = 3.dp,
                    modifier = Modifier.weight(1f),
                )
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
            }
        }
    }
}
