package dev.tedbin.vetra.feature.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.EntryDetail
import dev.tedbin.vetra.core.model.GroupSummary
import dev.tedbin.vetra.core.model.HistoryEntryDetail
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryDetailTopBar(
    title: String,
    showActions: Boolean,
    isFavorite: Boolean,
    isInRecycleBin: Boolean,
    canMoveGroup: Boolean,
    isBusy: Boolean,
    onBackClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEditClick: () -> Unit,
    onMoveGroupClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var overflowExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        navigationIcon = {
            IconButton(onClick = onBackClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                Icon(VetraIcons.Back, contentDescription = stringResource(R.string.detail_back))
            }
        },
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            if (showActions) {
                IconButton(enabled = !isBusy, onClick = onToggleFavorite, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(
                        imageVector = if (isFavorite) VetraIcons.FavoriteSelected else VetraIcons.FavoriteUnselected,
                        contentDescription = stringResource(R.string.detail_toggle_favorite),
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(enabled = !isBusy, onClick = onEditClick, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(
                        imageVector = VetraActionIcons.Edit,
                        contentDescription = stringResource(R.string.detail_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Box {
                    IconButton(enabled = !isBusy, onClick = { overflowExpanded = true }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                        Icon(
                            imageVector = VetraActionIcons.MoreVert,
                            contentDescription = stringResource(R.string.detail_more_actions),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    DropdownMenu(expanded = overflowExpanded, onDismissRequest = { overflowExpanded = false }) {
                        if (canMoveGroup && !isInRecycleBin) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.detail_move_group)) },
                                leadingIcon = { Icon(VetraExtraIcons.MoveFolder, contentDescription = null, modifier = Modifier.size(20.dp)) },
                                onClick = { overflowExpanded = false; onMoveGroupClick() },
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(if (isInRecycleBin) R.string.detail_delete_forever else R.string.detail_delete),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            leadingIcon = {
                                Icon(VetraActionIcons.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                            },
                            onClick = { overflowExpanded = false; onDeleteClick() },
                        )
                    }
                }
            }
        },
    )
}

/**
 * Thumb-reachable bottom action bar for EntryDetailScreen (§2.4): surfaces primary copy and
 * edit actions at the bottom edge while respecting `navigationBarsPadding()` and the
 * borderless-by-default chrome policy.
 */
@Composable
internal fun EntryDetailBottomActionBar(
    enabled: Boolean,
    primaryCopyLabel: String?,
    onPrimaryCopyClick: (() -> Unit)?,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = VetraM3eTokens.chromeBorderStroke(),
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (primaryCopyLabel != null && onPrimaryCopyClick != null) {
                FilledTonalButton(
                    enabled = enabled,
                    onClick = onPrimaryCopyClick,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Icon(VetraIcons.Copy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = primaryCopyLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            Button(
                enabled = enabled,
                onClick = onEditClick,
                shape = RoundedCornerShape(16.dp),
                modifier = if (primaryCopyLabel != null && onPrimaryCopyClick != null) {
                    Modifier.heightIn(min = 48.dp)
                } else {
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                },
            ) {
                Icon(VetraActionIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.detail_edit),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
internal fun EntryDetailTotpCard(
    otp: OtpCodeSnapshot,
    nextOtp: OtpCodeSnapshot?,
    isScreenRecordingActive: Boolean,
    onShowTotpQr: () -> Unit,
    onCopyTotp: (String) -> Unit,
) {
    val expiringSoon = otp.remainingSec in 1..5
    val formattedCode = remember(otp.code) { formatOtpCode(otp.code) }
    val baseStyle = VetraSecretTypography.otpHero
    var resolvedFontSize by remember(formattedCode) { mutableStateOf(baseStyle.fontSize) }

    VetraConnectedCardGroup(title = stringResource(R.string.detail_section_totp)) {
        VetraConnectedCard(index = 0, count = 1) {
            Column(
                modifier = Modifier.fillMaxWidth().clickable(enabled = !isScreenRecordingActive) { onCopyTotp(otp.code) },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                        if (isScreenRecordingActive) {
                            VetraMaskedSecretBox(maskText = "••••••")
                        } else {
                            VetraForceLtr {
                                Text(
                                    text = formattedCode,
                                    style = baseStyle.copy(fontSize = resolvedFontSize),
                                    color = if (expiringSoon) LocalVetraExtendedColors.current.otpWarning else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                    onTextLayout = { layout ->
                                        if (layout.didOverflowWidth && resolvedFontSize > 18.sp) {
                                            resolvedFontSize = (resolvedFontSize.value - 2f).coerceAtLeast(18f).sp
                                        }
                                    },
                                )
                                if (expiringSoon && nextOtp != null) {
                                    Text(
                                        text = stringResource(R.string.vault_otp_next_preview, formatOtpCode(nextOtp.code)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                    if (!isScreenRecordingActive) {
                        IconButton(onClick = onShowTotpQr, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                            Icon(
                                imageVector = VetraIcons.QrCode,
                                contentDescription = stringResource(R.string.detail_totp_show_qr),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        IconButton(onClick = { onCopyTotp(otp.code) }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                            Icon(
                                imageVector = VetraIcons.Copy,
                                contentDescription = stringResource(R.string.detail_copy),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                VetraOtpLinearProgress(
                    remainingSeconds = otp.remainingSec,
                    periodSeconds = otp.periodSec,
                    height = 3.dp,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
        }
    }
}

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
        "KPEX_PASSKEY_RELYING_PARTY", "MonicaPasskeyRpId", "MonicaPasskeyRelyingParty",
        "Monica Passkey RP ID", "Monica Passkey Relying Party",
    ).orEmpty()
    val username = firstPlain(
        "KPEX_PASSKEY_USERNAME", "MonicaPasskeyUsername", "MonicaPasskeyUserName", "Monica Passkey Username",
    ).orEmpty().ifBlank { detail.username }
    val be = parsePasskeyBoolFlag(firstPlain("KPEX_PASSKEY_FLAG_BE", "MonicaPasskeyFlagBe", "Monica Passkey Flag BE"), default = true)
    val bs = parsePasskeyBoolFlag(firstPlain("KPEX_PASSKEY_FLAG_BS", "MonicaPasskeyFlagBs", "Monica Passkey Flag BS"), default = true)
    val supportsPrf = pkFields.any { f ->
        f.key.equals("KPEX_PASSKEY_HMAC", true) ||
            f.key.equals("KPEX_PASSKEY_PRF_SECRET", true) ||
            (f.key.equals("KPEX_PASSKEY_PRF_ENABLED", true) && parsePasskeyBoolFlag(f.plainValue, false))
    }
    val advanced = pkFields.filter { f -> f.key != "Passkey" && (f.isProtected || !f.plainValue.isNullOrBlank()) }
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
                TextButton(enabled = !isBusy, onClick = { onAddAttachment(detail.summary.uuid) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.detail_add_attachment))
                }
            }
        } else null,
    ) {
        if (detail.attachments.isEmpty()) {
            VetraConnectedCard(position = ConnectedCardPosition.Single) {
                Text(
                    text = stringResource(R.string.detail_attachments_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@VetraConnectedCardGroup
        }
        detail.attachments.forEachIndexed { index, att ->
            VetraConnectedCard(index = index, count = detail.attachments.size, onClick = { onPreviewAttachment(detail.summary.uuid, att.name) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(VetraExtraIcons.Attachment, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(text = att.name, style = MaterialTheme.typography.bodyMedium)
                        Text(text = formatByteSize(att.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!isReadOnly) {
                        IconButton(enabled = !isBusy, onClick = { onDeleteAttachment(att.name) }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                            Icon(VetraActionIcons.Delete, contentDescription = stringResource(R.string.detail_delete), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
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
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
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
