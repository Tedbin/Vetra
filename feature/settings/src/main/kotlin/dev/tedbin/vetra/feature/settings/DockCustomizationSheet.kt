package dev.tedbin.vetra.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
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

object DockCustomizationRules {
    val defaultTabIds: List<String> = VetraSecurityPreferences.DEFAULT_DOCK_TAB_IDS

    fun normalize(tabIds: List<String>): List<String> =
        VetraSecurityPreferences.sanitizeDockTabIds(tabIds)

    fun toggleModule(currentTabIds: List<String>, moduleId: String, enabled: Boolean): List<String> {
        val normalized = normalize(currentTabIds).toMutableList()
        val module = VetraDockModule.fromId(moduleId) ?: return normalized
        if (enabled) {
            if (module.id !in normalized) {
                val settingsIndex = normalized.indexOf(VetraSecurityPreferences.DOCK_SETTINGS)
                if (settingsIndex >= 0) normalized.add(settingsIndex, module.id) else normalized.add(module.id)
            }
        } else if (!module.required) {
            normalized.remove(module.id)
        }
        return normalize(normalized)
    }

    fun moveModule(currentTabIds: List<String>, moduleId: String, delta: Int): List<String> {
        if (delta == 0) return normalize(currentTabIds)
        val normalized = normalize(currentTabIds).toMutableList()
        val index = normalized.indexOf(moduleId.trim().uppercase())
        if (index < 0) return normalized
        val targetIndex = (index + delta).coerceIn(0, normalized.lastIndex)
        if (targetIndex == index) return normalized
        val item = normalized.removeAt(index)
        normalized.add(targetIndex, item)
        return normalize(normalized)
    }

    fun orderedDisplayModules(activeTabIds: List<String>): List<VetraDockModule> {
        val active = normalize(activeTabIds).mapNotNull(VetraDockModule::fromId)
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

    VetraSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.m5_t4_dock_sheet_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.m5_t4_dock_sheet_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.m5_t4_dock_preview_label, draftTabs.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                draftTabs.mapNotNull(VetraDockModule::fromId).forEach { module ->
                    AssistChip(onClick = {}, label = { Text(stringResource(module.titleRes)) }, leadingIcon = { Icon(module.icon(), null, modifier = Modifier.size(16.dp)) })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                orderedModules.forEachIndexed { idx, module ->
                    val enabledIndex = draftTabs.indexOf(module.id)
                    val isEnabled = enabledIndex >= 0
                    VetraSegmentedCard(index = idx, count = orderedModules.size) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VetraIconBadge(icon = module.icon())
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(stringResource(module.titleRes), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (module.required) {
                                        Text(stringResource(R.string.m5_t4_dock_required_badge), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(stringResource(module.descRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { draftTabs = DockCustomizationRules.resetToDefault() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.m5_t4_dock_reset_default))
                }
                Button(onClick = { onApplyTabIds(DockCustomizationRules.normalize(draftTabs)); onDismiss() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.m5_t4_dock_save))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
