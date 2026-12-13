package dev.tedbin.vetra

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.net.URLDecoder
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraIconBadge
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraSegmentedCard
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.model.PasskeyMatch
import java.text.DateFormat
import java.util.Date

@Composable
internal fun AuthenticatorPasskeySection(
    passkeys: List<PasskeyMatch>,
    isReadOnly: Boolean,
    isBusy: Boolean,
    onOpenEntry: (String) -> Unit,
    onDeletePasskey: (PasskeyMatch) -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingDelete by remember { mutableStateOf<PasskeyMatch?>(null) }

    if (passkeys.isEmpty()) {
        VetraEmptyStateCard(
            icon = VetraIcons.Key,
            title = stringResource(R.string.authenticator_passkey_empty_title),
            subtitle = stringResource(R.string.authenticator_passkey_empty_desc),
            actionLabel = stringResource(R.string.authenticator_passkey_open_settings),
            onActionClick = onOpenCredentialProviderSettings,
            modifier = modifier,
        )
    } else {
        LazyColumn(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            itemsIndexed(
                passkeys,
                key = { _, item -> "${item.entryUuid}:${item.credentialIdB64Url}" },
            ) { idx, item ->
                VetraSegmentedCard(
                    index = idx,
                    count = passkeys.size,
                    onClick = { onOpenEntry(item.entryUuid) },
                    contentPadding = 14.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VetraIconBadge(
                            icon = VetraIcons.Key,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = item.entryTitle.ifBlank { item.rpId },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${item.rpId} · ${item.userName.ifBlank { item.userDisplayName }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.createdAtEpochSec > 0L) {
                                val formatted = remember(item.createdAtEpochSec) {
                                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                        .format(Date(item.createdAtEpochSec * 1000L))
                                }
                                Text(
                                    text = stringResource(R.string.authenticator_passkey_created, formatted),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!isReadOnly) {
                            FilledTonalIconButton(
                                enabled = !isBusy,
                                onClick = { pendingDelete = item },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                            ) {
                                Icon(
                                    imageVector = VetraActionIcons.Delete,
                                    contentDescription = stringResource(R.string.authenticator_passkey_delete),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.navigationBarsPadding().height(104.dp)) }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isBusy) pendingDelete = null },
            title = { Text(stringResource(R.string.authenticator_passkey_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.authenticator_passkey_delete_body,
                        target.rpId,
                        target.userName.ifBlank { target.entryTitle },
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        onDeletePasskey(target)
                        pendingDelete = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.authenticator_passkey_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = !isBusy, onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.biometric_prompt_cancel))
                }
            },
        )
    }
}

internal suspend fun importOtpUriIntoVault(
    context: Context,
    controller: VetraVaultController,
    handle: VaultHandle,
    chars: CharArray,
    persistMutation: suspend () -> Unit,
): Result<Int> {
    var start = 0
    var end = chars.size
    while (start < end && chars[start].isWhitespace()) start++
    while (end > start && chars[end - 1].isWhitespace()) end--
    val trimmed = chars.copyOfRange(start, end)
    chars.fill('\u0000')
    try {
        return when {
            startsWithIgnoreCase(trimmed, "otpauth-migration://") -> runCatching {
                val uriBytes = trimmed.toZeroizableUtf8Bytes()
                val parsed = try {
                    withContext(Dispatchers.IO) {
                        controller.vaultEngine.parseOtpauthMigrationUri(uriBytes)
                    }
                } finally {
                    uriBytes.fill(0)
                }
                try {
                    val rootGroup = withContext(Dispatchers.IO) {
                        handle.listGroups().firstOrNull { !it.isRecycleBin }?.uuid.orEmpty()
                    }
                    withContext(Dispatchers.IO) {
                        parsed.forEach { acc ->
                            val title = acc.issuer.ifBlank { acc.accountName }.ifBlank { "Imported TOTP" }
                            handle.createEntry(
                                EntryDraft(
                                    groupUuid = rootGroup,
                                    kind = EntryKind.TotpOnly,
                                    title = title,
                                    username = acc.accountName,
                                    totpUriUtf8 = acc.otpauthUriUtf8,
                                ),
                            )
                        }
                    }
                    persistMutation()
                    parsed.size
                } finally {
                    parsed.forEach { it.otpauthUriUtf8.fill(0) }
                }
            }
            startsWithIgnoreCase(trimmed, "otpauth://") -> runCatching {
                val rootGroup = withContext(Dispatchers.IO) {
                    handle.listGroups().firstOrNull { !it.isRecycleBin }?.uuid.orEmpty()
                }
                val label = parseOtpLabelFromChars(trimmed)
                val totpBytes = trimmed.toZeroizableUtf8Bytes()
                withContext(Dispatchers.IO) {
                    try {
                        handle.createEntry(
                            EntryDraft(
                                groupUuid = rootGroup,
                                kind = EntryKind.TotpOnly,
                                title = label.first,
                                username = label.second,
                                totpUriUtf8 = totpBytes,
                            ),
                        )
                    } finally {
                        totpBytes.fill(0)
                    }
                }
                persistMutation()
                1
            }
            else -> Result.failure(IllegalArgumentException(context.getString(R.string.authenticator_unsupported_uri)))
        }
    } finally {
        trimmed.fill('\u0000')
    }
}

private fun startsWithIgnoreCase(chars: CharArray, prefix: String): Boolean {
    if (chars.size < prefix.length) return false
    for (i in prefix.indices) {
        if (chars[i].lowercaseChar() != prefix[i].lowercaseChar()) return false
    }
    return true
}

private fun parseOtpLabelFromChars(chars: CharArray): Pair<String, String> {
    // Only extract the non-secret path label before '?' (never touching query secret=...)
    var qIdx = chars.indexOf('?')
    if (qIdx < 0) qIdx = chars.size
    val header = String(chars, 0, qIdx)
    val withoutScheme = header.substringAfter("://", "")
    val rawLabel = withoutScheme.substringAfter('/', "")
    val decoded = runCatching { URLDecoder.decode(rawLabel, "UTF-8") }.getOrDefault(rawLabel)
    return if (':' in decoded) {
        val issuer = decoded.substringBefore(':').trim()
        val account = decoded.substringAfter(':').trim()
        issuer.ifBlank { account.ifBlank { "TOTP" } } to account
    } else {
        decoded.ifBlank { "TOTP" } to ""
    }
}

@Composable
internal fun AuthenticatorHeaderAndSegments(
    activeSegment: Int,
    otpCount: Int,
    passkeyCount: Int,
    onSelectSegment: (Int) -> Unit,
    onOpenSteamGuard: () -> Unit,
    onOpenCredentialProviderSettings: () -> Unit,
    onOpenQrScanner: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.authenticator_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            val totalBadge = if (activeSegment == 0) otpCount else passkeyCount
            if (totalBadge > 0) {
                VetraStatusPill(text = "$totalBadge")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (activeSegment == 0) {
                FilledTonalIconButton(onClick = onOpenQrScanner) {
                    Icon(
                        imageVector = VetraIcons.QrCode,
                        contentDescription = stringResource(R.string.authenticator_import_qr),
                        modifier = Modifier.size(20.dp),
                    )
                }
                FilledTonalIconButton(onClick = onOpenSteamGuard) {
                    Icon(
                        imageVector = VetraIcons.Key,
                        contentDescription = stringResource(R.string.authenticator_open_steam_guard),
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                FilledTonalIconButton(onClick = onOpenCredentialProviderSettings) {
                    Icon(
                        imageVector = VetraActionIcons.Tune,
                        contentDescription = stringResource(R.string.authenticator_passkey_open_settings),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = activeSegment == 0,
            onClick = { onSelectSegment(0) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        ) {
            Text(stringResource(R.string.authenticator_segment_otp, otpCount))
        }
        SegmentedButton(
            selected = activeSegment == 1,
            onClick = { onSelectSegment(1) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        ) {
            Text(stringResource(R.string.authenticator_segment_passkeys, passkeyCount))
        }
    }
}
