package dev.tedbin.vetra

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.formatOtpCode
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
private fun ExpiringOtpVibrationEffect(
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
private fun PinLiveNotificationButton(
    isPinned: Boolean,
    onClick: () -> Unit,
    buttonSize: Dp = 34.dp,
    iconSize: Dp = 18.dp,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(buttonSize)) {
        Icon(
            imageVector = if (isPinned) VetraIcons.Star else VetraExtraIcons.StarOutline,
            contentDescription = stringResource(
                if (isPinned) R.string.authenticator_unpin_live_notification else R.string.authenticator_pin_live_notification,
            ),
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
    val displayCode = if (isScreenRecordingActive) "••••••" else formatOtpCode(code)

    ExpiringOtpVibrationEffect(isWarning && code.isNotBlank(), period, remaining)

    val handleCopy: () -> Unit = {
        val resolution = resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)
        if (onCopyResolved != null) onCopyResolved(resolution) else onCopyClick()
    }

    VetraSegmentedCard(
        index = index,
        count = count,
        modifier = Modifier.vetraSharedEntryBounds(entry.uuid),
        onClick = onCardClick,
        contentPadding = 14.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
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
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VetraForceLtr {
                        Text(
                            text = displayCode.ifBlank { "••• •••" },
                            style = VetraSecretTypography.otpHero.copy(fontFeatureSettings = "tnum"),
                            color = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VetraOtpCountdownRing(
                            remainingSeconds = remaining.coerceAtLeast(0),
                            periodSeconds = period,
                            size = 28.dp,
                            strokeWidth = 2.8.dp,
                        )
                        if (onPinLiveNotification != null) {
                            PinLiveNotificationButton(isPinnedLiveNotification, onPinLiveNotification, 32.dp, 16.dp)
                        }
                        FilledTonalIconButton(onClick = handleCopy, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = VetraIcons.Copy,
                                contentDescription = stringResource(R.string.authenticator_copy_code),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
            VetraOtpLinearProgress(remainingSeconds = remaining.coerceAtLeast(0), periodSeconds = period)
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
) {
    val extendedColors = LocalVetraExtendedColors.current
    val code = snapshot?.code.orEmpty()
    val remaining = snapshot?.remainingSec ?: 30
    val period = (snapshot?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = remaining in 1..5
    val isSteam = entry.kind == EntryKind.SteamGuard
    val displayCode = if (isScreenRecordingActive) "••••••" else formatOtpCode(code)

    ExpiringOtpVibrationEffect(isWarning && code.isNotBlank(), period, remaining)

    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        modifier = modifier.vetraSharedEntryBounds(entry.uuid),
        onClick = onCardClick,
        containerColor = VetraM3eTokens.listCardContainerColor(),
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    size = 34.dp,
                    cornerRadius = 10.dp,
                )
                VetraOtpCountdownRing(
                    remainingSeconds = remaining.coerceAtLeast(0),
                    periodSeconds = period,
                    size = 30.dp,
                    strokeWidth = 3.dp,
                )
            }
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            VetraForceLtr {
                Text(
                    text = displayCode.ifBlank { "••• •••" },
                    style = VetraSecretTypography.otpInline.copy(fontFeatureSettings = "tnum"),
                    color = if (isWarning) extendedColors.otpWarning else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            val tileNextCode = nextSnapshot?.code
            if (isWarning && !isScreenRecordingActive && !tileNextCode.isNullOrBlank()) {
                VetraForceLtr {
                    Text(
                        text = stringResource(R.string.authenticator_next_code, formatOtpCode(tileNextCode)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onPinLiveNotification != null) {
                    PinLiveNotificationButton(isPinnedLiveNotification, onPinLiveNotification, 30.dp, 16.dp)
                }
                FilledTonalIconButton(
                    onClick = { onCopyResolved(resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = VetraIcons.Copy,
                        contentDescription = stringResource(R.string.authenticator_copy_code),
                        modifier = Modifier.size(16.dp),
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
