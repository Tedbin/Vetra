package dev.tedbin.vetra.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraAmbientBackdrop
import dev.tedbin.vetra.core.designsystem.VetraCatppuccinFlavor
import dev.tedbin.vetra.core.designsystem.VetraColorPalette
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraHapticIntent
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraSeedColor
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.designsystem.VetraSimpleGlassTopBar
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.VetraTopBarTokens
import dev.tedbin.vetra.core.designsystem.VetraUiScale
import dev.tedbin.vetra.core.designsystem.performReliableVetraHaptic
import dev.tedbin.vetra.core.designsystem.rememberVetraGlassState
import dev.tedbin.vetra.core.designsystem.vetraGlassScrollSource

@Composable
fun AppearanceSettingsScreen(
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
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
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
    glassState: VetraGlassState = rememberVetraGlassState(),
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topBarHeightDp = if (measuredTopBarHeightPx > 0) {
        with(density) { measuredTopBarHeightPx.toDp() }
    } else {
        statusBarTop + VetraTopBarTokens.ContentHeight
    }

    VetraAmbientBackdrop(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .vetraGlassScrollSource(glassState)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
            ) {
                Spacer(modifier = Modifier.height(topBarHeightDp + 4.dp))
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
                Spacer(modifier = Modifier.navigationBarsPadding().height(20.dp))
            }

            VetraSimpleGlassTopBar(
                glassState = glassState,
                title = stringResource(R.string.appearance_screen_title),
                scrolled = scrollState.value > 0,
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = VetraIcons.Back,
                            contentDescription = stringResource(R.string.appearance_back),
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { measuredTopBarHeightPx = it.height },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSettingsContent(
    themeMode: VetraThemeMode,
    amoledBlack: Boolean,
    colorPalette: VetraColorPalette,
    glassEffectEnabled: Boolean,
    solidHighContrastMode: Boolean = false,
    languageTag: String,
    faviconFetchEnabled: Boolean,
    seedColor: VetraSeedColor?,
    catppuccinFlavor: VetraCatppuccinFlavor?,
    uiScale: VetraUiScale,
    hapticsLevel: VetraHapticsLevel,
    reduceMotion: Boolean,
    onThemeModeChanged: (VetraThemeMode) -> Unit,
    onAmoledBlackChanged: (Boolean) -> Unit,
    onColorPaletteChanged: (VetraColorPalette) -> Unit,
    onSeedColorChanged: (VetraSeedColor?) -> Unit,
    onCatppuccinFlavorChanged: (VetraCatppuccinFlavor?) -> Unit,
    onUiScaleChanged: (VetraUiScale) -> Unit,
    onHapticsLevelChanged: (VetraHapticsLevel) -> Unit,
    onReduceMotionChanged: (Boolean) -> Unit,
    onGlassEffectChanged: (Boolean) -> Unit,
    onSolidHighContrastModeChanged: (Boolean) -> Unit = {},
    onLanguageTagChanged: (String) -> Unit,
    onFaviconFetchChanged: (Boolean) -> Unit,
) {
    val view = LocalView.current
    var showTuneSheet by remember { mutableStateOf(false) }

    AppearanceDualPreviewRow(
        colorPalette = colorPalette,
        catppuccinFlavor = catppuccinFlavor,
        seedColor = seedColor,
        oledPureBlack = amoledBlack,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.settings_theme_mode))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                VetraThemeMode.SYSTEM to R.string.settings_theme_system,
                VetraThemeMode.LIGHT to R.string.settings_theme_light,
                VetraThemeMode.DARK to R.string.settings_theme_dark,
            ).forEach { (mode, labelRes) ->
                FilterChip(
                    selected = themeMode == mode,
                    onClick = {
                        performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                        onThemeModeChanged(mode)
                    },
                    label = { Text(stringResource(labelRes)) },
                )
            }
        }
    }

    VetraSegmentedCard(index = 0, count = 1, onClick = { onAmoledBlackChanged(!amoledBlack) }) {
        AppearanceToggleRow(
            title = stringResource(R.string.settings_amoled_black),
            subtitle = stringResource(R.string.settings_amoled_black_desc),
            checked = amoledBlack,
            onCheckedChange = onAmoledBlackChanged,
        )
    }

    AppearanceSeedColorSelector(
        selectedSeed = seedColor,
        onSelectSeed = { seed ->
            performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
            onSeedColorChanged(seed)
        },
    )

    AppearancePaletteGrid(
        selectedPalette = colorPalette,
        selectedCatppuccin = catppuccinFlavor,
        selectedSeed = seedColor,
        oledPureBlack = amoledBlack,
        onSelectPalette = { palette ->
            performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
            onCatppuccinFlavorChanged(null)
            onColorPaletteChanged(palette)
        },
        onSelectCatppuccin = { flavor ->
            performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
            onCatppuccinFlavorChanged(flavor)
        },
        onTunePalette = { showTuneSheet = true },
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.appearance_ui_scale))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            VetraUiScale.entries.forEachIndexed { idx, scale ->
                SegmentedButton(
                    selected = uiScale == scale,
                    onClick = {
                        performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                        onUiScaleChanged(scale)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = VetraUiScale.entries.size),
                    label = { Text(scale.percentLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.appearance_haptics_level))
        val hapticsOptions = listOf(
            VetraHapticsLevel.OFF to R.string.appearance_haptics_off,
            VetraHapticsLevel.LIGHT to R.string.appearance_haptics_light,
            VetraHapticsLevel.STRONG to R.string.appearance_haptics_strong,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            hapticsOptions.forEachIndexed { idx, (level, labelRes) ->
                SegmentedButton(
                    selected = hapticsLevel == level,
                    onClick = {
                        performReliableVetraHaptic(view, level, VetraHapticIntent.SEGMENT_TICK)
                        onHapticsLevelChanged(level)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = hapticsOptions.size),
                    label = { Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
        VetraSegmentedCard(index = 0, count = 3, onClick = { onReduceMotionChanged(!reduceMotion) }) {
            AppearanceToggleRow(
                title = stringResource(R.string.appearance_reduce_motion),
                subtitle = stringResource(R.string.appearance_reduce_motion_desc),
                checked = reduceMotion,
                onCheckedChange = onReduceMotionChanged,
            )
        }
        VetraSegmentedCard(index = 1, count = 3, onClick = { onSolidHighContrastModeChanged(!solidHighContrastMode) }) {
            AppearanceToggleRow(
                title = stringResource(R.string.settings_solid_high_contrast),
                subtitle = stringResource(R.string.settings_solid_high_contrast_desc),
                checked = solidHighContrastMode,
                onCheckedChange = onSolidHighContrastModeChanged,
            )
        }
        VetraSegmentedCard(
            index = 2,
            count = 3,
            onClick = if (!solidHighContrastMode) ({ onGlassEffectChanged(!glassEffectEnabled) }) else null,
        ) {
            AppearanceToggleRow(
                title = stringResource(R.string.settings_glass_effect),
                subtitle = stringResource(R.string.settings_glass_effect_desc),
                checked = glassEffectEnabled && !solidHighContrastMode,
                enabled = !solidHighContrastMode,
                onCheckedChange = onGlassEffectChanged,
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(stringResource(R.string.settings_language))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "" to R.string.settings_language_system,
                "en" to R.string.settings_language_en,
                "zh-CN" to R.string.settings_language_zh,
                "ar" to R.string.settings_language_ar,
            ).forEach { (tag, labelRes) ->
                FilterChip(
                    selected = languageTag.equals(tag, ignoreCase = true),
                    onClick = {
                        performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                        onLanguageTagChanged(tag)
                    },
                    label = { Text(stringResource(labelRes)) },
                )
            }
        }
    }

    VetraSegmentedCard(index = 0, count = 1, onClick = { onFaviconFetchChanged(!faviconFetchEnabled) }) {
        AppearanceToggleRow(
            title = stringResource(R.string.settings_favicon_fetch),
            subtitle = stringResource(R.string.settings_favicon_fetch_desc),
            checked = faviconFetchEnabled,
            onCheckedChange = onFaviconFetchChanged,
        )
    }

    if (showTuneSheet) {
        VetraSheet(onDismissRequest = { showTuneSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.appearance_palette_tune),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                AppearanceDualPreviewRow(colorPalette, catppuccinFlavor, seedColor, amoledBlack)
                AppearanceSeedColorSelector(
                    selectedSeed = seedColor,
                    onSelectSeed = { seed ->
                        performReliableVetraHaptic(view, hapticsLevel, VetraHapticIntent.SEGMENT_TICK)
                        onSeedColorChanged(seed)
                    },
                )
                Button(onClick = { showTuneSheet = false }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_done))
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
internal fun AppearanceToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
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
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}
