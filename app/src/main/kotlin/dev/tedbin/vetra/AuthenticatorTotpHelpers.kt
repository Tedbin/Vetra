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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraOledPureBlack
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.computeInterpolatedSecondProgress
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics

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
    buttonSize: Dp = 48.dp,
) {
    val haptics = rememberVetraHaptics()
    IconButton(
        onClick = {
            haptics.segmentTick()
            onClick()
        },
        modifier = Modifier.size(buttonSize),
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
internal fun AuthenticatorTotpQuickActionMenu(
    canCopy: Boolean,
    onCopy: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onShowQr: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptics = rememberVetraHaptics()
    Box {
        IconButton(
            onClick = {
                haptics.segmentTick()
                expanded = true
            },
            modifier = Modifier.size(buttonSize),
        ) {
            Icon(
                imageVector = VetraIcons.MoreVert,
                contentDescription = stringResource(R.string.common_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(iconSize),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            if (canCopy) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.authenticator_menu_copy)) },
                    leadingIcon = { Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { expanded = false; onCopy() },
                )
            }
            if (onEdit != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.authenticator_menu_edit)) },
                    leadingIcon = { Icon(VetraActionIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { expanded = false; onEdit() },
                )
            }
            if (onShowQr != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.authenticator_menu_show_qr)) },
                    leadingIcon = { Icon(VetraIcons.QrCode, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { expanded = false; onShowQr() },
                )
            }
            if (onDelete != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.authenticator_menu_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            VetraActionIcons.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = { expanded = false; onDelete() },
                )
            }
        }
    }
}

@Composable
internal fun rememberSmoothRemainingProgress(
    remainingSeconds: Int,
    periodSeconds: Int,
    reducedMotion: Boolean,
): Float {
    val safePeriod = periodSeconds.coerceAtLeast(1)
    val clamped = remainingSeconds.coerceIn(0, safePeriod)
    val initial = computeInterpolatedSecondProgress(clamped, safePeriod, 0L)
    var progress by remember { mutableFloatStateOf(initial) }
    LaunchedEffect(clamped, safePeriod, reducedMotion) {
        if (reducedMotion || clamped <= 0) {
            progress = initial
            return@LaunchedEffect
        }
        val startNanos = withFrameNanos { it }
        progress = initial
        while (true) {
            val elapsedMs = ((withFrameNanos { it } - startNanos) / 1_000_000L).coerceAtLeast(0L)
            progress = computeInterpolatedSecondProgress(clamped, safePeriod, elapsedMs.coerceAtMost(1_000L))
            if (elapsedMs >= 1_000L) break
        }
    }
    return progress
}
