package dev.tedbin.vetra.feature.passkey

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.model.PasskeyMatch
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal const val MAX_CXF_IMPORT_BYTES = 16 * 1024 * 1024

internal enum class PasskeyManagerTab { VAULT_PASSKEYS, HARDWARE_KEYS }

@Composable
internal fun ColumnScope.PasskeyTopBarOverflowMenuContent(
    activeTab: PasskeyManagerTab,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSelectTab: (PasskeyManagerTab) -> Unit,
    onOpenCxfDialog: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.passkey_tab_vault), maxLines = 1) },
        leadingIcon = { Icon(VetraIcons.Key, contentDescription = null) },
        trailingIcon = {
            if (activeTab == PasskeyManagerTab.VAULT_PASSKEYS) {
                Icon(VetraActionIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        },
        onClick = { onDismiss(); onSelectTab(PasskeyManagerTab.VAULT_PASSKEYS) },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.passkey_tab_hardware), maxLines = 1) },
        leadingIcon = { Icon(VetraIcons.Security, contentDescription = null) },
        trailingIcon = {
            if (activeTab == PasskeyManagerTab.HARDWARE_KEYS) {
                Icon(VetraActionIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        },
        onClick = { onDismiss(); onSelectTab(PasskeyManagerTab.HARDWARE_KEYS) },
    )
    HorizontalDivider()
    DropdownMenuItem(
        text = { Text(stringResource(R.string.passkey_menu_cxf_exchange), maxLines = 1) },
        leadingIcon = { Icon(VetraActionIcons.Sync, contentDescription = null) },
        enabled = !isBusy,
        onClick = { onDismiss(); onOpenCxfDialog() },
    )
}

/**
 * Monica Pass `PasskeyListScreen` frameless centered empty state:
 * `64.dp` Key icon (`onSurfaceVariant`), `bodyLarge` title, `bodySmall` (`0.7f` alpha) subtitle.
 */
@Composable
internal fun PasskeyEmptyState(
    searchQuery: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = VetraIcons.Key,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (searchQuery.isNotBlank()) {
                    stringResource(R.string.passkey_search_empty, searchQuery.trim())
                } else {
                    stringResource(R.string.passkey_manager_empty)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (searchQuery.isBlank()) {
                Text(
                    text = stringResource(R.string.passkey_empty_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun CxfExchangeDialog(
    passphraseState: TextFieldState,
    isReadOnly: Boolean,
    isBusy: Boolean,
    isScreenRecordingActive: Boolean,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.passkey_cxf_dialog_title),
        confirmButton = {
            TextButton(enabled = !isBusy, onClick = onExportClick) {
                Text(stringResource(R.string.passkey_cxf_export_action))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isReadOnly) {
                    TextButton(enabled = !isBusy, onClick = onImportClick) {
                        Text(stringResource(R.string.passkey_cxf_import_action))
                    }
                }
                TextButton(enabled = !isBusy, onClick = onDismiss) {
                    Text(stringResource(R.string.passkey_manager_cancel))
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.passkey_cxf_dialog_desc), style = MaterialTheme.typography.bodySmall)
            VetraSecurePasswordField(
                state = passphraseState,
                label = stringResource(R.string.passkey_cxf_passphrase_label),
                isScreenRecordingActive = isScreenRecordingActive,
                imeAction = ImeAction.Done,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun PasskeyDeleteDialog(
    target: PasskeyMatch,
    isBusy: Boolean,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    VetraDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = stringResource(R.string.passkey_manager_delete_title),
        icon = VetraActionIcons.Delete,
        isDestructive = true,
        confirmButton = {
            Button(
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = onConfirmDelete,
            ) {
                Text(stringResource(R.string.passkey_manager_confirm_delete))
            }
        },
        dismissButton = {
            TextButton(enabled = !isBusy, onClick = onDismiss) {
                Text(stringResource(R.string.passkey_manager_cancel))
            }
        },
    ) {
        Text(
            stringResource(
                R.string.passkey_manager_delete_body,
                target.rpId,
                target.userName.ifBlank { target.entryTitle },
            ),
        )
    }
}

/**
 * Monica Pass `PasskeyListItem` anatomy: `16.dp` rounded frosted card, `16.dp` padding,
 * `40.dp` leading icon/monogram + `12.dp` spacer + `titleMedium` Bold title + `bodySmall`
 * subtitle + trailing `ArrowForward` only (delete action lives in `PasskeyDetailScreen`).
 */
@Composable
internal fun VaultPasskeyCard(
    item: PasskeyMatch,
    onOpenEntry: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val displayTitle = item.entryTitle.ifBlank { item.rpId }
    val userLabel = item.userName.ifBlank { item.userDisplayName }
    val subtitle = when {
        userLabel.isNotBlank() && item.rpId.isNotBlank() && item.rpId != displayTitle -> "$userLabel · ${item.rpId}"
        userLabel.isNotBlank() -> userLabel
        else -> item.rpId
    }
    val initial = displayTitle.trim().firstOrNull()?.uppercaseChar()?.toString()

    MonicaItemCard(
        shape = RoundedCornerShape(16.dp),
        onClick = onOpenEntry,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (initial != null) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                } else {
                    Icon(
                        imageVector = VetraIcons.Key,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    VetraForceLtr {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = VetraIcons.Forward,
                contentDescription = stringResource(R.string.passkey_detail_title),
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(VetraIconSize.Action),
            )
        }
    }
}

internal fun passkeySelectionKey(item: PasskeyMatch): String =
    "${item.entryUuid}:${item.credentialIdB64Url}"

internal fun Context.findHostActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

internal fun readBoundedCxfBytes(stream: InputStream, maxBytes: Int = MAX_CXF_IMPORT_BYTES): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0
    while (true) {
        val n = stream.read(buf)
        if (n <= 0) break
        total += n
        require(total <= maxBytes) { "CXF file exceeds ${maxBytes / (1024 * 1024)} MiB size limit" }
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
