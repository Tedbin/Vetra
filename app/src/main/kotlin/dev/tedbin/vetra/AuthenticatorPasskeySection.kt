package dev.tedbin.vetra

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import dev.tedbin.vetra.core.designsystem.VetraGlassState
import dev.tedbin.vetra.core.designsystem.VetraMotionTokens
import dev.tedbin.vetra.core.designsystem.isVetraReducedMotionEnabled
import dev.tedbin.vetra.core.model.EntryDraft
import dev.tedbin.vetra.core.model.EntryKind
import dev.tedbin.vetra.core.session.toZeroizableUtf8Bytes
import dev.tedbin.vetra.core.vaultapi.VaultHandle
import dev.tedbin.vetra.feature.passkey.PasskeyManagerScreen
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
    unifiedProgressBar: Boolean = false,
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
