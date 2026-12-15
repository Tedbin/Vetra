package dev.tedbin.vetra.feature.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.designsystem.resolveCatppuccinColorScheme
import dev.tedbin.vetra.core.designsystem.resolveVetraColorScheme

internal fun paletteDisplayNameRes(palette: VetraColorPalette): Int = when (palette) {
    VetraColorPalette.DYNAMIC_MONET -> R.string.settings_palette_default
    VetraColorPalette.OCEAN_BLUE -> R.string.settings_palette_ocean_blue
    VetraColorPalette.SUNSET_ORANGE -> R.string.settings_palette_sunset_orange
    VetraColorPalette.FOREST_GREEN -> R.string.settings_palette_forest_green
    VetraColorPalette.TECH_PURPLE -> R.string.settings_palette_tech_purple
    VetraColorPalette.BLACK_MAMBA -> R.string.settings_palette_black_mamba
    VetraColorPalette.GREY_STYLE -> R.string.settings_palette_grey_style
    VetraColorPalette.VETRA_TEAL -> R.string.settings_palette_teal
    VetraColorPalette.OBSIDIAN_INDIGO -> R.string.settings_palette_indigo
    VetraColorPalette.AMBER_VAULT -> R.string.settings_palette_amber
    VetraColorPalette.ROSE_QUARTZ -> R.string.settings_palette_rose
}

private val MonicaClassicPalettes = listOf(
    VetraColorPalette.DYNAMIC_MONET,
    VetraColorPalette.OCEAN_BLUE,
    VetraColorPalette.SUNSET_ORANGE,
    VetraColorPalette.FOREST_GREEN,
    VetraColorPalette.TECH_PURPLE,
    VetraColorPalette.BLACK_MAMBA,
    VetraColorPalette.GREY_STYLE,
)

private val VetraCuratedPalettes = listOf(
    VetraColorPalette.VETRA_TEAL,
    VetraColorPalette.OBSIDIAN_INDIGO,
    VetraColorPalette.AMBER_VAULT,
    VetraColorPalette.ROSE_QUARTZ,
)

private val MonicaCatppuccinFlavors = listOf(
    VetraCatppuccinFlavor.LATTE to R.string.appearance_catppuccin_latte,
    VetraCatppuccinFlavor.FRAPPE to R.string.appearance_catppuccin_frappe,
    VetraCatppuccinFlavor.MACCHIATO to R.string.appearance_catppuccin_macchiato,
    VetraCatppuccinFlavor.MOCHA to R.string.appearance_catppuccin_mocha,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val paletteGlyphMorph by lazy { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class PaletteGlyphOutline(private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = paletteGlyphMorph.toPath(progress)
        path.transform(Matrix().apply { scale(size.width, size.height) })
        path.translate(size.center - path.getBounds().center)
        return Outline.Generic(path)
    }
}

/**
 * Monica Pass 3-sector palette badge (`44.dp`) morphing from `Circle` to `Cookie9Sided` when selected.
 */
@Composable
internal fun PaletteGlyph(
    colors: ColorScheme,
    selected: Boolean,
    modifier: Modifier = Modifier,
    motion: Boolean = true,
) {
    val target = if (selected) 1f else 0f
    val progress = if (motion) {
        val animated by animateFloatAsState(target, tween(300), label = "paletteBadge")
        animated
    } else {
        target
    }
    val shape = remember(progress) { PaletteGlyphOutline(progress) }
    Column(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .border((0.5f + progress).dp, colors.outline.copy(alpha = 0.35f + 0.55f * progress), shape),
    ) {
        Spacer(Modifier.fillMaxWidth().weight(1f).background(colors.surfaceContainerHigh))
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Spacer(Modifier.fillMaxHeight().weight(1f).background(colors.primary))
            Spacer(Modifier.fillMaxHeight().weight(1f).background(colors.tertiary))
        }
    }
}

/**
 * Monica Pass connected vertical `PaletteTile` (`24.dp` outer / `5.dp` inner corners, `64.dp` min height,
 * `surfaceContainer -> secondaryContainer` fill, `44.dp` `PaletteGlyph`, `titleMedium` label, trailing `Tune` button).
 */
