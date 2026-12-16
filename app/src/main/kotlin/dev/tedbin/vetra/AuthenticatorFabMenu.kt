package dev.tedbin.vetra

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraVisualPolicy
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraGlassFab
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics

/**
 * Monica Pass Authenticator FAB stack (`SimpleMainScreen.kt` + `MainScreenFab.kt`):
 * - Floating `GlassSmallFab` (`44.dp` rounded-14dp glass pill) stacked above the main `+` FAB
 *   to switch cleanly between Authenticator TOTP (`VetraIcons.Key`) and Passkeys (`VetraIcons.Authenticator`).
 * - Primary FAB in Authenticator mode: `56.dp × 56.dp` `RoundedCornerShape(16.dp)` icon-only `VetraGlassFab`
 *   with expandable glass pill menu (Scan QR, Manual TOTP, Import Steam).
 */
@Composable
internal fun AuthenticatorExpandableFab(
    glassState: VetraGlassState,
    expanded: Boolean,
    reducedMotion: Boolean,
    showPasskeys: Boolean = false,
    onTogglePasskeys: () -> Unit = {},
    onToggle: () -> Unit,
    onScanQr: () -> Unit,
    onManualTotp: () -> Unit,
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
        if (showPasskeys) {
            AuthenticatorPasskeySwitchSmallFab(
                showPasskeys = true,
                onClick = {
                    haptics.tabSwitch()
                    onTogglePasskeys()
                },
            )
        } else {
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
                }
            }
            AnimatedVisibility(
                visible = !expanded,
                enter = fadeIn(VetraMotionTokens.emphasizedDecelerate(reducedMotion = effectiveReducedMotion)),
                exit = fadeOut(VetraMotionTokens.emphasizedDecelerate(reducedMotion = effectiveReducedMotion)),
            ) {
                AuthenticatorPasskeySwitchSmallFab(
                    showPasskeys = false,
                    onClick = {
                        haptics.tabSwitch()
                        onTogglePasskeys()
                    },
                )
            }
            val fabLabel = stringResource(R.string.nav_action_add_token)
            VetraGlassFab(
                glassState = glassState,
                onClick = {
                    haptics.segmentTick()
                    onToggle()
                },
                expanded = false,
                icon = {
                    Icon(
                        imageVector = if (expanded) VetraIcons.Close else VetraIcons.Add,
                        contentDescription = fabLabel,
                    )
                },
                label = null,
            )
        }
    }
}

@Composable
private fun AuthenticatorPasskeySwitchSmallFab(
    showPasskeys: Boolean,
    onClick: () -> Unit,
) {
    val policy = LocalVetraVisualPolicy.current
    val isSolidFallback = policy.isSolidSurfaceForced || policy.isPowerSaveMode
    val containerColor = if (isSolidFallback) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f)
    }
    val border = if (isSolidFallback) {
        VetraM3eTokens.chromeBorderStroke()
    } else {
        monicaFrostedCardBorder()
    }
    val contentDesc = stringResource(
        if (showPasskeys) R.string.authenticator_switch_to_totp else R.string.authenticator_switch_to_passkeys,
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        border = border,
        tonalElevation = 0.dp,
        shadowElevation = if (isSolidFallback) 4.dp else 0.dp,
        modifier = Modifier.size(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (showPasskeys) VetraIcons.Authenticator else VetraIcons.Key,
                contentDescription = contentDesc,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun AuthFabMenuItem(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val policy = LocalVetraVisualPolicy.current
    val isSolidFallback = policy.isSolidSurfaceForced || policy.isPowerSaveMode
    val containerColor = if (isSolidFallback) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    }
    val border = if (isSolidFallback) {
        VetraM3eTokens.chromeBorderStroke()
    } else {
        monicaFrostedCardBorder()
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = border,
        tonalElevation = 0.dp,
        shadowElevation = if (isSolidFallback) 4.dp else 0.dp,
        modifier = Modifier
            .widthIn(min = 168.dp)
            .heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Monica Pass `VaultV2FabMenu` expandable speed-dial FAB for the Password/Vault tab:
 * Morphing `56.dp` `+` -> `Close` button with frosted glass pill actions (`Password`,
 * `Authenticator`, `Bank Card`, `Secure Note`, `Identity`).
 */
@Composable
internal fun VaultExpandableFab(
    glassState: VetraGlassState,
    expanded: Boolean,
    reducedMotion: Boolean,
    onToggle: () -> Unit,
    onCreateKind: (EntryKind) -> Unit,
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
                    label = stringResource(R.string.vault_fab_new_password),
                    icon = VetraIcons.Key,
                    onClick = { haptics.confirm(); onCreateKind(EntryKind.Login) },
                )
                AuthFabMenuItem(
                    label = stringResource(R.string.vault_fab_new_totp),
                    icon = VetraIcons.Authenticator,
                    onClick = { haptics.confirm(); onCreateKind(EntryKind.TotpOnly) },
                )
                AuthFabMenuItem(
                    label = stringResource(R.string.vault_fab_new_card),
                    icon = VetraActionIcons.CreditCard,
                    onClick = { haptics.confirm(); onCreateKind(EntryKind.BankCard) },
                )
                AuthFabMenuItem(
                    label = stringResource(R.string.vault_fab_new_note),
                    icon = VetraActionIcons.Description,
                    onClick = { haptics.confirm(); onCreateKind(EntryKind.SecureNote) },
                )
                AuthFabMenuItem(
                    label = stringResource(R.string.vault_fab_new_identity),
                    icon = VetraActionIcons.Badge,
                    onClick = { haptics.confirm(); onCreateKind(EntryKind.IdentityDoc) },
                )
            }
        }
        val fabLabel = stringResource(R.string.nav_action_add_entry)
        VetraGlassFab(
            glassState = glassState,
            onClick = {
                haptics.segmentTick()
                onToggle()
            },
            expanded = false,
            icon = {
                Icon(
                    imageVector = if (expanded) VetraIcons.Close else VetraIcons.Add,
                    contentDescription = fabLabel,
                )
            },
            label = null,
        )
    }
}
