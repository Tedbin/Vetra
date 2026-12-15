package dev.tedbin.vetra.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraGroupedSection
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSheet
import dev.tedbin.vetra.core.session.VetraSecurityPreferences

enum class VetraDockModule(
    val id: String,
    val required: Boolean,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descRes: Int,
) {
    VAULT(VetraSecurityPreferences.DOCK_VAULT, true, R.string.m5_t4_dock_mod_vault, R.string.m5_t4_dock_mod_vault_desc),
    AUTHENTICATOR(VetraSecurityPreferences.DOCK_AUTHENTICATOR, false, R.string.m5_t4_dock_mod_authenticator, R.string.m5_t4_dock_mod_authenticator_desc),
    STEAM(VetraSecurityPreferences.DOCK_STEAM, false, R.string.m5_t4_dock_mod_steam, R.string.m5_t4_dock_mod_steam_desc),
    WALLET(VetraSecurityPreferences.DOCK_WALLET, false, R.string.m5_t4_dock_mod_wallet, R.string.m5_t4_dock_mod_wallet_desc),
    NOTES(VetraSecurityPreferences.DOCK_NOTES, false, R.string.m5_t4_dock_mod_notes, R.string.m5_t4_dock_mod_notes_desc),
    PASSKEY(VetraSecurityPreferences.DOCK_PASSKEY, false, R.string.m5_t4_dock_mod_passkey, R.string.m5_t4_dock_mod_passkey_desc),
    TOOLS(VetraSecurityPreferences.DOCK_TOOLS, false, R.string.m5_t4_dock_mod_tools, R.string.m5_t4_dock_mod_tools_desc),
    SETTINGS(VetraSecurityPreferences.DOCK_SETTINGS, true, R.string.m5_t4_dock_mod_settings, R.string.m5_t4_dock_mod_settings_desc),
    ;

    fun icon(): ImageVector = when (this) {
        VAULT -> VetraIcons.Vault
        AUTHENTICATOR -> VetraIcons.Authenticator
        STEAM -> VetraIcons.Security
        WALLET -> VetraActionIcons.CreditCard
        NOTES -> VetraActionIcons.Description
        PASSKEY -> VetraIcons.Key
        TOOLS -> VetraActionIcons.Tune
        SETTINGS -> VetraIcons.Settings
    }

    companion object {
        fun fromId(id: String): VetraDockModule? =
            entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
    }
}

enum class DockValidationState {
    VALID,
    TOO_FEW,
    TOO_MANY,
}

object DockCustomizationRules {
    const val MIN_TABS: Int = VetraSecurityPreferences.MIN_DOCK_TABS
    const val MAX_TABS: Int = VetraSecurityPreferences.MAX_DOCK_TABS
    val defaultTabIds: List<String> = VetraSecurityPreferences.DEFAULT_DOCK_TAB_IDS

    fun normalize(tabIds: List<String>): List<String> =
        VetraSecurityPreferences.sanitizeDockTabIds(tabIds)

    private fun cleanDraft(tabIds: List<String>): MutableList<String> {
        val cleaned = LinkedHashSet<String>()
        for (token in tabIds) {
            val normalized = token.trim().uppercase()
            if (normalized in VetraSecurityPreferences.SUPPORTED_DOCK_TAB_IDS) {
                cleaned.add(normalized)
            }
        }
        val result = cleaned.toMutableList()
        if (VetraSecurityPreferences.DOCK_VAULT !in result) {
            result.add(0, VetraSecurityPreferences.DOCK_VAULT)
        }
        if (VetraSecurityPreferences.DOCK_SETTINGS !in result) {
            result.add(VetraSecurityPreferences.DOCK_SETTINGS)
        }
        return result
    }

    fun validate(tabIds: List<String>): DockValidationState {
        val count = cleanDraft(tabIds).size
        return when {
            count < MIN_TABS -> DockValidationState.TOO_FEW
            count > MAX_TABS -> DockValidationState.TOO_MANY
            else -> DockValidationState.VALID
        }
    }

    fun canSave(tabIds: List<String>): Boolean = validate(tabIds) == DockValidationState.VALID

    fun toggleModule(currentTabIds: List<String>, moduleId: String, enabled: Boolean): List<String> {
        val draft = cleanDraft(currentTabIds)
        val module = VetraDockModule.fromId(moduleId) ?: return draft.toList()
        if (enabled) {
            if (module.id !in draft) {
                val settingsIndex = draft.indexOf(VetraSecurityPreferences.DOCK_SETTINGS)
                if (settingsIndex >= 0) draft.add(settingsIndex, module.id) else draft.add(module.id)
            }
        } else if (!module.required) {
            draft.remove(module.id)
        }
        return draft.toList()
    }

