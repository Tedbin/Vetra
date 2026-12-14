package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SteamGuardMetadata

internal enum class SteamCardTheme(
    val gradient: List<Color>,
    val accent: Color,
    val onAccent: Color,
) {
    CLASSIC(
        gradient = listOf(Color(0xFF171A21), Color(0xFF1B2838), Color(0xFF2A475E)),
        accent = Color(0xFF66C0F4),
        onAccent = Color(0xFF171A21),
    ),
    CYBER(
        gradient = listOf(Color(0xFF121024), Color(0xFF231942), Color(0xFF1A3A5A)),
        accent = Color(0xFF64DFDF),
        onAccent = Color(0xFF121024),
    ),
    MIDNIGHT(
        gradient = listOf(Color(0xFF0E1117), Color(0xFF161B22), Color(0xFF21262D)),
        accent = Color(0xFF58A6FF),
        onAccent = Color(0xFF0E1117),
    ),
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
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(theme.gradient))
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
                    border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.35f)),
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val displayCode = if (isScreenRecordingActive) "•••••" else (otp?.code ?: "-----")
                    Text(
                        text = displayCode,
                        style = VetraSecretTypography.otpHero,
                        color = theme.accent,
                    )
                    Text(
                        text = stringResource(
                            R.string.steam_remaining_offset,
                            otp?.remainingSec ?: 0,
                            timeOffsetSec,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
                if (!isScreenRecordingActive && otp != null) {
                    Button(
                        onClick = { onCopyCode(otp.code) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = theme.accent,
                            contentColor = theme.onAccent,
                        ),
                    ) {
                        Text(stringResource(R.string.steam_copy_code))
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
                    FilterChip(
                        selected = theme == option,
                        onClick = { onSelectTheme(option) },
                        label = {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelSmall,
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

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.steam_identity_section),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )

            if (bundle != null) {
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }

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
                    val shownRecovery = when {
                        isScreenRecordingActive -> stringResource(R.string.steam_recovery_masked)
                        !revealedRecoveryCode.isNullOrBlank() -> revealedRecoveryCode
                        else -> stringResource(R.string.steam_recovery_masked)
                    }
                    Text(
                        text = shownRecovery,
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (!isScreenRecordingActive && !revealedRecoveryCode.isNullOrBlank()) {
                    TextButton(onClick = { onCopyValue(revealedRecoveryCode) }) {
                        Text(stringResource(R.string.steam_copy_value))
                    }
                    OutlinedButton(onClick = onHideRecoveryCode) {
                        Text(stringResource(R.string.steam_recovery_hide))
                    }
                } else if (!isScreenRecordingActive) {
                    OutlinedButton(onClick = onRequestRevealRecoveryCode) {
                        Text(stringResource(R.string.steam_recovery_reveal))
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
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onCopy) {
            Text(stringResource(R.string.steam_copy_value))
        }
    }
}
