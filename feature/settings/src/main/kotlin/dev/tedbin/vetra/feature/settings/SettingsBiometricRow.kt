package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.session.HardwareKeystoreTier

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsSecurityHeroCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val startContainer = colors.surfaceContainerHigh
    val endContainer = lerp(colors.surfaceContainerHigh, colors.primaryContainer, if (isDark) 0.36f else 0.56f)
    val gradientColors = if (isRtl) listOf(endContainer, startContainer) else listOf(startContainer, endContainer)
    val emblemShape = MaterialShapes.Sunny.toShape()
    val backdropShape = MaterialShapes.Clover4Leaf.toShape()

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = startContainer,
        contentColor = colors.onSurface,
        border = VetraM3eTokens.chromeBorderStroke(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .background(Brush.horizontalGradient(gradientColors)),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(104.dp)
                    .background(
                        color = colors.primary.copy(alpha = if (isDark) 0.14f else 0.08f),
                        shape = backdropShape,
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = emblemShape,
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = VetraIcons.Security,
                            contentDescription = null,
                            modifier = Modifier.size(VetraIconSize.Standard),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_section_security),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.settings_master_key_sheet_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = VetraIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(VetraIconSize.Action),
                )
            }
        }
    }
}

/**
 * Compact biometric unlock settings row with hardware keystore badge (`StrongBox`/`TEE`) and
 * right-aligned toggle. Tapping the row opens a `VetraSheet` for re-enrollment or disabling.
 */
@Composable
internal fun SettingsBiometricCompactRow(
    state: SettingsUiState,
    onEnrollBiometric: () -> Unit,
    onDisableBiometric: () -> Unit,
    index: Int = 0,
    count: Int = 5,
) {
    var showManageSheet by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val ext = LocalVetraExtendedColors.current
    val canTapEnroll = !state.isBusy && state.biometricHardwareAvailable
    val hasHwKeystore = state.hardwareKeystoreTier != HardwareKeystoreTier.UNAVAILABLE
    val tierColor = if (hasHwKeystore) ext.hardwareBadgeContainer else cs.surfaceVariant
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

    VetraSegmentedCard(index = index, count = count, onClick = { showManageSheet = true }) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VetraIconBadge(icon = VetraActionIcons.Fingerprint)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_biometric_title),
                        style = MaterialTheme.typography.titleSmall,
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
    }

    if (showManageSheet) {
        VetraSheet(onDismissRequest = { showManageSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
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
                        modifier = Modifier.weight(1f).semantics { heading() },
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
