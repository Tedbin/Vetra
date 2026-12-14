package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.HistoryEntryDetail

internal fun isPasskeyUnderlyingFieldKey(key: String): Boolean {
    if (key.startsWith("KPEX_PASSKEY_") || key == "Passkey") return true
    val low = key.lowercase()
    return low.startsWith("monicapasskey") ||
        low.startsWith("monica_passkey") ||
        low.startsWith("monica.passkey") ||
        low.startsWith("monica passkey")
}

@Immutable
internal data class PasskeyDetailInfo(
    val rpId: String,
    val username: String,
    val createdAtEpochSec: Long,
    val backupEligible: Boolean,
    val backupState: Boolean,
    val supportsPrf: Boolean = false,
    val advancedFields: List<CustomFieldMeta>,
)

internal fun parsePasskeyBoolFlag(raw: String?, default: Boolean): Boolean = when (raw?.trim()?.lowercase()) {
    "0", "false" -> false
    "1", "true" -> true
    else -> default
}

internal fun extractPasskeyDetailInfo(detail: EntryDetail): PasskeyDetailInfo? {
    val pkFields = detail.customFields.filter { isPasskeyUnderlyingFieldKey(it.key) }
    if (!detail.summary.hasPasskey && pkFields.isEmpty()) return null
    fun firstPlain(vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
        pkFields.firstOrNull { it.key == k }?.plainValue?.trim()?.takeIf { it.isNotEmpty() }
    }
    val rpId = firstPlain(
        "KPEX_PASSKEY_RELYING_PARTY",
        "MonicaPasskeyRpId",
        "MonicaPasskeyRelyingParty",
        "Monica Passkey RP ID",
        "Monica Passkey Relying Party",
    ).orEmpty()
    val username = firstPlain(
        "KPEX_PASSKEY_USERNAME",
        "MonicaPasskeyUsername",
        "MonicaPasskeyUserName",
        "Monica Passkey Username",
    ).orEmpty().ifBlank { detail.username }
    val be = parsePasskeyBoolFlag(
        firstPlain("KPEX_PASSKEY_FLAG_BE", "MonicaPasskeyFlagBe", "Monica Passkey Flag BE"),
        default = true,
    )
    val bs = parsePasskeyBoolFlag(
        firstPlain("KPEX_PASSKEY_FLAG_BS", "MonicaPasskeyFlagBs", "Monica Passkey Flag BS"),
        default = true,
    )
    val supportsPrf = pkFields.any { f ->
        f.key.equals("KPEX_PASSKEY_HMAC", true) ||
            f.key.equals("KPEX_PASSKEY_PRF_SECRET", true) ||
            (f.key.equals("KPEX_PASSKEY_PRF_ENABLED", true) && parsePasskeyBoolFlag(f.plainValue, false))
    }
    val advanced = pkFields.filter { f ->
        f.key != "Passkey" && (f.isProtected || !f.plainValue.isNullOrBlank())
    }
    return PasskeyDetailInfo(
        rpId = rpId.ifBlank { detail.summary.title },
        username = username,
        createdAtEpochSec = detail.createdAtEpochSec,
        backupEligible = be,
        backupState = be && bs,
        supportsPrf = supportsPrf,
        advancedFields = advanced,
    )
}

/**
 * Filters custom fields for detail display using the entry-kind-specific reserved key set
 * (never hiding BankCard/IdentityDoc keys on Login entries), plus `VETRA_BLOCK_ORDER`,
 * underlying Passkey fields (rendered in [EntryDetailPasskeyInfoCard]), and special blocks.
 */
internal fun filterVisibleDetailCustomFields(
    detail: EntryDetail,
    excludedKeys: Set<String> = emptySet(),
): List<CustomFieldMeta> {
    val reservedKeys = reservedCustomFieldKeysFor(detail.summary.kind)
    return detail.customFields.filter { field ->
        field.key != BLOCK_ORDER_FIELD_KEY &&
            field.key !in reservedKeys &&
            field.key !in excludedKeys &&
            !isPasskeyUnderlyingFieldKey(field.key) &&
            (field.isProtected || !field.plainValue.isNullOrBlank())
    }
}

