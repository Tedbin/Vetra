package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.session.HardwareKeystoreTier

/**
 * Compact 1Password 8 uniform-height biometric unlock settings row rendered inside a
 * [dev.tedbin.vetra.core.designsystem.VetraGroupedSection], preserving the StrongBox/TEE
 * hardware keystore badge and right-aligned toggle. Tapping opens a [VetraSheet] for
 * re-enrollment or disabling.
 */
@Composable
internal fun SettingsBiometricCompactRow(
    state: SettingsUiState,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
) {
    var showManageSheet by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val ext = LocalVetraExtendedColors.current
    val canTapEnroll = !state.isBusy && state.biometricHardwareAvailable
    val hasHwKeystore = state.hardwareKeystoreTier != HardwareKeystoreTier.UNAVAILABLE
    val tierColor = if (hasHwKeystore) ext.hardwareBadgeContainer else cs.surfaceContainerHigh
    val tierContentColor = if (hasHwKeystore) ext.hardwareBadgeContent else cs.onSurfaceVariant
    val tierLabel = when (state.hardwareKeystoreTier) {
        HardwareKeystoreTier.STRONG_BOX -> stringResource(R.string.settings_biometric_tier_strongbox)
        HardwareKeystoreTier.TEE -> stringResource(R.string.settings_biometric_tier_tee)
        HardwareKeystoreTier.UNAVAILABLE -> stringResource(R.string.settings_biometric_tier_unavailable)
    }
    val statusSummary = when {
        state.hasBiometricEnrolled -> stringResource(R.string.settings_biometric_enrolled, state.activeVaultName)
        state.biometricHardwareAvailable && !state.biometricSystemEnrolled ->
            stringResource(R.string.settings_biometric_system_unenrolled)
        else -> stringResource(R.string.settings_biometric_not_enrolled)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { showManageSheet = true }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = VetraActionIcons.Fingerprint,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(VetraIconSize.Action),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_biometric_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                VetraStatusPill(
                    text = tierLabel,
                    containerColor = tierColor,
                    contentColor = tierContentColor,
                )
            }
            Text(
                text = statusSummary,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Switch(
            checked = state.hasBiometricEnrolled,
            enabled = !state.isBusy && (state.hasBiometricEnrolled || state.biometricHardwareAvailable),
            onCheckedChange = { checked ->
                if (checked) onEnrollBiometric() else onDisableBiometric()
            },
        )
    }

    if (showManageSheet) {
        VetraSheet(onDismissRequest = { showManageSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_biometric_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() },
                    )
                    VetraStatusPill(
                        text = tierLabel,
                        containerColor = tierColor,
                        contentColor = tierContentColor,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_biometric_sheet_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
                Text(
                    text = statusSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Button(
                    enabled = canTapEnroll,
                    onClick = {
                        showManageSheet = false
                        onEnrollBiometric()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            when {
                                state.hasBiometricEnrolled -> R.string.settings_biometric_reenroll
                                !state.biometricSystemEnrolled && state.biometricHardwareAvailable ->
                                    R.string.settings_biometric_open_system
                                else -> R.string.settings_biometric_enroll
                            },
                        ),
                    )
                }
                if (state.hasBiometricEnrolled) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = {
                            showManageSheet = false
                            onDisableBiometric()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.settings_biometric_disable))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}
