package dev.tedbin.vetra

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.formatOtpCode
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
    val reducedMotion = LocalVetraVisualPolicy.current.isReducedMotionEnabled
    LaunchedEffect(isWarning, periodSeconds) {
        if (!isWarning || reducedMotion) return@LaunchedEffect
        val safePeriod = periodSeconds.coerceAtLeast(1)
        val cycleBucket = (System.currentTimeMillis() / 1_000L + remainingSeconds.coerceAtLeast(0)) / safePeriod
        if (guard.shouldTrigger("${safePeriod}s_$cycleBucket", SystemClock.elapsedRealtime())) {
            performGentleExpiringVibration(context)
        }
    }
}

@Composable
internal fun PinLiveNotificationButton(
    isPinned: Boolean,
    onClick: () -> Unit,
    iconSize: Dp = 20.dp,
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
) {
    val extendedColors = LocalVetraExtendedColors.current
    val code = snapshot?.code.orEmpty()
    val remaining = snapshot?.remainingSec ?: 30
    val period = (snapshot?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = remaining in 1..5
    val isSteam = entry.kind == EntryKind.SteamGuard
    val displayCode = formatOtpCode(code)

    ExpiringOtpVibrationEffect(isWarning && code.isNotBlank(), period, remaining)

    val handleCopy: () -> Unit = {
        val resolution = resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)
        if (onCopyResolved != null) onCopyResolved(resolution) else onCopyClick()
    }

    VetraConnectedCard(
        index = index,
        count = count,
        modifier = Modifier.vetraSharedEntryBounds(entry.uuid),
        onClick = if (isScreenRecordingActive) null else onCardClick,
        containerColor = VetraM3eTokens.listCardContainerColor(),
        border = VetraM3eTokens.cardBorderStroke(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    size = 44.dp,
                    cornerRadius = 14.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleMedium,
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
                    val nextCode = nextSnapshot?.code
                    if (isWarning && !isScreenRecordingActive && !nextCode.isNullOrBlank()) {
                        VetraForceLtr {
                            Text(
                                text = stringResource(R.string.authenticator_next_code, formatOtpCode(nextCode)),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum, zero"),
                                color = extendedColors.otpWarning,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isScreenRecordingActive) {
                    VetraMaskedSecretBox(
                        maskText = "••• •••",
                        accessibilityDescription = stringResource(R.string.authenticator_masked_code_desc),
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Box(modifier = Modifier.weight(1f)) {
                        VetraForceLtr {
                            Text(
                                text = displayCode.ifBlank { "••• •••" },
                                style = VetraSecretTypography.otpHero,
                                color = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraOtpCountdownRing(
                        remainingSeconds = remaining.coerceAtLeast(0),
                        periodSeconds = period,
                        size = 28.dp,
                        strokeWidth = 2.8.dp,
                    )
                    if (onPinLiveNotification != null) {
                        PinLiveNotificationButton(isPinnedLiveNotification, onPinLiveNotification)
                    }
                    if (!isScreenRecordingActive) {
                        FilledTonalIconButton(
                            onClick = handleCopy,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.Copy,
                                contentDescription = stringResource(R.string.authenticator_copy_code),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            VetraOtpLinearProgress(remainingSeconds = remaining.coerceAtLeast(0), periodSeconds = period)
        }
    }
}