@Composable
internal fun PaletteTile(
    name: String,
    colors: ColorScheme,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    motion: Boolean,
    onClick: () -> Unit,
    onTuneClick: (() -> Unit)? = null,
) {
    val theme = MaterialTheme.colorScheme
    val top = if (first) 24.dp else 5.dp
    val bottom = if (last) 24.dp else 5.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val fill by animateColorAsState(
        targetValue = if (selected) theme.secondaryContainer else theme.surfaceContainer,
        animationSpec = if (motion) tween(180) else snap(),
        label = "paletteRow",
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = shape,
        color = fill,
        contentColor = if (selected) theme.onSecondaryContainer else theme.onSurface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PaletteGlyph(colors = colors, selected = selected, modifier = Modifier.size(44.dp), motion = motion)
            Text(
                text = name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = theme.secondary,
                    contentColor = theme.onSecondary,
                    modifier = if (onTuneClick != null) {
                        Modifier.clip(CircleShape).clickable(onClick = onTuneClick)
                    } else {
                        Modifier
                    },
                ) {
                    Icon(
                        imageVector = VetraActionIcons.Tune,
                        contentDescription = stringResource(R.string.appearance_palette_tune),
                        modifier = Modifier.padding(8.dp).size(18.dp),
                    )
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
    onTunePalette: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val motion = !isVetraReducedMotionEnabled

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.appearance_palette_classic))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonicaClassicPalettes.forEachIndexed { idx, palette ->
                val isSelected = selectedCatppuccin == null && selectedPalette == palette
                val previewScheme = remember(palette, isDark, oledPureBlack, selectedSeed, scheme) {
                    resolveVetraColorScheme(
                        palette = palette,
                        isDark = isDark,
                        oledPureBlack = oledPureBlack,
                        dynamicScheme = if (palette == VetraColorPalette.DYNAMIC_MONET) scheme else null,
                        seedColor = selectedSeed,
                    )
                }
                PaletteTile(
                    name = stringResource(paletteDisplayNameRes(palette)),
                    colors = previewScheme,
                    selected = isSelected,
                    first = idx == 0,
                    last = idx == MonicaClassicPalettes.lastIndex,
                    motion = motion,
                    onClick = { if (isSelected) onTunePalette?.invoke() else onSelectPalette(palette) },
                    onTuneClick = onTunePalette,
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.appearance_catppuccin_section))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonicaCatppuccinFlavors.forEachIndexed { idx, (flavor, labelRes) ->
                val isSelected = selectedCatppuccin == flavor
                val previewScheme = remember(flavor, oledPureBlack, selectedSeed) {
                    resolveCatppuccinColorScheme(flavor, oledPureBlack = oledPureBlack, seedColor = selectedSeed)
                }
                PaletteTile(
                    name = stringResource(labelRes),
                    colors = previewScheme,
                    selected = isSelected,
                    first = idx == 0,
                    last = idx == MonicaCatppuccinFlavors.lastIndex,
                    motion = motion,
                    onClick = { if (isSelected) onTunePalette?.invoke() else onSelectCatppuccin(flavor) },
                    onTuneClick = onTunePalette,
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.appearance_palette_vetra))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            VetraCuratedPalettes.forEachIndexed { idx, palette ->
                val isSelected = selectedCatppuccin == null && selectedPalette == palette
                val previewScheme = remember(palette, isDark, oledPureBlack, selectedSeed) {
                    resolveVetraColorScheme(
                        palette = palette,
                        isDark = isDark,
                        oledPureBlack = oledPureBlack,
                        seedColor = selectedSeed,
                    )
                }
                PaletteTile(
                    name = stringResource(paletteDisplayNameRes(palette)),
                    colors = previewScheme,
                    selected = isSelected,
                    first = idx == 0,
                    last = idx == VetraCuratedPalettes.lastIndex,
                    motion = motion,
                    onClick = { if (isSelected) onTunePalette?.invoke() else onSelectPalette(palette) },
                    onTuneClick = onTunePalette,
                )
            }
        }
    }
}
