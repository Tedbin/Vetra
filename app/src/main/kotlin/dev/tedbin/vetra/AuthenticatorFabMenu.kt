package dev.tedbin.vetra

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens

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
    BackHandler(enabled = expanded) { onToggle() }
    val dur = if (reducedMotion) 0 else VetraMotionTokens.FAST_MICRO_MS
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(dur)) + expandVertically(tween(dur), expandFrom = Alignment.Bottom),
            exit = fadeOut(tween(dur)) + shrinkVertically(tween(dur), shrinkTowards = Alignment.Bottom),
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AuthFabMenuItem(
                    label = stringResource(R.string.authenticator_fab_scan_qr),
                    icon = VetraIcons.QrCode,
                    onClick = onScanQr,
                )
                AuthFabMenuItem(
                    label = stringResource(R.string.authenticator_fab_manual_totp),
                    icon = VetraIcons.Key,
                    onClick = onManualTotp,
                )
                AuthFabMenuItem(
                    label = stringResource(R.string.authenticator_fab_import_steam),
                    icon = VetraIcons.Authenticator,
                    onClick = onImportSteam,
                )
            }
        }
        val fabLabel = stringResource(R.string.nav_action_add_token)
        VetraGlassFab(
            glassState = glassState,
            onClick = onToggle,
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
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp,
            shadowElevation = 4.dp,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        SmallFloatingActionButton(
            onClick = onClick,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        }
    }
}
