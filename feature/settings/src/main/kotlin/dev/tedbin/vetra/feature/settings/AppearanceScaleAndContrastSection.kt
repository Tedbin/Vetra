package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraHapticIntent
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.designsystem.performReliableVetraHaptic
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceInterfaceScaleSliderSection(
    uiScale: VetraUiScale,
    interfaceScalePercent: Int?,
    hapticsLevel: VetraHapticsLevel,
    onUiScaleChanged: (VetraUiScale) -> Unit,
    onInterfaceScalePercentChanged: (Int) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val baseDpi = LocalConfiguration.current.densityDpi.coerceAtLeast(120)
    var localPercent by remember(context, uiScale, interfaceScalePercent) {
        mutableIntStateOf(
            (interfaceScalePercent ?: SettingsSubpagePreferences.loadInterfaceScalePercent(context, uiScale))
                .coerceIn(SettingsSubpagePreferences.MIN_SCALE_PERCENT, SettingsSubpagePreferences.MAX_SCALE_PERCENT),
        )
    }
    val equivalentDpi = remember(baseDpi, localPercent) {
        SettingsSubpagePreferences.computeEquivalentDpi(baseDpi, localPercent)
    }

    fun applyPercent(percent: Int) {
        val clamped = percent.coerceIn(SettingsSubpagePreferences.MIN_SCALE_PERCENT, SettingsSubpagePreferences.MAX_SCALE_PERCENT)
        localPercent = clamped
        SettingsSubpagePreferences.saveInterfaceScalePercent(context, clamped)
        onInterfaceScalePercentChanged(clamped)
        onUiScaleChanged(SettingsSubpagePreferences.mapPercentToUiScale(clamped))
    }

    val sliderState = remember {
        SliderState(
            localPercent.toFloat(),
            SettingsSubpagePreferences.MAX_SCALE_PERCENT - SettingsSubpagePreferences.MIN_SCALE_PERCENT - 1,
            SettingsSubpagePreferences.MIN_SCALE_PERCENT.toFloat()..SettingsSubpagePreferences.MAX_SCALE_PERCENT.toFloat(),
        )
    }
    LaunchedEffect(localPercent) {
        if (sliderState.value.roundToInt() != localPercent) {
            sliderState.value = localPercent.toFloat()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.appearance_scale_slider_title))
        VetraSegmentedCard(index = 0, count = 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.appearance_scale_percent_dpi, localPercent, equivalentDpi),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(
                        enabled = localPercent != SettingsSubpagePreferences.DEFAULT_SCALE_PERCENT,
                        onClick = {
                            performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                            applyPercent(SettingsSubpagePreferences.DEFAULT_SCALE_PERCENT)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.appearance_scale_reset_btn))
                    }
                }
                Slider(
                    state = sliderState,
                    onValueChange = { raw ->
                        sliderState.value = raw
                        val next = raw.roundToInt()
                        if (next != localPercent) {
                            applyPercent(next)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun AppearanceContrastAccentPreviewCard(
    solidHighContrastMode: Boolean,
    glassEffectEnabled: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val borderStroke = if (solidHighContrastMode) {
        BorderStroke(1.5.dp, scheme.outline)
    } else {
        VetraM3eTokens.cardBorderStroke()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.appearance_contrast_preview_title))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = if (solidHighContrastMode) scheme.surfaceContainerHighest else scheme.surfaceContainer,
            border = borderStroke,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraStatusPill(
                        text = stringResource(
                            if (solidHighContrastMode) R.string.appearance_contrast_mode_high else R.string.appearance_contrast_mode_standard,
                        ),
                        containerColor = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                    )
                    VetraStatusPill(
                        text = stringResource(
                            if (glassEffectEnabled && !solidHighContrastMode) R.string.appearance_contrast_glass_on else R.string.appearance_contrast_glass_off,
                        ),
                        containerColor = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.appearance_contrast_sample_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (solidHighContrastMode) FontWeight.Bold else FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.appearance_contrast_sample_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (solidHighContrastMode) scheme.onSurface else scheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(scheme.primary))
                        Text(stringResource(R.string.appearance_contrast_primary_chip), style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(scheme.tertiary))
                        Text(stringResource(R.string.appearance_contrast_accent_chip), style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
                    }
                }
            }
        }
    }
}
