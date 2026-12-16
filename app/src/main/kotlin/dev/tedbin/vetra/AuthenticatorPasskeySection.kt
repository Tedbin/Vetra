package dev.tedbin.vetra

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.VetraAvatarTokens
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.VetraStatusPill
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.passkey.PasskeyManagerScreen
import dev.tedbin.vetra.feature.steam.R as SteamR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLDecoder

/**
 * Top-level Authenticator tab hosting both TOTP/Steam codes and Passkeys via Monica's
 * floating `GlassSmallFab` switcher + `AnimatedContent` (zero top segmented bar).
 */
@Composable
internal fun AuthenticatorTabScreen(
    controller: VetraVaultController,
    handle: VaultHandle,
    glassState: VetraGlassState,
    showPasskeys: Boolean = false,
    unifiedProgressBar: Boolean = true,
    twoColumn: Boolean = false,
    onToggleTwoColumn: (Boolean) -> Unit = {},
    liveNotificationEnabled: Boolean = false,
    onLiveNotificationEnabledChanged: (Boolean) -> Unit = {},
    externalQrTriggerNonce: Int = 0,
    onConsumeQrTrigger: () -> Unit = {},
    isScreenRecordingActive: Boolean,
    persistMutation: suspend () -> Unit,
    onCopyCode: (label: String, code: String) -> Unit,
    onOpenSteamGuard: () -> Unit,
    onOpenEntry: (String) -> Unit,
    onBeforeLaunchExternalPicker: () -> Unit = {},
    onExternalPickerLaunchFailed: () -> Unit = {},
    onPasskeyDetailVisibilityChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = isVetraReducedMotionEnabled

    AnimatedContent(
        targetState = showPasskeys,
        transitionSpec = {
            val dur = if (reducedMotion) 0 else VetraMotionTokens.TAB_CROSSFADE_MS
            fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
        },
        label = "authenticator_passkey_switch",
    ) { inPasskeyMode ->
        if (inPasskeyMode) {
            val hwBridge = remember(context) { HardwareKeyManagementBridge(context.applicationContext) }
            val hwState by hwBridge.state.collectAsState()
            PasskeyManagerScreen(
                handle = handle,
                persistMutation = persistMutation,
                onOpenEntry = onOpenEntry,
                onBackClick = {},
                hardwareKeyState = hwState,
                onScanHardwareKey = { transport -> scope.launch { hwBridge.scanHardwareKey(transport) } },
                onSetHardwarePin = { pinChars -> scope.launch { hwBridge.setPin(pinChars) } },
                onChangeHardwarePin = { cur, next -> scope.launch { hwBridge.changePin(cur, next) } },
                onRefreshResidentCredentials = { scope.launch { hwBridge.refreshResidentCredentials() } },
                onNfcTagDiscovered = { isoDep -> scope.launch { hwBridge.scanNfcTag(isoDep) } },
                onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
                onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
                isScreenRecordingActive = isScreenRecordingActive,
                showBackButton = false,
                onDetailVisibilityChanged = onPasskeyDetailVisibilityChanged,
            )
        } else {
            AuthenticatorTotpPane(
                controller = controller,
                handle = handle,
                glassState = glassState,
                unifiedProgressBar = unifiedProgressBar,
                twoColumn = twoColumn,
                onToggleTwoColumn = onToggleTwoColumn,
                liveNotificationEnabled = liveNotificationEnabled,
                onLiveNotificationEnabledChanged = onLiveNotificationEnabledChanged,
                externalQrTriggerNonce = externalQrTriggerNonce,
                onConsumeQrTrigger = onConsumeQrTrigger,
                isScreenRecordingActive = isScreenRecordingActive,
                persistMutation = persistMutation,
                onCopyCode = onCopyCode,
                onOpenSteamGuard = onOpenSteamGuard,
                onOpenEntry = onOpenEntry,
                onBeforeLaunchExternalPicker = onBeforeLaunchExternalPicker,
                onExternalPickerLaunchFailed = onExternalPickerLaunchFailed,
            )
        }
    }
}

/**
 * Clean Monica 2FA card for standard 30s tokens when the top unified wavy progress bar is active:
 * hides the redundant per-card progress bar so each card matches `02-2fapage.png` 1:1.
 */
