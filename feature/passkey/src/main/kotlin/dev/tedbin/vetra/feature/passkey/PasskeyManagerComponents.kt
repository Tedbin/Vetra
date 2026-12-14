package dev.tedbin.vetra.feature.passkey

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSecurePasswordField
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.PasskeyMatch
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.DateFormat
import java.util.Date

internal const val MAX_CXF_IMPORT_BYTES = 16 * 1024 * 1024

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
internal fun VaultPasskeyCard(
    item: PasskeyMatch,
    index: Int = 0,
    totalCount: Int = 1,
    isReadOnly: Boolean,
    isBusy: Boolean,
    onOpenEntry: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    VetraConnectedCard(
        index = index,
        count = totalCount,
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VetraEntryAvatar(
                    title = item.entryTitle.ifBlank { item.rpId },
                    urls = listOf("https://${item.rpId}"),
                    fallbackIcon = VetraIcons.Key,
                    size = 42.dp,
                    cornerRadius = 12.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.entryTitle.ifBlank { item.rpId },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    VetraForceLtr {
                        Text(
                            text = "${item.rpId} · ${item.userName.ifBlank { item.userDisplayName }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            VetraStatusPill(text = stringResource(R.string.passkey_badge_vault))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onOpenEntry,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.passkey_manager_open_entry))
                }
                if (!isReadOnly) {
                    TextButton(
                        enabled = !isBusy,
                        onClick = onRequestDelete,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.passkey_manager_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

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
