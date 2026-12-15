package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.DarkVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LightVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraOledTokens
import dev.tedbin.vetra.core.designsystem.VetraPalettePreview
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.designsystem.previewSwatches
import dev.tedbin.vetra.core.designsystem.resolveCatppuccinColorScheme
import dev.tedbin.vetra.core.designsystem.resolveVetraColorScheme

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
    seedColor: VetraSeedColor? = null,
    onSeedColorChanged: (VetraSeedColor?) -> Unit = {},
    catppuccinFlavor: VetraCatppuccinFlavor? = null,
    onCatppuccinFlavorChanged: (VetraCatppuccinFlavor?) -> Unit = {},
    uiScale: VetraUiScale = VetraUiScale.STANDARD,
    onUiScaleChanged: (VetraUiScale) -> Unit = {},
    hapticsLevel: VetraHapticsLevel = LocalVetraHapticsLevel.current,
    onHapticsLevelChanged: (VetraHapticsLevel) -> Unit = {},
    reduceMotion: Boolean = false,
    onReduceMotionChanged: (Boolean) -> Unit = {},
    solidHighContrastMode: Boolean = false,
    onSolidHighContrastModeChanged: (Boolean) -> Unit = {},
) {
    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
        ) {
            Text(
                text = stringResource(R.string.settings_appearance_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            AppearanceSettingsContent(
                themeMode = themeMode,
                amoledBlack = amoledBlack,
                colorPalette = colorPalette,
                glassEffectEnabled = glassEffectEnabled,
                solidHighContrastMode = solidHighContrastMode,
                languageTag = languageTag,
                faviconFetchEnabled = faviconFetchEnabled,
                seedColor = seedColor,
                catppuccinFlavor = catppuccinFlavor,
                uiScale = uiScale,
                hapticsLevel = hapticsLevel,
                reduceMotion = reduceMotion,
                onThemeModeChanged = onThemeModeChanged,
                onAmoledBlackChanged = onAmoledBlackChanged,
                onColorPaletteChanged = onColorPaletteChanged,
                onSeedColorChanged = onSeedColorChanged,
                onCatppuccinFlavorChanged = onCatppuccinFlavorChanged,
                onUiScaleChanged = onUiScaleChanged,
                onHapticsLevelChanged = onHapticsLevelChanged,
                onReduceMotionChanged = onReduceMotionChanged,
                onGlassEffectChanged = onGlassEffectChanged,
                onSolidHighContrastModeChanged = onSolidHighContrastModeChanged,
                onLanguageTagChanged = onLanguageTagChanged,
                onFaviconFetchChanged = onFaviconFetchChanged,
            )
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.settings_done))
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun AppearanceDualPreviewRow(
    colorPalette: VetraColorPalette,
    catppuccinFlavor: VetraCatppuccinFlavor?,
    seedColor: VetraSeedColor?,
    oledPureBlack: Boolean,
) {
    val currentScheme = MaterialTheme.colorScheme
    val lightScheme = if (catppuccinFlavor != null) {
        resolveCatppuccinColorScheme(VetraCatppuccinFlavor.LATTE, oledPureBlack = false, seedColor = seedColor)
    } else {
        resolveVetraColorScheme(
            palette = colorPalette,
            isDark = false,
            oledPureBlack = false,
            dynamicScheme = if (currentScheme.surface.luminance() >= 0.5f) currentScheme else null,
            seedColor = seedColor,
        )
    }
    val darkScheme = if (catppuccinFlavor != null) {
        val darkFlavor = if (catppuccinFlavor.isDarkFlavor) catppuccinFlavor else VetraCatppuccinFlavor.MOCHA
        resolveCatppuccinColorScheme(darkFlavor, oledPureBlack = oledPureBlack, seedColor = seedColor)
    } else {
        resolveVetraColorScheme(
            palette = colorPalette,
            isDark = true,
            oledPureBlack = oledPureBlack,
            dynamicScheme = if (currentScheme.surface.luminance() < 0.5f) currentScheme else null,
            seedColor = seedColor,
        )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AppearancePreviewMiniCard(
            label = stringResource(R.string.appearance_preview_light),
            previewScheme = lightScheme,
            isDark = false,
            oledPureBlack = false,
            modifier = Modifier.weight(1f),
        )
        AppearancePreviewMiniCard(
            label = stringResource(if (oledPureBlack) R.string.appearance_preview_oled else R.string.appearance_preview_dark),
            previewScheme = darkScheme,
            isDark = true,
            oledPureBlack = oledPureBlack,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AppearancePreviewMiniCard(
    label: String,
    previewScheme: ColorScheme,
    isDark: Boolean,
    oledPureBlack: Boolean,
    modifier: Modifier = Modifier,
) {
    val ext = if (isDark) DarkVetraExtendedColors else LightVetraExtendedColors
    val highlightedPassword = buildAnnotatedString {
        "Vt9#k2!".forEach { ch ->
            val tint = when {
                ch.isDigit() -> ext.passwordDigit
                ch.isLetter() -> ext.passwordLetter
                else -> ext.passwordSymbol
            }
            withStyle(SpanStyle(color = tint, fontWeight = FontWeight.SemiBold)) { append(ch) }
        }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = previewScheme.background,
        border = if (isDark && oledPureBlack) {
            BorderStroke(VetraOledTokens.oledBorderWidth, VetraOledTokens.oledBorderHigh)
        } else {
            VetraM3eTokens.cardBorderStroke()
        },
        shadowElevation = VetraM3eTokens.listCardShadowElevation(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(previewScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(VetraIcons.Vault, contentDescription = null, tint = previewScheme.onPrimaryContainer, modifier = Modifier.size(VetraIconSize.InlineStatus))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = previewScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(modifier = Modifier.size(width = 22.dp, height = 10.dp).clip(CircleShape).background(previewScheme.primary))
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = previewScheme.surfaceContainerHigh,
                border = if (isDark && oledPureBlack) BorderStroke(VetraOledTokens.oledBorderWidth, VetraOledTokens.oledBorderLow) else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraForceLtr {
                        Text(text = highlightedPassword, style = VetraSecretTypography.passwordMono, maxLines = 1)
                    }
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(previewScheme.secondary))
                }
            }
        }
    }
}

@Composable
internal fun AppearanceSeedColorSelector(
    selectedSeed: VetraSeedColor?,
    onSelectSeed: (VetraSeedColor?) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(R.string.appearance_seed_colors), style = MaterialTheme.typography.labelLarge, color = scheme.primary)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = selectedSeed == null,
                onClick = { onSelectSeed(null) },
                label = { Text(stringResource(R.string.appearance_seed_default)) },
            )
            listOf(
                VetraSeedColor.TEAL to R.string.appearance_seed_teal,
                VetraSeedColor.SAPPHIRE to R.string.appearance_seed_sapphire,
                VetraSeedColor.MAUVE to R.string.appearance_seed_mauve,
                VetraSeedColor.PEACH to R.string.appearance_seed_peach,
                VetraSeedColor.ROSE to R.string.appearance_seed_rose,
            ).forEach { (seed, labelRes) ->
                val selected = selectedSeed == seed
                val label = stringResource(labelRes)
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable { onSelectSeed(if (selected) null else seed) }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(seed.swatch)
                            .then(
                                if (selected) {
                                    Modifier.border(2.5.dp, scheme.onSurface, CircleShape)
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(VetraActionIcons.Check, contentDescription = null, tint = scheme.surface, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AppearancePaletteGrid(
    selectedPalette: VetraColorPalette,
    selectedCatppuccin: VetraCatppuccinFlavor?,
    selectedSeed: VetraSeedColor?,
    oledPureBlack: Boolean,
    onSelectPalette: (VetraColorPalette) -> Unit,
    onSelectCatppuccin: (VetraCatppuccinFlavor) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(R.string.settings_color_palette), style = MaterialTheme.typography.labelLarge, color = scheme.primary)
        val curated = listOf(
            VetraColorPalette.DYNAMIC_MONET to R.string.settings_palette_monet,
            VetraColorPalette.VETRA_TEAL to R.string.settings_palette_teal,
            VetraColorPalette.OBSIDIAN_INDIGO to R.string.settings_palette_indigo,
            VetraColorPalette.AMBER_VAULT to R.string.settings_palette_amber,
            VetraColorPalette.ROSE_QUARTZ to R.string.settings_palette_rose,
        )
        PaletteSwatchGrid(
            items = curated.map { (palette, labelRes) ->
                Triple(
                    stringResource(labelRes),
                    selectedCatppuccin == null && selectedPalette == palette,
                    palette.previewSwatches(isDark = isDark, dynamicScheme = scheme, oledPureBlack = oledPureBlack, seedColor = selectedSeed),
                ) to { onSelectPalette(palette) }
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(R.string.appearance_catppuccin_section), style = MaterialTheme.typography.labelLarge, color = scheme.primary)
        val catppuccin = listOf(
            VetraCatppuccinFlavor.LATTE to R.string.appearance_catppuccin_latte,
            VetraCatppuccinFlavor.FRAPPE to R.string.appearance_catppuccin_frappe,
            VetraCatppuccinFlavor.MACCHIATO to R.string.appearance_catppuccin_macchiato,
            VetraCatppuccinFlavor.MOCHA to R.string.appearance_catppuccin_mocha,
        )
        PaletteSwatchGrid(
            items = catppuccin.map { (flavor, labelRes) ->
                Triple(
                    stringResource(labelRes),
                    selectedCatppuccin == flavor,
                    flavor.previewSwatches(oledPureBlack = oledPureBlack, seedColor = selectedSeed),
                ) to { onSelectCatppuccin(flavor) }
            },
        )
    }
}

@Composable
private fun PaletteSwatchGrid(
    items: List<Pair<Triple<String, Boolean, VetraPalettePreview>, () -> Unit>>,
) {
    val scheme = MaterialTheme.colorScheme
    val restingBorder = VetraM3eTokens.cardBorderStroke()
    val restingElevation = VetraM3eTokens.listCardShadowElevation()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(2).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowItems.forEach { (meta, onClick) ->
                    val (label, selected, swatches) = meta
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = swatches.surfaceContainerHigh,
                        border = if (selected) BorderStroke(2.dp, scheme.primary) else restingBorder,
                        shadowElevation = restingElevation,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(20.dp).clip(CircleShape).background(swatches.primary))
                                Box(Modifier.size(16.dp).clip(CircleShape).background(swatches.secondary))
                                Box(Modifier.size(16.dp).clip(CircleShape).background(swatches.primaryContainer))
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (swatches.surfaceContainerHigh.luminance() < 0.45f) Color(0xFFF3F6FA) else Color(0xFF161D1D),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}
