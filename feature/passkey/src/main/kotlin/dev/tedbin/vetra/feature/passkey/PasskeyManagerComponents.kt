package dev.tedbin.vetra.feature.passkey

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraSpacing
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.PasskeyMatch
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.DateFormat
import java.util.Date

internal const val MAX_CXF_IMPORT_BYTES = 16 * 1024 * 1024

internal enum class PasskeyManagerTab { VAULT_PASSKEYS, HARDWARE_KEYS }

@Composable
internal fun PasskeyTabRow(
    activeTab: PasskeyManagerTab,
    onSelectTab: (PasskeyManagerTab) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = activeTab == PasskeyManagerTab.VAULT_PASSKEYS,
            onClick = { onSelectTab(PasskeyManagerTab.VAULT_PASSKEYS) },
            label = { Text(stringResource(R.string.passkey_tab_vault)) },
            modifier = Modifier.heightIn(min = 48.dp),
        )
        FilterChip(
            selected = activeTab == PasskeyManagerTab.HARDWARE_KEYS,
            onClick = { onSelectTab(PasskeyManagerTab.HARDWARE_KEYS) },
            label = { Text(stringResource(R.string.passkey_tab_hardware)) },
            modifier = Modifier.heightIn(min = 48.dp),
        )
    }
}

@Composable
internal fun PasskeyCxfSummaryCard(
    passkeyCount: Int,
    isBusy: Boolean,
    onOpenCxfDialog: () -> Unit,
) {
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        contentPadding = PaddingValues(horizontal = VetraSpacing.CardPaddingHorizontal, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VetraStatusPill(text = stringResource(R.string.passkey_manager_count, passkeyCount))
            FilledTonalButton(
                enabled = !isBusy,
                onClick = onOpenCxfDialog,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.passkey_cxf_button)) }
        }
    }
}

@Composable
internal fun PasskeyEmptyStateCard(
    searchQuery: String,
) {
    VetraConnectedCard(
        position = ConnectedCardPosition.Single,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VetraEmptyIllustration(
                kind = if (searchQuery.isNotBlank()) VetraEmptyIllustrationKind.NO_SEARCH_RESULTS else VetraEmptyIllustrationKind.EMPTY_VAULT,
                size = 84.dp,
            )
            Text(
                text = if (searchQuery.isNotBlank()) {
                    stringResource(R.string.passkey_search_empty, searchQuery.trim())
                } else {
                    stringResource(R.string.passkey_manager_empty)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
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
 * Monica Pass `PasskeyListItem` anatomy: `Surface(RoundedCornerShape(16.dp), surfaceContainerLow)`,
 * `16.dp` padding, `40.dp` unboxed icon + `12.dp` spacer + `titleMedium` Bold `displayTitle`
 * + `bodySmall` `rpName` + trailing `Delete` / `ArrowForward`, clickable whole row.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun VaultPasskeyCard(
    item: PasskeyMatch,
    index: Int = 0,
    totalCount: Int = 1,
    isReadOnly: Boolean,
    isBusy: Boolean,
    onOpenEntry: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val displayTitle = item.entryTitle.ifBlank { item.rpId }
    val userLabel = item.userName.ifBlank { item.userDisplayName }
    val subtitle = if (userLabel.isNotBlank()) "${item.rpId} · $userLabel" else item.rpId

    Surface(
        onClick = onOpenEntry,
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = VetraIcons.Key,
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(40.dp),
            )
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
                VetraForceLtr {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.createdAtEpochSec > 0L) {
                    val formatted = remember(item.createdAtEpochSec) {
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(item.createdAtEpochSec * 1000L))
                    }
                    Text(
                        text = stringResource(R.string.passkey_manager_created, formatted),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!isReadOnly) {
                IconButton(
                    enabled = !isBusy,
                    onClick = onRequestDelete,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = VetraActionIcons.Delete,
                        contentDescription = stringResource(R.string.passkey_manager_delete),
                        tint = scheme.error,
                        modifier = Modifier.size(VetraIconSize.Action),
                    )
                }
            }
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