@Composable
internal fun EntryDetailCustomFieldsCard(
    detail: EntryDetail,
    revealedProtectedFields: Map<String, String>,
    isScreenRecordingActive: Boolean,
    excludedKeys: Set<String> = emptySet(),
    onEvent: (EntryDetailEvent) -> Unit,
    onCopyWithFeedback: (label: String, secret: String) -> Unit,
    onShowQr: (DetailQrPayload) -> Unit,
) {
    val passkeyInfo = remember(detail) { extractPasskeyDetailInfo(detail) }
    if (passkeyInfo != null) {
        EntryDetailPasskeyInfoCard(
            entryUuid = detail.summary.uuid,
            info = passkeyInfo,
            revealedProtectedFields = revealedProtectedFields,
            isScreenRecordingActive = isScreenRecordingActive,
            onToggleRevealProtectedField = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(it)) },
            onQuickCopyProtectedField = { key ->
                onEvent(EntryDetailEvent.QuickCopyProtectedField(key, onCopyWithFeedback))
            },
            onCopyWithFeedback = onCopyWithFeedback,
        )
    }

    val extraFields = remember(detail, excludedKeys) {
        filterVisibleDetailCustomFields(detail, excludedKeys)
    }
    if (extraFields.isEmpty()) return

    var expanded by remember(detail.summary.uuid) { mutableStateOf(true) }

    VetraConnectedCardGroup(
        title = "${stringResource(R.string.detail_section_custom_fields)} (${extraFields.size})",
        headerTrailing = {
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    imageVector = if (expanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                    contentDescription = stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand),
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    ) {
        if (!expanded) return@VetraConnectedCardGroup
        extraFields.forEachIndexed { index, field ->
            VetraConnectedCard(index = index, count = extraFields.size) {
                if (field.isProtected) {
                    val revealed = if (isScreenRecordingActive) null else revealedProtectedFields[field.key]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${field.key} · ${stringResource(R.string.detail_protected_badge)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            VetraForceLtr {
                                if (revealed != null) {
                                    SelectionContainer {
                                        Text(text = revealed, style = VetraSecretTypography.passwordMono)
                                    }
                                } else {
                                    Text(text = "••••••••••••", style = VetraSecretTypography.passwordMono)
                                }
                            }
                        }
                        FilledTonalIconButton(
                            enabled = !isScreenRecordingActive,
                            onClick = { onEvent(EntryDetailEvent.ToggleRevealProtectedField(field.key)) },
                        ) {
                            Icon(
                                imageVector = if (revealed != null) DetailVisibilityOffIcon else VetraActionIcons.Visibility,
                                contentDescription = stringResource(if (revealed == null) R.string.detail_reveal else R.string.detail_hide),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (!isScreenRecordingActive && revealed != null && revealed.isNotEmpty()) {
                            FilledTonalIconButton(
                                onClick = { onShowQr(DetailQrPayload(field.key, revealed)) },
                            ) {
                                Icon(VetraIcons.QrCode, contentDescription = stringResource(R.string.detail_show_qr), modifier = Modifier.size(18.dp))
                            }
                        }
                        FilledTonalIconButton(
                            onClick = {
                                if (revealed != null) {
                                    onCopyWithFeedback(field.key, revealed)
                                } else {
                                    onEvent(EntryDetailEvent.QuickCopyProtectedField(field.key, onCopyWithFeedback))
                                }
                            },
                        ) {
                            Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy_field, field.key), modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    val plain = field.plainValue.orEmpty()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = field.key,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SelectionContainer {
                                Text(text = plain, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (!isScreenRecordingActive && plain.isNotBlank()) {
                            FilledTonalIconButton(
                                onClick = { onShowQr(DetailQrPayload(field.key, plain)) },
                            ) {
                                Icon(VetraIcons.QrCode, contentDescription = stringResource(R.string.detail_show_qr), modifier = Modifier.size(18.dp))
                            }
                        }
                        FilledTonalIconButton(
                            onClick = { onCopyWithFeedback(field.key, plain) },
                        ) {
                            Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy_field, field.key), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryDetailAttachmentsCard(
    detail: EntryDetail,
    isBusy: Boolean,
    isReadOnly: Boolean,
    onAddAttachment: (entryUuid: String) -> Unit,
    onPreviewAttachment: (entryUuid: String, attachmentName: String) -> Unit,
    onDeleteAttachment: (String) -> Unit,
) {
    if (detail.attachments.isEmpty() && isReadOnly) return
    VetraConnectedCardGroup(
        title = "${stringResource(R.string.detail_section_attachments)} (${detail.attachments.size})",
        headerTrailing = if (!isReadOnly) {
            {
                TextButton(enabled = !isBusy, onClick = { onAddAttachment(detail.summary.uuid) }) {
                    Text(stringResource(R.string.detail_add_attachment))
                }
            }
        } else null,
    ) {
        if (detail.attachments.isEmpty()) return@VetraConnectedCardGroup
        detail.attachments.forEachIndexed { index, att ->
            VetraConnectedCard(
                index = index,
                count = detail.attachments.size,
                onClick = { onPreviewAttachment(detail.summary.uuid, att.name) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(VetraExtraIcons.Attachment, contentDescription = null, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(text = att.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = formatByteSize(att.sizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!isReadOnly) {
                        FilledTonalIconButton(enabled = !isBusy, onClick = { onDeleteAttachment(att.name) }) {
                            Icon(VetraActionIcons.Delete, contentDescription = stringResource(R.string.detail_delete), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryDetailHistorySection(
    detail: EntryDetail,
    isBusy: Boolean,
    isReadOnly: Boolean,
    onPreviewHistory: (Long) -> Unit,
    onRestoreHistory: (Long) -> Unit,
) {
    if (detail.historyTimestampsEpochSec.isEmpty()) return
    var expanded by remember(detail.summary.uuid) { mutableStateOf(false) }
    VetraConnectedCardGroup(
        title = "${stringResource(R.string.detail_section_history)} (${detail.historyTimestampsEpochSec.size})",
        headerTrailing = {
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    imageVector = if (expanded) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                    contentDescription = stringResource(if (expanded) R.string.detail_collapse else R.string.detail_expand),
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    ) {
        if (!expanded) return@VetraConnectedCardGroup
        detail.historyTimestampsEpochSec.forEachIndexed { index, ts ->
            VetraConnectedCard(index = index, count = detail.historyTimestampsEpochSec.size) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = formatEpochTimestamp(ts), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(enabled = !isBusy, onClick = { onPreviewHistory(ts) }) {
                            Text(stringResource(R.string.detail_preview_diff))
                        }
                        if (!isReadOnly) {
                            TextButton(enabled = !isBusy, onClick = { onRestoreHistory(ts) }) {
                                Text(stringResource(R.string.detail_restore_version))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryDetailDialogs(
    previewingHistory: HistoryEntryDetail?,
    showMoveGroupDialog: Boolean,
    showPermanentDeleteDialog: Boolean,
    entryTitle: String,
    pendingDeleteAttachmentName: String?,
    groups: List<GroupSummary>,
    isReadOnly: Boolean,
    onDismissHistory: () -> Unit,
    onRestoreHistory: (Long) -> Unit,
    onMoveToGroup: (String) -> Unit,
    onDismissMoveGroup: () -> Unit,
    onConfirmPermanentDelete: () -> Unit,
    onDismissPermanentDelete: () -> Unit,
    onConfirmDeleteAttachment: (String) -> Unit,
    onDismissDeleteAttachment: () -> Unit,
) {
    previewingHistory?.let { hist ->
        VetraDialog(
            onDismissRequest = onDismissHistory,
            title = formatEpochTimestamp(hist.timestampEpochSec),
            icon = VetraExtraIcons.History,
            confirmButton = {
                if (!isReadOnly) {
                    Button(onClick = { onRestoreHistory(hist.timestampEpochSec); onDismissHistory() }) {
                        Text(stringResource(R.string.detail_restore_version))
                    }
                }
            },
            dismissButton = { TextButton(onClick = onDismissHistory) { Text(stringResource(R.string.edit_cancel)) } },
        ) {
            Text(stringResource(R.string.history_title_field, hist.title), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.history_username_field, hist.username), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.history_urls_field, hist.urls.joinToString()), style = MaterialTheme.typography.bodySmall)
            if (hist.notes.isNotBlank()) {
                Text(stringResource(R.string.history_notes_field, hist.notes.take(180)), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.history_has_password_field, hist.hasPassword.toString()), style = MaterialTheme.typography.labelSmall)
        }
    }
    if (showMoveGroupDialog) {
        VetraDialog(
            onDismissRequest = onDismissMoveGroup,
            title = stringResource(R.string.detail_move_group),
            icon = VetraExtraIcons.MoveFolder,
            confirmButton = { TextButton(onClick = onDismissMoveGroup) { Text(stringResource(R.string.edit_cancel)) } },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                groups.filter { !it.isRecycleBin }.forEach { group ->
                    OutlinedButton(
                        onClick = { onMoveToGroup(group.uuid); onDismissMoveGroup() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(group.name) }
                }
            }
        }
    }
    if (showPermanentDeleteDialog) {
        PermanentDeleteEntryDialog(
            entryTitle = entryTitle,
            onConfirm = { onDismissPermanentDelete(); onConfirmPermanentDelete() },
            onDismiss = onDismissPermanentDelete,
        )
    }
    pendingDeleteAttachmentName?.let { attName ->
        DeleteAttachmentDialog(
            attachmentName = attName,
            onConfirm = { onDismissDeleteAttachment(); onConfirmDeleteAttachment(attName) },
            onDismiss = onDismissDeleteAttachment,
        )
    }
}
