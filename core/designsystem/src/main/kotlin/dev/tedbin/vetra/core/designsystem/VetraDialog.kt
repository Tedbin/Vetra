package dev.tedbin.vetra.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Unified glass/tonal Material 3 Expressive dialog replacing raw [AlertDialog] across Vetra.
 * Renders a crisp `28.dp` rounded surface container with specular highlight stroke or solid
 * high-contrast border, optional leading icon badge, consistent typography, and aligned actions.
 */
@Composable
fun VetraDialog(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isDestructive: Boolean = false,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val policy = LocalVetraVisualPolicy.current
    val oledPureBlack = LocalVetraOledPureBlack.current || policy.isOledPureBlack
    val view = LocalView.current
    val isHardwareAccelerated = !view.isAttachedToWindow || view.isHardwareAccelerated
    val glassAllowed = isVetraInAppGlassAllowed(
        policy = policy,
        role = VetraGlassSurfaceRole.FLOATING_CHROME,
        isHardwareAccelerated = isHardwareAccelerated,
    )
    val tintAlpha = VetraLiquidGlassTokens.resolveTintAlpha(
        isDark = isDark,
        isOledPureBlack = oledPureBlack,
        isSolidFallback = !glassAllowed,
    )
    val dialogShape = RoundedCornerShape(28.dp)
    val dialogTintColor = if (glassAllowed) {
        (if (isDark) scheme.surfaceContainerHigh else Color.White).copy(alpha = tintAlpha)
    } else {
        scheme.surfaceContainerHigh
    }
    val borderColor = when {
        policy.isSolidSurfaceForced -> scheme.outline
        oledPureBlack -> LocalVetraExtendedColors.current.oledChromeBorder
        glassAllowed -> if (isDark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.65f)
        else -> scheme.outlineVariant
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = true),
    ) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = dialogShape,
            color = if (glassAllowed) Color.Transparent else scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            tonalElevation = if (glassAllowed || policy.isSolidSurfaceForced) 0.dp else 6.dp,
            shadowElevation = if (oledPureBlack) 0.dp else 12.dp,
            border = BorderStroke(
                width = when {
                    oledPureBlack && !policy.isSolidSurfaceForced -> VetraOledTokens.oledBorderWidth
                    glassAllowed -> 0.75.dp
                    else -> 1.dp
                },
                color = borderColor,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (glassAllowed) {
                            Modifier.background(color = dialogTintColor, shape = dialogShape)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (icon != null) {
                        VetraIconBadge(
                            icon = icon,
                            size = 40.dp,
                            iconSize = 20.dp,
                            containerColor = if (isDestructive) {
                                scheme.errorContainer
                            } else if (policy.isSolidSurfaceForced) {
                                scheme.primaryContainer
                            } else {
                                scheme.primaryContainer.copy(alpha = 0.88f)
                            },
                            contentColor = if (isDestructive) {
                                scheme.onErrorContainer
                            } else {
                                scheme.onPrimaryContainer
                            },
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}
