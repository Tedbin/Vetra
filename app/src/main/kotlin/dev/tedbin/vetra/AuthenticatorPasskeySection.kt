package dev.tedbin.vetra

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraBottomDockClearance
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraDialog
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustration
import dev.tedbin.vetra.core.designsystem.VetraEmptyIllustrationKind
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.rememberVetraHaptics
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.PasskeyMatch
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLDecoder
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
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues? = null,
    headerContent: (LazyListScope.() -> Unit)? = null,
) {
    val haptics = rememberVetraHaptics()
    val bottomClearance = LocalVetraBottomDockClearance.current
    val resolvedPadding = contentPadding ?: PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = 8.dp,
        bottom = bottomClearance + 16.dp,
    )
    var pendingDelete by remember { mutableStateOf<PasskeyMatch?>(null) }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = resolvedPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        headerContent?.invoke(this)
        if (passkeys.isEmpty()) {
            item(key = "passkeys_empty") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = monicaTotpCardBorder(),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VetraEmptyIllustration(kind = VetraEmptyIllustrationKind.EMPTY_AUTHENTICATOR)
                        Text(
                            text = stringResource(R.string.authenticator_passkey_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.authenticator_passkey_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = {
                                haptics.confirm()
                                onOpenCredentialProviderSettings()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.authenticator_passkey_open_settings))
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                passkeys,
                key = { _, item -> "${item.entryUuid}:${item.credentialIdB64Url}" },
            ) { _, item ->
                // Monica Pass PasskeyListItem: Surface(16.dp, surfaceContainerLow), 16.dp padding,
                // 40.dp icon + 12.dp spacer + titleMedium Bold + bodySmall + trailing Delete / ArrowForward
                Surface(
                    onClick = { onOpenEntry(item.entryUuid) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VetraEntryAvatar(
                            title = item.entryTitle.ifBlank { item.rpId },
                            urls = listOf("https://${item.rpId}"),
                            fallbackIcon = VetraIcons.Key,
                            size = 40.dp,
                            cornerRadius = VetraAvatarTokens.ListRowCornerRadius,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.entryTitle.ifBlank { item.rpId },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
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
                                    text = stringResource(R.string.authenticator_passkey_created, formatted),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!isReadOnly) {
                            IconButton(
                                enabled = !isBusy,
                                onClick = {
                                    haptics.segmentTick()
                                    pendingDelete = item
                                },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraActionIcons.Delete,
                                    contentDescription = stringResource(R.string.authenticator_passkey_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Icon(
                            imageVector = VetraIcons.Forward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        VetraDialog(
            onDismissRequest = { if (!isBusy) pendingDelete = null },
            title = stringResource(R.string.authenticator_passkey_delete_title),
            icon = VetraActionIcons.Delete,
            isDestructive = true,
            confirmButton = {
                Button(
                    enabled = !isBusy,
                    onClick = {
                        onDeletePasskey(target)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = stringResource(R.string.authenticator_passkey_delete))
                }
            },
            dismissButton = {
                TextButton(enabled = !isBusy, onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.biometric_prompt_cancel))
                }
            },
        ) {
            Text(
                text = stringResource(
                    R.string.authenticator_passkey_delete_body,
                    target.rpId,
                    target.userName.ifBlank { target.entryTitle },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
internal fun AuthenticatorSegmentSelector(
    activeSegment: Int,
    otpCount: Int,
    passkeyCount: Int,
    onSelectSegment: (Int) -> Unit,
) {
    val haptics = rememberVetraHaptics()
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = activeSegment == 0,
            onClick = {
                haptics.tabSwitch()
                onSelectSegment(0)
            },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        ) {
            Text(stringResource(R.string.authenticator_segment_otp, otpCount))
        }
        SegmentedButton(
            selected = activeSegment == 1,
            onClick = {
                haptics.tabSwitch()
                onSelectSegment(1)
            },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        ) {
            Text(stringResource(R.string.authenticator_segment_passkeys, passkeyCount))
        }
    }
}
