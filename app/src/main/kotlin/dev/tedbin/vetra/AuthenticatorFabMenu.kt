package dev.tedbin.vetra

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics

@Composable
internal fun AuthenticatorExpandableFab(
    glassState: VetraGlassState,
    expanded: Boolean,
    reducedMotion: Boolean,
    onToggle: () -> Unit,
    onScanQr: () -> Unit,
    onManualTotp: () -> Unit,
    onImportSteam: () -> Unit,
) {
    val haptics = rememberVetraHaptics()
    val effectiveReducedMotion = reducedMotion || isVetraReducedMotionEnabled
    BackHandler(enabled = expanded) {
        haptics.segmentTick()
        onToggle()
    }
    val enterAnim = fadeIn(
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = effectiveReducedMotion),
    ) + expandVertically(
        animationSpec = VetraMotionTokens.expressiveSpring(reducedMotion = effectiveReducedMotion),
        expandFrom = Alignment.Bottom,
    )
    val exitAnim = fadeOut(
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = effectiveReducedMotion),
    ) + shrinkVertically(
        animationSpec = VetraMotionTokens.emphasizedDecelerate(reducedMotion = effectiveReducedMotion),
        shrinkTowards = Alignment.Bottom,
    )

    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = enterAnim,
            exit = exitAnim,
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AuthFabMenuItem(
                    label = stringResource(R.string.authenticator_fab_scan_qr),
                    icon = VetraIcons.QrCode,
                    onClick = {
                        haptics.confirm()
                        onScanQr()
                    },
                )
                AuthFabMenuItem(
                    label = stringResource(R.string.authenticator_fab_manual_totp),
                    icon = VetraIcons.Key,
                    onClick = {
                        haptics.confirm()
                        onManualTotp()
                    },
                )
                AuthFabMenuItem(
                    label = stringResource(R.string.authenticator_fab_import_steam),
                    icon = VetraIcons.Authenticator,
                    onClick = {
                        haptics.confirm()
                        onImportSteam()
                    },
                )
            }
        }
        val fabLabel = stringResource(R.string.nav_action_add_token)
        VetraGlassFab(
            glassState = glassState,
            onClick = {
                haptics.segmentTick()
                onToggle()
            },
            expanded = !expanded,
            icon = {
                Icon(
                    imageVector = if (expanded) VetraIcons.Close else VetraIcons.Add,
                    contentDescription = fabLabel,
                )
            },
            label = fabLabel,
        )
    }
}

@Composable
private fun AuthFabMenuItem(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = VetraM3eTokens.cardBorderStroke(),
            shadowElevation = VetraM3eTokens.listCardShadowElevation(),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SmallFloatingActionButton(
            onClick = onClick,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        }
    }
}
