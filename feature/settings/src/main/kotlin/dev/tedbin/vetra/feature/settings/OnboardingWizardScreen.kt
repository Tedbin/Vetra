package dev.tedbin.vetra.feature.settings

import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraCrystalShieldEmblem
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraHapticsLevel
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraThemeMode
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.session.VetraSecurityPreferences

const val ONBOARDING_TOTAL_STEPS: Int = 7

enum class OnboardingLayoutPreset(
    val id: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descRes: Int,
    val dockTabIds: List<String>,
    val vaultListDensity: String,
    val vaultGroupMode: String,
) {
    STANDARD(
        "STANDARD", R.string.m5_t4_preset_standard, R.string.m5_t4_preset_standard_desc,
        listOf(VetraSecurityPreferences.DOCK_VAULT, VetraSecurityPreferences.DOCK_AUTHENTICATOR, VetraSecurityPreferences.DOCK_WALLET, VetraSecurityPreferences.DOCK_NOTES, VetraSecurityPreferences.DOCK_SETTINGS),
        "COMFORTABLE", "ALL",
    ),
    MINIMAL_PASSWORD(
        "MINIMAL_PASSWORD", R.string.m5_t4_preset_minimal, R.string.m5_t4_preset_minimal_desc,
        listOf(VetraSecurityPreferences.DOCK_VAULT, VetraSecurityPreferences.DOCK_SETTINGS),
        "COMPACT", "ALL",
    ),
    GAMING_SECURITY(
        "GAMING_SECURITY", R.string.m5_t4_preset_gaming, R.string.m5_t4_preset_gaming_desc,
        listOf(VetraSecurityPreferences.DOCK_VAULT, VetraSecurityPreferences.DOCK_AUTHENTICATOR, VetraSecurityPreferences.DOCK_STEAM, VetraSecurityPreferences.DOCK_GENERATOR, VetraSecurityPreferences.DOCK_SETTINGS),
        "COMFORTABLE", "CATEGORY",
    ),
    WALLET_NOTES(
        "WALLET_NOTES", R.string.m5_t4_preset_wallet, R.string.m5_t4_preset_wallet_desc,
        listOf(VetraSecurityPreferences.DOCK_VAULT, VetraSecurityPreferences.DOCK_WALLET, VetraSecurityPreferences.DOCK_NOTES, VetraSecurityPreferences.DOCK_GENERATOR, VetraSecurityPreferences.DOCK_SETTINGS),
        "COMFORTABLE", "CATEGORY",
    ),
    ;

    companion object {
        fun fromStored(value: String?): OnboardingLayoutPreset =
            entries.firstOrNull { it.id.equals(value?.trim(), ignoreCase = true) } ?: STANDARD
    }
}

@Immutable
data class OnboardingResult(
    val layoutPreset: OnboardingLayoutPreset,
    val dockTabIds: List<String>,
    val vaultListDensity: String,
    val vaultGroupMode: String,
    val autoPromptBiometric: Boolean,
    val themeMode: VetraThemeMode,
    val hapticsLevel: VetraHapticsLevel,
    val reduceMotionEnabled: Boolean,
)

fun buildOnboardingResult(
    preset: OnboardingLayoutPreset,
    customDockTabIds: List<String>? = null,
    autoPromptBiometric: Boolean = true,
    themeMode: VetraThemeMode = VetraThemeMode.SYSTEM,
    hapticsLevel: VetraHapticsLevel = VetraHapticsLevel.LIGHT,
    reduceMotionEnabled: Boolean = false,
): OnboardingResult = OnboardingResult(
    layoutPreset = preset,
    dockTabIds = DockCustomizationRules.normalize(customDockTabIds ?: preset.dockTabIds),
    vaultListDensity = preset.vaultListDensity,
    vaultGroupMode = preset.vaultGroupMode,
    autoPromptBiometric = autoPromptBiometric,
    themeMode = themeMode,
    hapticsLevel = hapticsLevel,
    reduceMotionEnabled = reduceMotionEnabled,
)

