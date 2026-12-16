package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal fun generatorModeIcon(mode: GeneratorMode): ImageVector = when (mode) {
    GeneratorMode.PASSWORD -> Icons.Rounded.Password
    GeneratorMode.MEMORABLE -> Icons.Rounded.TextFields
    GeneratorMode.PASSPHRASE -> Icons.Rounded.RecordVoiceOver
    GeneratorMode.PIN -> Icons.Rounded.Dialpad
    GeneratorMode.USERNAME_ALIAS -> Icons.Rounded.AlternateEmail
    GeneratorMode.SSH_KEY -> Icons.Rounded.VpnKey
}

/**
 * Monica-aligned M3E Split Button mode selector:
 * - Left segment displays current mode icon + label and taps to regenerate.
 * - Right chevron rotates 180 degrees when expanded.
 * - Dropdown menu has 2 grouped sections (Text Credentials / Cryptographic Keys).
 */
@Composable
internal fun GeneratorModeSplitButton(
    selectedMode: GeneratorMode,
    onRegenerate: () -> Unit,
    onSelectMode: (GeneratorMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "mode_chevron_rotation",
    )
    val textModes = remember { GeneratorMode.entries.filter { !it.isCryptoKey } }
    val cryptoModes = remember { GeneratorMode.entries.filter { it.isCryptoKey } }

    Box(modifier = modifier) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onRegenerate,
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 4.dp, bottomEnd = 4.dp),
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
            ) {
                Row(
                    modifier = Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = generatorModeIcon(selectedMode),
                        contentDescription = stringResource(R.string.generator_regenerate),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(selectedMode.labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Surface(
                onClick = { menuExpanded = !menuExpanded },
                shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 24.dp, bottomEnd = 24.dp),
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
            ) {
                Box(
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = stringResource(R.string.generator_select_mode),
                        modifier = Modifier.size(20.dp).rotate(chevronRotation),
                    )
                }
            }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownSectionHeader(stringResource(R.string.gen_monica_group_text_credentials))
            textModes.forEach { mode ->
                ModeDropdownItem(
                    mode = mode,
                    selected = mode == selectedMode,
                    onClick = {
                        menuExpanded = false
                        onSelectMode(mode)
                    },
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            DropdownSectionHeader(stringResource(R.string.gen_monica_group_crypto_keys))
            cryptoModes.forEach { mode ->
                ModeDropdownItem(
                    mode = mode,
                    selected = mode == selectedMode,
                    onClick = {
                        menuExpanded = false
                        onSelectMode(mode)
                    },
                )
            }
        }
    }
}

@Composable
private fun DropdownSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun ModeDropdownItem(
    mode: GeneratorMode,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    DropdownMenuItem(
        modifier = if (selected) {
            Modifier.background(scheme.primaryContainer.copy(alpha = 0.45f))
        } else {
            Modifier
        },
        leadingIcon = {
            Icon(
                imageVector = generatorModeIcon(mode),
                contentDescription = null,
                tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        },
        text = {
            Text(
                text = stringResource(mode.labelRes),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) scheme.primary else scheme.onSurface,
            )
        },
        trailingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
        onClick = onClick,
    )
}
