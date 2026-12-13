package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraAmbientBackdrop
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraGlassCard
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassBackground

@Composable
fun AppearanceSettingsSheet(
    themeMode: VetraThemeMode,
    amoledBlack: Boolean,
    colorPalette: VetraColorPalette,
    glassEffectEnabled: Boolean,
    languageTag: String,
    faviconFetchEnabled: Boolean,
    onThemeModeChanged: (VetraThemeMode) -> Unit,
    onAmoledBlackChanged: (Boolean) -> Unit,
    onColorPaletteChanged: (VetraColorPalette) -> Unit,
    onGlassEffectChanged: (Boolean) -> Unit,
    onLanguageTagChanged: (String) -> Unit,
    onFaviconFetchChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    VetraSheet(onDismissRequest = onDismiss) {
        val previewGlassState = rememberVetraGlassState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_appearance_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )

            // Bounded live theme + LiquidGlass preview card (fixed height prevents sheet over-expansion)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(108.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
            ) {
                VetraAmbientBackdrop(
                    modifier = Modifier
                        .fillMaxSize()
                        .vetraGlassBackground(previewGlassState),
                ) {
                    VetraGlassCard(
                        glassState = previewGlassState,
                        glassEnabled = glassEffectEnabled,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        contentPadding = 12.dp,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = VetraIcons.Vault,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.settings_appearance_preview_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.settings_appearance_preview_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.settings_theme_mode),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    VetraThemeMode.SYSTEM to R.string.settings_theme_system,
                    VetraThemeMode.LIGHT to R.string.settings_theme_light,
                    VetraThemeMode.DARK to R.string.settings_theme_dark,
                ).forEach { (mode, labelRes) ->
                    FilterChip(
                        selected = themeMode == mode,
                        onClick = { onThemeModeChanged(mode) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            ToggleSettingRow(
                title = stringResource(R.string.settings_amoled_black),
                subtitle = stringResource(R.string.settings_amoled_black_desc),
                checked = amoledBlack,
                onCheckedChange = onAmoledBlackChanged,
            )

            Text(
                text = stringResource(R.string.settings_color_palette),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    Triple(VetraColorPalette.DYNAMIC_MONET, R.string.settings_palette_monet, MaterialTheme.colorScheme.primary),
                    Triple(VetraColorPalette.VETRA_TEAL, R.string.settings_palette_teal, Color(0xFF006A6A)),
                    Triple(VetraColorPalette.OBSIDIAN_INDIGO, R.string.settings_palette_indigo, Color(0xFF3949AB)),
                    Triple(VetraColorPalette.AMBER_VAULT, R.string.settings_palette_amber, Color(0xFF8B5000)),
                    Triple(VetraColorPalette.ROSE_QUARTZ, R.string.settings_palette_rose, Color(0xFF984061)),
                ).forEach { (palette, labelRes, swatch) ->
                    FilterChip(
                        selected = colorPalette == palette,
                        onClick = { onColorPaletteChanged(palette) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(swatch),
                            )
                        },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            ToggleSettingRow(
                title = stringResource(R.string.settings_glass_effect),
                subtitle = stringResource(R.string.settings_glass_effect_desc),
                checked = glassEffectEnabled,
                onCheckedChange = onGlassEffectChanged,
            )

            Text(
                text = stringResource(R.string.settings_language),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "" to R.string.settings_language_system,
                    "en" to R.string.settings_language_en,
                    "zh-CN" to R.string.settings_language_zh,
                ).forEach { (tag, labelRes) ->
                    FilterChip(
                        selected = languageTag.equals(tag, ignoreCase = true),
                        onClick = { onLanguageTagChanged(tag) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            ToggleSettingRow(
                title = stringResource(R.string.settings_favicon_fetch),
                subtitle = stringResource(R.string.settings_favicon_fetch_desc),
                checked = faviconFetchEnabled,
                onCheckedChange = onFaviconFetchChanged,
            )

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.settings_done))
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
