package dev.tedbin.vetra.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.designsystem.rememberHighlightedPassword
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Sticky compact-on-scroll Monica result card with adaptive font sizing, 1.5s "Copied" feedback,
 * Copy / Save as Username / Save as Password action menu, entropy + 5-level strength badge,
 * and dedicated SSH algorithm + SHA-256 fingerprint footer.
 */
@Composable
internal fun GeneratorResultCard(
    mode: GeneratorMode,
    primaryValue: String,
    compact: Boolean,
    isScreenRecordingActive: Boolean,
    isGeneratingSsh: Boolean,
    sshOutput: LocalSshKeyPairOutput?,
    onCopy: () -> Unit,
    onSaveAsPassword: (() -> Unit)?,
    onSaveAsUsername: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var copiedFeedback by remember(primaryValue) { mutableStateOf(false) }
    var actionMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1500L)
            copiedFeedback = false
        }
    }

    fun triggerCopy() {
        if (primaryValue.isBlank()) return
        onCopy()
        copiedFeedback = true
    }

    val cardPadding by animateDpAsState(
        targetValue = if (compact) 12.dp else 18.dp,
        animationSpec = tween(200),
        label = "result_card_padding",
    )
    val contentSpacing by animateDpAsState(
        targetValue = if (compact) 8.dp else 14.dp,
        animationSpec = tween(200),
        label = "result_card_spacing",
    )

    val report = remember(primaryValue, mode) {
        if (mode == GeneratorMode.SSH_KEY) null else PasswordEntropyEstimator.estimate(primaryValue)
    }
    val (tier, strengthLabelRes) = when (report?.level) {
        PasswordStrengthLevel.VERY_WEAK -> 0 to R.string.gen_strength_very_weak
        PasswordStrengthLevel.WEAK -> 1 to R.string.gen_strength_weak
        PasswordStrengthLevel.FAIR -> 2 to R.string.gen_strength_fair
        PasswordStrengthLevel.STRONG -> 3 to R.string.gen_strength_strong
        PasswordStrengthLevel.VERY_STRONG -> 4 to R.string.gen_strength_very_strong
        null -> 3 to R.string.gen_strength_strong
    }
    val adaptiveFontSp = when {
        mode == GeneratorMode.SSH_KEY -> if (compact) 11.sp else 12.sp
        primaryValue.length > 72 -> if (compact) 12.sp else 13.sp
        primaryValue.length > 44 -> if (compact) 14.sp else 15.sp
        primaryValue.length > 24 -> if (compact) 15.sp else 17.sp
        else -> if (compact) 17.sp else 20.sp
    }

    Surface(
        shape = RoundedCornerShape(if (compact) 18.dp else 24.dp),
        color = scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer,
        shadowElevation = if (compact) 4.dp else 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(cardPadding),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = generatorModeIcon(mode),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(mode.generatedTitleRes),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = ::triggerCopy,
                        shape = RoundedCornerShape(20.dp),
                        color = if (copiedFeedback) scheme.primary else scheme.surface.copy(alpha = 0.88f),
                        contentColor = if (copiedFeedback) scheme.onPrimary else scheme.onSurface,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (copiedFeedback) Icons.Rounded.Check else VetraIcons.Copy,
                                contentDescription = stringResource(
                                    if (copiedFeedback) R.string.gen_monica_copied_state else R.string.detail_copy,
                                ),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (copiedFeedback) R.string.gen_monica_copied_state else R.string.detail_copy,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { actionMenuExpanded = true },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.MoreVert,
                                contentDescription = stringResource(R.string.gen_monica_more_actions),
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = actionMenuExpanded,
                            onDismissRequest = { actionMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = { Text(stringResource(R.string.detail_copy)) },
                                onClick = { actionMenuExpanded = false; triggerCopy() },
                            )
                            if (onSaveAsUsername != null) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    text = { Text(stringResource(R.string.gen_monica_save_as_username)) },
                                    onClick = { actionMenuExpanded = false; onSaveAsUsername() },
                                )
                            }
                            if (onSaveAsPassword != null) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    text = { Text(stringResource(R.string.gen_monica_save_as_password)) },
                                    onClick = { actionMenuExpanded = false; onSaveAsPassword() },
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = !isGeneratingSsh && primaryValue.isNotBlank()) {
                        actionMenuExpanded = true
                    }
                    .padding(vertical = 4.dp),
            ) {
                if (isGeneratingSsh) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 6.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = scheme.onPrimaryContainer,
                        )
                        Text(
                            text = stringResource(
                                R.string.gen_monica_ssh_generating,
                                sshOutput?.algorithmLabel ?: "SSH",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onPrimaryContainer,
                        )
                    }
                } else if (isScreenRecordingActive) {
                    Text(
                        text = stringResource(R.string.gen_monica_masked_preview),
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                } else {
                    VetraForceLtr {
                        if (mode != GeneratorMode.SSH_KEY) {
                            Text(
                                text = rememberHighlightedPassword(primaryValue),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = adaptiveFontSp,
                                    lineHeight = (adaptiveFontSp.value + 7f).sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = scheme.onPrimaryContainer,
                                maxLines = if (compact) 2 else 6,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = primaryValue,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = adaptiveFontSp,
                                    lineHeight = (adaptiveFontSp.value + 5f).sp,
                                ),
                                color = scheme.onPrimaryContainer,
                                maxLines = if (compact) 2 else 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = !compact) {
                if (mode == GeneratorMode.SSH_KEY) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        sshOutput?.let { kp ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.gen_monica_ssh_algorithm_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                                )
                                Text(
                                    text = stringResource(kp.algorithm.labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.onPrimaryContainer,
                                )
                            }
                            VetraForceLtr {
                                Text(
                                    text = kp.fingerprintSha256,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = scheme.onPrimaryContainer.copy(alpha = 0.88f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(
                                    R.string.gen_monica_entropy_bits,
                                    report?.entropyBits?.roundToInt() ?: 0,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onPrimaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.generator_length_chars, primaryValue.length),
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = scheme.surface.copy(alpha = 0.90f),
                        ) {
                            VetraPasswordStrengthBadge(
                                tier = tier,
                                label = stringResource(strengthLabelRes),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GeneratorCopyableKeyBlock(
    title: String,
    value: String,
    isMasked: Boolean = false,
    onCopy: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = monicaFrostedCardColors(),
        border = monicaFrostedCardBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onCopy(value) },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = VetraIcons.Copy,
                        contentDescription = stringResource(R.string.detail_copy),
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            VetraForceLtr {
                Text(
                    text = if (isMasked) stringResource(R.string.gen_monica_masked_preview) else value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = scheme.onSurface,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