@Composable
internal fun AuthenticatorCleanTotpCard(
    entry: EntrySummary,
    snapshot: OtpCodeSnapshot?,
    nextSnapshot: OtpCodeSnapshot?,
    isScreenRecordingActive: Boolean,
    onCardClick: () -> Unit,
    onCopyClick: () -> Unit,
    onCopyResolved: ((CopyableOtpResolution) -> Unit)? = null,
    onPinLiveNotification: (() -> Unit)? = null,
    isPinnedLiveNotification: Boolean = false,
    onEditClick: (() -> Unit)? = null,
    onShowQrClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
    isSteam: Boolean = entry.kind == EntryKind.SteamGuard,
) {
    val code = snapshot?.code.orEmpty()
    val remaining = (snapshot?.remainingSec ?: 30).coerceAtLeast(0)
    val period = (snapshot?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = remaining in 1..5
    val displayCode = formatAuthenticatorDisplayCode(code, isSteam)
    val placeholderCode = if (isSteam) "•• •••" else "••• •••"
    val codeFontSize = if (isSteam) 28.sp else 32.sp
    val codeColor = when {
        isWarning -> MaterialTheme.colorScheme.error
        isSteam -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    ExpiringOtpVibrationEffect(isWarning && code.isNotBlank(), period, remaining)

    val handleCopy: () -> Unit = {
        val resolution = resolveCopyableOtpCode(code, nextSnapshot?.code, remaining)
        if (onCopyResolved != null) onCopyResolved(resolution) else onCopyClick()
    }

    MonicaItemCard(
        onClick = if (isScreenRecordingActive) null else if (code.isNotBlank()) handleCopy else onCardClick,
        modifier = Modifier
            .fillMaxWidth()
            .vetraSharedEntryBounds(entry.uuid),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VetraEntryAvatar(
                    title = entry.title,
                    urls = entry.urls,
                    iconKey = entry.iconKey,
                    fallbackIcon = if (isSteam) VetraIcons.Authenticator else null,
                    size = 40.dp,
                    cornerRadius = VetraAvatarTokens.ListRowCornerRadius,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isSteam) {
                            VetraStatusPill(
                                text = stringResource(R.string.authenticator_filter_steam),
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                    if (entry.subtitle.isNotBlank()) {
                        Text(
                            text = entry.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onPinLiveNotification != null) {
                        PinLiveNotificationButton(isPinnedLiveNotification, onPinLiveNotification)
                    }
                    AuthenticatorTotpQuickActionMenu(
                        canCopy = !isScreenRecordingActive && code.isNotBlank(),
                        onCopy = handleCopy,
                        onEdit = onEditClick,
                        onShowQr = onShowQrClick,
                        onDelete = onDeleteClick,
                        buttonSize = 48.dp,
                    )
                }
            }

            if (isScreenRecordingActive) {
                VetraMaskedSecretBox(
                    maskText = placeholderCode,
                    accessibilityDescription = stringResource(R.string.authenticator_masked_code_desc),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    DisableSelection {
                        VetraForceLtr {
                            BasicText(
                                text = displayCode.ifBlank { placeholderCode },
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    color = codeColor,
                                    fontSize = codeFontSize,
                                    lineHeight = (codeFontSize.value + 4).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFeatureSettings = "tnum, zero",
                                    letterSpacing = 1.4.sp,
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Visible,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 12.sp,
                                    maxFontSize = codeFontSize,
                                    stepSize = 1.sp,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .vetraOtpWarningPulse(isWarning && code.isNotBlank()),
                            )
                        }
                    }

                    val nextFormatted = nextSnapshot?.code
                        ?.takeIf { it.isNotBlank() }
                        ?.let { formatAuthenticatorDisplayCode(it, isSteam) }
                        ?: placeholderCode
                    Column(
                        modifier = Modifier
                            .width(88.dp)
                            .padding(start = 8.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = stringResource(SteamR.string.steam_next_code_label),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                        DisableSelection {
                            VetraForceLtr {
                                BasicText(
                                    text = nextFormatted,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFeatureSettings = "tnum, zero",
                                        textAlign = TextAlign.End,
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Visible,
                                    autoSize = TextAutoSize.StepBased(
                                        minFontSize = 8.sp,
                                        maxFontSize = 12.sp,
                                        stepSize = 1.sp,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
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
                    val fallbackImportedTitle = context.getString(R.string.authenticator_imported_totp_title)
                    withContext(Dispatchers.IO) {
                        parsed.forEach { acc ->
                            val title = acc.issuer.ifBlank { acc.accountName }.ifBlank { fallbackImportedTitle }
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
                val label = parseOtpLabelFromChars(trimmed, context.getString(R.string.authenticator_default_totp_title))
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

private fun parseOtpLabelFromChars(chars: CharArray, defaultTitle: String): Pair<String, String> {
    var qIdx = chars.indexOf('?')
    if (qIdx < 0) qIdx = chars.size
    val header = String(chars, 0, qIdx)
    val withoutScheme = header.substringAfter("://", "")
    val rawLabel = withoutScheme.substringAfter('/', "")
    val decoded = runCatching { URLDecoder.decode(rawLabel, "UTF-8") }.getOrDefault(rawLabel)
    return if (':' in decoded) {
        val issuer = decoded.substringBefore(':').trim()
        val account = decoded.substringAfter(':').trim()
        issuer.ifBlank { account.ifBlank { defaultTitle } } to account
    } else {
        decoded.ifBlank { defaultTitle } to ""
    }
}