@Composable
fun OnboardingWizardScreen(
    initialPreset: OnboardingLayoutPreset = OnboardingLayoutPreset.STANDARD,
    initialDockTabIds: List<String> = initialPreset.dockTabIds,
    initialThemeMode: VetraThemeMode = VetraThemeMode.SYSTEM,
    initialHapticsLevel: VetraHapticsLevel = VetraHapticsLevel.LIGHT,
    initialReduceMotion: Boolean = false,
    initialAutoPromptBiometric: Boolean = true,
    onOpenAutofillSettings: () -> Unit = {},
    onOpenCredentialProviderSettings: () -> Unit = {},
    onSkip: (OnboardingResult) -> Unit,
    onComplete: (OnboardingResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    var stepIndex by remember { mutableIntStateOf(0) }
    var selectedPreset by remember { mutableStateOf(initialPreset) }
    var dockTabIds by remember { mutableStateOf(DockCustomizationRules.normalize(initialDockTabIds)) }
    var autoPromptBiometric by remember { mutableStateOf(initialAutoPromptBiometric) }
    var themeMode by remember { mutableStateOf(initialThemeMode) }
    var hapticsLevel by remember { mutableStateOf(initialHapticsLevel) }
    var reduceMotion by remember { mutableStateOf(initialReduceMotion) }
    val reducedMotion = isVetraReducedMotionEnabled || reduceMotion
    val progress by animateFloatAsState(
        targetValue = (stepIndex + 1).toFloat() / ONBOARDING_TOTAL_STEPS.toFloat(),
        animationSpec = if (reducedMotion) snap() else VetraMotionTokens.expressiveSpring(),
        label = "onboardingProgress",
    )

    fun currentResult(): OnboardingResult = buildOnboardingResult(
        selectedPreset, dockTabIds, autoPromptBiometric, themeMode, hapticsLevel, reduceMotion,
    )

    Scaffold(
        modifier = modifier,
        bottomBar = {
            Surface(color = VetraM3eTokens.listCardContainerColor(), border = VetraM3eTokens.chromeBorderStroke()) {
                Row(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (stepIndex > 0) {
                        OutlinedButton(
                            onClick = { stepIndex = (stepIndex - 1).coerceAtLeast(0) },
                            modifier = Modifier.heightIn(min = 48.dp).weight(1f),
                        ) { Text(stringResource(R.string.m5_t4_onboarding_prev)) }
                    }
                    TextButton(onClick = { onSkip(currentResult()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.m5_t4_onboarding_skip))
                    }
                    Button(
                        onClick = { if (stepIndex < ONBOARDING_TOTAL_STEPS - 1) stepIndex += 1 else onComplete(currentResult()) },
                        modifier = Modifier.heightIn(min = 48.dp).weight(1f),
                    ) {
                        Text(stringResource(if (stepIndex < ONBOARDING_TOTAL_STEPS - 1) R.string.m5_t4_onboarding_next else R.string.m5_t4_onboarding_finish))
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.SectionVerticalSpacing),
        ) {
            Text(
                text = stringResource(R.string.m5_t4_onboarding_step_counter, stepIndex + 1, ONBOARDING_TOTAL_STEPS),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape))
            when (stepIndex) {
                0 -> OnboardingWelcomeStep()
                1 -> OnboardingPresetStep(selectedPreset, reducedMotion) { preset ->
                    selectedPreset = preset
                    dockTabIds = DockCustomizationRules.normalize(preset.dockTabIds)
                }
                2 -> OnboardingDockStep(dockTabIds) { id, enabled ->
                    dockTabIds = DockCustomizationRules.toggleModule(dockTabIds, id, enabled)
                }
                3 -> OnboardingBiometricStep(autoPromptBiometric) { autoPromptBiometric = it }
                4 -> OnboardingAutofillStep(onOpenAutofillSettings, onOpenCredentialProviderSettings)
                5 -> OnboardingAppearanceStep(themeMode, hapticsLevel, reduceMotion, { themeMode = it }, { hapticsLevel = it }, { reduceMotion = it })
                else -> OnboardingFinishStep(selectedPreset, dockTabIds)
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun OnboardingStepHeader(@StringRes titleRes: Int, @StringRes bodyRes: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(titleRes), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(stringResource(bodyRes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun OnboardingWelcomeStep() {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) { VetraCrystalShieldEmblem(size = 52.dp) }
    OnboardingStepHeader(R.string.m5_t4_onboarding_s1_title, R.string.m5_t4_onboarding_s1_body)
    val pillars = listOf(
        VetraIcons.Vault to R.string.m5_t4_onboarding_s1_p1,
        VetraActionIcons.Fingerprint to R.string.m5_t4_onboarding_s1_p2,
        VetraActionIcons.Sync to R.string.m5_t4_onboarding_s1_p3,
    )
    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
        pillars.forEachIndexed { idx, (icon, textRes) ->
            VetraSegmentedCard(index = idx, count = pillars.size) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VetraIconBadge(icon = icon)
                    Text(stringResource(textRes), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun OnboardingPresetStep(selectedPreset: OnboardingLayoutPreset, reducedMotion: Boolean, onSelectPreset: (OnboardingLayoutPreset) -> Unit) {
    OnboardingStepHeader(R.string.m5_t4_onboarding_s2_title, R.string.m5_t4_onboarding_s2_body)
    OnboardingPhoneSkeletonPreview(selectedPreset = selectedPreset, reducedMotion = reducedMotion)
    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
        OnboardingLayoutPreset.entries.forEachIndexed { idx, preset ->
            val selected = preset == selectedPreset
            VetraSegmentedCard(
                index = idx,
                count = OnboardingLayoutPreset.entries.size,
                onClick = { onSelectPreset(preset) },
                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else VetraM3eTokens.listCardContainerColor(),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VetraIconBadge(icon = if (selected) VetraActionIcons.Check else VetraExtraIcons.AutoAwesome)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(preset.titleRes), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(preset.descRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    Text(stringResource(R.string.m5_t4_onboarding_preview_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        selectedPreset.dockTabIds.mapNotNull(VetraDockModule::fromId).forEach { mod ->
            AssistChip(onClick = {}, label = { Text(stringResource(mod.titleRes)) }, leadingIcon = { Icon(mod.icon(), null, modifier = Modifier.size(VetraIconSize.InlineStatus)) })
        }
    }
}

@Composable
private fun OnboardingPhoneSkeletonPreview(selectedPreset: OnboardingLayoutPreset, reducedMotion: Boolean) {
    val cs = MaterialTheme.colorScheme
    val animSpec = if (reducedMotion) snap() else VetraMotionTokens.bouncySpring<IntSize>()
    val modules = selectedPreset.dockTabIds.mapNotNull(VetraDockModule::fromId)
    val rowCount = if (selectedPreset.vaultListDensity == "COMPACT") 3 else 2

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.width(216.dp),
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerLowest,
            border = VetraM3eTokens.cardBorderStroke(),
            shadowElevation = VetraM3eTokens.listCardShadowElevation(),
        ) {
            Column(modifier = Modifier.padding(10.dp).animateContentSize(animSpec), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(CircleShape).background(cs.outlineVariant))
                if (selectedPreset.vaultGroupMode == "CATEGORY") {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(3) { idx ->
                            Box(Modifier.height(10.dp).weight(1f).clip(CircleShape).background(if (idx == 0) cs.primaryContainer else cs.surfaceContainerHigh))
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(rowCount) { idx ->
                        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), color = cs.surfaceContainerLow) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = if (rowCount == 3) 5.dp else 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(Modifier.size(14.dp).clip(CircleShape).background(if (idx == 0) cs.primaryContainer else cs.secondaryContainer))
                                Box(Modifier.height(6.dp).weight(1f).clip(CircleShape).background(cs.onSurface.copy(alpha = 0.22f)))
                                if (selectedPreset != OnboardingLayoutPreset.MINIMAL_PASSWORD && idx == 0) {
                                    Box(Modifier.size(24.dp, 10.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.24f)))
                                }
                            }
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().animateContentSize(animSpec),
                    shape = CircleShape,
                    color = cs.surfaceContainerHigh,
                    border = VetraM3eTokens.cardBorderStroke(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        modules.forEachIndexed { idx, mod ->
                            Box(
                                modifier = Modifier.size(24.dp).clip(CircleShape).background(if (idx == 0) cs.primaryContainer else cs.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(mod.icon(), null, tint = if (idx == 0) cs.onPrimaryContainer else cs.onSurfaceVariant, modifier = Modifier.size(VetraIconSize.InlineStatus))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingDockStep(dockTabIds: List<String>, onToggleModule: (String, Boolean) -> Unit) {
    OnboardingStepHeader(R.string.m5_t4_onboarding_s3_title, R.string.m5_t4_onboarding_s3_body)
    Column(verticalArrangement = Arrangement.spacedBy(VetraM3eTokens.ConnectedCardSpacing)) {
        VetraDockModule.entries.forEachIndexed { idx, mod ->
            VetraSegmentedCard(index = idx, count = VetraDockModule.entries.size) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VetraIconBadge(icon = mod.icon())
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(mod.titleRes), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(mod.descRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = mod.id in dockTabIds, enabled = !mod.required, onCheckedChange = { onToggleModule(mod.id, it) })
                }
            }
        }
    }
}

@Composable
private fun OnboardingBiometricStep(autoPromptBiometric: Boolean, onAutoPromptChanged: (Boolean) -> Unit) {
    OnboardingStepHeader(R.string.m5_t4_onboarding_s4_title, R.string.m5_t4_onboarding_s4_body)
    VetraSegmentedCard(index = 0, count = 1) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VetraIconBadge(icon = VetraActionIcons.Fingerprint)
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.m5_t4_onboarding_s4_toggle), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.m5_t4_onboarding_s4_toggle_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = autoPromptBiometric, onCheckedChange = onAutoPromptChanged)
        }
    }
}

@Composable
private fun OnboardingAutofillStep(onOpenAutofillSettings: () -> Unit, onOpenCredentialProviderSettings: () -> Unit) {
    OnboardingStepHeader(R.string.m5_t4_onboarding_s5_title, R.string.m5_t4_onboarding_s5_body)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onOpenAutofillSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.m5_t4_onboarding_s5_autofill_btn)) }
        OutlinedButton(onClick = onOpenCredentialProviderSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.m5_t4_onboarding_s5_passkey_btn)) }
    }
}

@Composable
private fun OnboardingAppearanceStep(
    themeMode: VetraThemeMode,
    hapticsLevel: VetraHapticsLevel,
    reduceMotion: Boolean,
    onThemeModeChanged: (VetraThemeMode) -> Unit,
    onHapticsLevelChanged: (VetraHapticsLevel) -> Unit,
    onReduceMotionChanged: (Boolean) -> Unit,
) {
    OnboardingStepHeader(R.string.m5_t4_onboarding_s6_title, R.string.m5_t4_onboarding_s6_body)
    Text(stringResource(R.string.m5_t4_onboarding_s6_theme), style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VetraThemeMode.entries.forEach { mode -> FilterChip(selected = themeMode == mode, onClick = { onThemeModeChanged(mode) }, label = { Text(mode.name) }) }
    }
    Text(stringResource(R.string.m5_t4_onboarding_s6_haptics), style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VetraHapticsLevel.entries.forEach { level -> FilterChip(selected = hapticsLevel == level, onClick = { onHapticsLevelChanged(level) }, label = { Text(level.name) }) }
    }
    VetraSegmentedCard(index = 0, count = 1) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VetraIconBadge(icon = VetraIcons.Palette)
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.m5_t4_onboarding_s6_reduce_motion), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.m5_t4_onboarding_s6_reduce_motion_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = reduceMotion, onCheckedChange = onReduceMotionChanged)
        }
    }
}

@Composable
private fun OnboardingFinishStep(preset: OnboardingLayoutPreset, dockTabIds: List<String>) {
    OnboardingStepHeader(R.string.m5_t4_onboarding_s7_title, R.string.m5_t4_onboarding_s7_body)
    VetraSegmentedCard(index = 0, count = 1) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.m5_t4_onboarding_summary_preset, stringResource(preset.titleRes)), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.m5_t4_onboarding_summary_dock, dockTabIds.size), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.m5_t4_onboarding_summary_density, preset.vaultListDensity), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
