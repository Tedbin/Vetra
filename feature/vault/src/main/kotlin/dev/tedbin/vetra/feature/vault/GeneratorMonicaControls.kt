package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardBorder
import dev.tedbin.vetra.core.designsystem.monicaFrostedCardColors
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import kotlin.math.roundToInt

/**
 * Monica-style `IntegerSliderWithInput`: label + tappable numeric badge (`>= 48.dp` touch target)
 * that opens inline keyboard entry, paired with a Material 3 slider.
 */
@Composable
internal fun MonicaIntegerSliderWithInput(
    label: String,
    value: Int,
    valueRange: IntRange,
    enabled: Boolean = true,
    onValueChange: (Int) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberVetraHaptics()
    var editing by remember { mutableStateOf(false) }
    var draft by remember(value, editing) { mutableStateOf(value.toString()) }

    fun commitDraft() {
        val parsed = draft.toIntOrNull()
        if (parsed != null) {
            val clamped = parsed.coerceIn(valueRange.first, valueRange.last)
            if (clamped != value) onValueChange(clamped)
            onValueChangeFinished()
        }
        editing = false
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f),
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (editing) scheme.primaryContainer else scheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (editing) scheme.primary else scheme.outlineVariant.copy(alpha = 0.6f),
                ),
                modifier = Modifier
                    .sizeIn(minWidth = 52.dp, minHeight = 48.dp)
                    .clickable(enabled = enabled && !editing, role = Role.Button) {
                        haptics.segmentTick()
                        draft = value.toString()
                        editing = true
                    },
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (editing) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { raw -> draft = raw.filter(Char::isDigit).take(3) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onPrimaryContainer,
                                textAlign = TextAlign.Center,
                            ),
                            cursorBrush = SolidColor(scheme.primary),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { commitDraft() }),
                            modifier = Modifier.widthIn(min = 28.dp, max = 48.dp),
                        )
                    } else {
                        Text(
                            text = value.toString(),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (enabled) scheme.primary else scheme.onSurface.copy(alpha = 0.38f),
                        )
                    }
                }
            }
        }
        @Suppress("DEPRECATION")
        Slider(
            value = value.toFloat(),
            onValueChange = { next ->
                val clamped = next.roundToInt().coerceIn(valueRange.first, valueRange.last)
                if (clamped != value) onValueChange(clamped)
            },
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
            enabled = enabled,
        )
    }
}

/**
 * Monica-style `GeneratorToggleRow`: `38.dp` rounded monogram badge (`"AZ"`, `"az"`, `"09"`, `"#!"`),
 * label, and trailing Material 3 [Switch].
 */
@Composable
internal fun MonicaGeneratorToggleRow(
    badge: String,
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberVetraHaptics()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = monicaFrostedCardColors(isSelected = checked),
        border = monicaFrostedCardBorder(isSelected = checked),
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Switch) {
                haptics.segmentTick()
                onCheckedChange(!checked)
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (checked) scheme.primaryContainer else scheme.surfaceContainerHighest,
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (checked) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f),
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = { next ->
                    haptics.segmentTick()
                    onCheckedChange(next)
                },
            )
        }
    }
}

/**
 * M3E grouped settings card container used across Monica-aligned Generator parameter sections.
 */
@Composable
internal fun MonicaGeneratorGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    trailingHeader: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                trailingHeader?.invoke()
            }
            content()
        }
    }
}
