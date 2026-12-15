package dev.tedbin.vetra

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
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

/**
 * Resolved OTP code to copy on tap; switches to next cycle when remaining <= [thresholdSeconds].
 */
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

/**
 * Global anti-overlap haptic guard so multiple 2FA cards entering the final 5-second
 * window simultaneously trigger at most one gentle vibration per cycle.
 */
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
 * Draw-layer-only subtle pulse (`graphicsLayer`) during the final 5-second OTP warning window.
 * Avoids card recomposition and disables cleanly when reduced motion is active.
 */
internal fun Modifier.vetraOtpWarningPulse(isWarning: Boolean): Modifier = composed {
    val reducedMotion = isVetraReducedMotionEnabled
    if (!isWarning || reducedMotion) {
        this
    } else {
        val transition = rememberInfiniteTransition(label = "otp_warning_pulse")
        val pulseAlpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.68f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 480),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "otp_warning_alpha",
        )
        val pulseScale by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.02f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 480),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "otp_warning_scale",
        )
        this.graphicsLayer {
            alpha = pulseAlpha
            scaleX = pulseScale
            scaleY = pulseScale
        }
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
 * Ente Auth minimalist TOTP / Steam Guard card:
 * - Zero-shadow `14.dp` neutral container (`VetraM3eTokens.listCardContainerColor()`).
 * - Compact `34.dp` neutral/favicon avatar + crisp issuer & account subtitle header.
 * - Large tabular monospace live code (`overflow = TextOverflow.Visible`, never ellipsized).
 * - Slim `2.dp` horizontal progress bar + countdown seconds + muted gray `Next: XXX XXX` preview.
 * - Whole-card tap-to-copy (preserving clipboard auto-clear).
 */
@Composable
internal fun AuthenticatorTotpCard(
    index: Int,
    count: Int,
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
    val codeColor = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.onSurface
    val countdownColor = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.onSurfaceVariant

    ExpiringOtpVibrationEffect(isWarning && code.isNotBlank(), period, remaining)

    val handleCopy: () -> Unit = {
        val resolution = resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)
        if (onCopyResolved != null) onCopyResolved(resolution) else onCopyClick()
    }

    val cardPosition = if (count <= 1) {
        ConnectedCardPosition.Single
    } else {
        ConnectedCardPosition.fromIndex(index = index, count = count)
    }

    VetraConnectedCard(
        position = cardPosition,
        modifier = Modifier.vetraSharedEntryBounds(entry.uuid),
        onClick = if (isScreenRecordingActive) null else {
            if (code.isNotBlank()) handleCopy else onCardClick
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
                VetraEntryAvatar(
                    title = entry.title,
                    urls = entry.urls,
                    iconKey = entry.iconKey,
                    fallbackIcon = if (isSteam) VetraIcons.Authenticator else null,
                    size = 34.dp,
                    cornerRadius = 9.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isSteam) {
                            VetraStatusPill(
                                text = "Steam",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VetraForceLtr {
                        BasicText(
                            text = displayCode.ifBlank { placeholderCode },
                            style = VetraSecretTypography.otpInline.copy(
                                color = codeColor,
                                fontSize = 28.sp,
                                lineHeight = 32.sp,
                                letterSpacing = 1.8.sp,
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                            autoSize = TextAutoSize.StepBased(
                                minFontSize = 18.sp,
                                maxFontSize = 28.sp,
                                stepSize = 1.sp,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .vetraOtpWarningPulse(isWarning && code.isNotBlank()),
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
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
                        val nextCode = nextSnapshot?.code
                        if (!nextCode.isNullOrBlank()) {
                            VetraForceLtr {
                                BasicText(
                                    text = stringResource(
                                        R.string.authenticator_next_code,
                                        formatAuthenticatorDisplayCode(nextCode, isSteam),
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if (isWarning) {
                                            extendedColors.otpWarning
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                        },
                                        fontFeatureSettings = "tnum, zero",
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Visible,
                                    autoSize = TextAutoSize.StepBased(
                                        minFontSize = 10.sp,
                                        maxFontSize = 12.sp,
                                        stepSize = 1.sp,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            VetraOtpLinearProgress(
                remainingSeconds = remaining,
                periodSeconds = period,
                height = 2.dp,
            )
        }
    }
}