    fun moveModule(currentTabIds: List<String>, moduleId: String, delta: Int): List<String> {
        val draft = cleanDraft(currentTabIds)
        if (delta == 0) return draft.toList()
        val index = draft.indexOf(moduleId.trim().uppercase())
        if (index < 0) return draft.toList()
        val targetIndex = (index + delta).coerceIn(0, draft.lastIndex)
        if (targetIndex == index) return draft.toList()
        val item = draft.removeAt(index)
        draft.add(targetIndex, item)
        return draft.toList()
    }

    fun orderedDisplayModules(activeTabIds: List<String>): List<VetraDockModule> {
        val active = cleanDraft(activeTabIds).mapNotNull(VetraDockModule::fromId)
        val inactive = VetraDockModule.entries.filter { it !in active }
        return active + inactive
    }

    fun resetToDefault(): List<String> = defaultTabIds
}

@Composable
fun DockCustomizationSheet(
    currentTabIds: List<String>,
    onApplyTabIds: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftTabs by remember(currentTabIds) { mutableStateOf(DockCustomizationRules.normalize(currentTabIds)) }
    val orderedModules = remember(draftTabs) { DockCustomizationRules.orderedDisplayModules(draftTabs) }
    val validationState = remember(draftTabs) { DockCustomizationRules.validate(draftTabs) }
    val cs = MaterialTheme.colorScheme

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.m5_t4_dock_sheet_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.m5_t4_dock_sheet_subtitle), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Text(stringResource(R.string.m5_t4_dock_preview_label, draftTabs.size), style = MaterialTheme.typography.labelLarge, color = if (validationState == DockValidationState.VALID) cs.primary else cs.error)
            if (validationState != DockValidationState.VALID) {
                Text(
                    text = stringResource(
                        if (validationState == DockValidationState.TOO_FEW) R.string.m5_t4_dock_error_too_few else R.string.m5_t4_dock_error_too_many,
                        DockCustomizationRules.MIN_TABS,
                        DockCustomizationRules.MAX_TABS,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.error,
                )
            }
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                draftTabs.mapNotNull(VetraDockModule::fromId).forEach { module ->
                    AssistChip(
                        onClick = {},
                        label = { Text(stringResource(module.titleRes), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(module.icon(), null, modifier = Modifier.size(16.dp)) },
                    )
                }
            }
            VetraGroupedSection {
                orderedModules.forEachIndexed { idx, module ->
                    if (idx > 0) VetraHairlineDivider(startIndent = SETTINGS_ROW_DIVIDER_INDENT)
                    val enabledIndex = draftTabs.indexOf(module.id)
                    val isEnabled = enabledIndex >= 0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = SETTINGS_ROW_MIN_HEIGHT)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            imageVector = module.icon(),
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(VetraIconSize.Action),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(stringResource(module.titleRes), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (module.required) {
                                    Text(stringResource(R.string.m5_t4_dock_required_badge), style = MaterialTheme.typography.labelSmall, color = cs.primary)
                                }
                            }
                            Text(stringResource(module.descRes), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (isEnabled) {
                            IconButton(onClick = { draftTabs = DockCustomizationRules.moveModule(draftTabs, module.id, -1) }, enabled = enabledIndex > 0) {
                                Icon(VetraExtraIcons.ExpandLess, contentDescription = stringResource(R.string.m5_t4_dock_move_up))
                            }
                            IconButton(onClick = { draftTabs = DockCustomizationRules.moveModule(draftTabs, module.id, +1) }, enabled = enabledIndex < draftTabs.lastIndex) {
                                Icon(VetraExtraIcons.ExpandMore, contentDescription = stringResource(R.string.m5_t4_dock_move_down))
                            }
                        }
                        Switch(checked = isEnabled, enabled = !module.required, onCheckedChange = { draftTabs = DockCustomizationRules.toggleModule(draftTabs, module.id, it) })
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { draftTabs = DockCustomizationRules.resetToDefault() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.m5_t4_dock_reset_default))
                }
                Button(
                    enabled = validationState == DockValidationState.VALID,
                    onClick = { onApplyTabIds(DockCustomizationRules.normalize(draftTabs)); onDismiss() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.m5_t4_dock_save))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
