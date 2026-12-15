package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.MonicaM3eProgressIndicator
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

@Composable
internal fun VaultEntryInlineTotpBlock(
    otpSnapshot: OtpCodeSnapshot,
    isScreenRecordingActive: Boolean,
    isMultiSelectActive: Boolean,
    onCopyOtp: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isWarning = otpSnapshot.remainingSec <= 5
    val formattedOtp = remember(otpSnapshot.code, isScreenRecordingActive) {
        if (isScreenRecordingActive) "••••••" else formatOtpCode(otpSnapshot.code)
    }
    val safePeriod = otpSnapshot.periodSec.coerceAtLeast(1)
    val elapsedProgress = (1f - (otpSnapshot.remainingSec.toFloat() / safePeriod.toFloat())).coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !isScreenRecordingActive && !isMultiSelectActive, role = Role.Button) {
                onCopyOtp(otpSnapshot.code)
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = null,
                tint = if (isWarning) scheme.error else scheme.primary.copy(alpha = 0.8f),
                modifier = Modifier.size(16.dp),
            )
            VetraForceLtr {
                Text(
                    text = formattedOtp,
                    style = VetraSecretTypography.otpInline.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    ),
                    color = if (isWarning) scheme.error else scheme.primary,
                    maxLines = 1,
                )
            }
            Text(
                text = "${otpSnapshot.remainingSec}s",
                style = MaterialTheme.typography.labelSmall,
                color = if (isWarning) scheme.error else scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        MonicaM3eProgressIndicator(
            progress = elapsedProgress,
            isWarning = isWarning,
        )
    }
}
