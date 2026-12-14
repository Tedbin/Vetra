package dev.tedbin.vetra.feature.vault

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCard
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraPasswordIndexGrid
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.designsystem.rememberGroupedHighlightedPassword
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryDetailTopBar(
    title: String,
    showActions: Boolean,
    isFavorite: Boolean,
    isInRecycleBin: Boolean,
    isBusy: Boolean,
    onBackClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        navigationIcon = {
            FilledTonalIconButton(onClick = onBackClick, modifier = Modifier.padding(start = 8.dp)) {
                Icon(VetraIcons.Back, contentDescription = stringResource(R.string.detail_back))
            }
        },
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            if (showActions) {
                Row(modifier = Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalIconButton(
                        enabled = !isBusy,
                        onClick = onToggleFavorite,
                        colors = if (isFavorite) {
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        } else IconButtonDefaults.filledTonalIconButtonColors(),
                    ) {
                        Icon(VetraIcons.Star, contentDescription = stringResource(R.string.detail_toggle_favorite), modifier = Modifier.size(20.dp))
                    }
                    FilledTonalIconButton(onClick = onEditClick) {
                        Icon(VetraActionIcons.Edit, contentDescription = stringResource(R.string.detail_edit), modifier = Modifier.size(20.dp))
                    }
                    FilledTonalIconButton(
                        enabled = !isBusy,
                        onClick = onDeleteClick,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        Icon(
                            imageVector = VetraActionIcons.Delete,
                            contentDescription = stringResource(if (isInRecycleBin) R.string.detail_delete_forever else R.string.detail_delete),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        },
    )
}

@Composable
internal fun EntryDetailCredentialsGroup(
    username: String,
    revealedPassword: String?,
    passwordStrengthTier: Int?,
    isScreenRecordingActive: Boolean,
    onToggleRevealPassword: () -> Unit,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    onShowQr: (DetailQrPayload) -> Unit,
) {
    val hasUsername = username.isNotBlank()
    val cardCount = if (hasUsername) 2 else 1
    var showIndexGrid by remember { mutableStateOf(false) }

    LaunchedEffect(isScreenRecordingActive, revealedPassword) {
        if (isScreenRecordingActive || revealedPassword.isNullOrEmpty()) {
            showIndexGrid = false
        }
    }

    VetraConnectedCardGroup(title = stringResource(R.string.detail_section_credentials)) {
        if (hasUsername) {
            VetraConnectedCard(index = 0, count = cardCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(text = stringResource(R.string.detail_username), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SelectionContainer { Text(text = username, style = MaterialTheme.typography.bodyLarge) }
                    }
                    if (!isScreenRecordingActive) {
                        FilledTonalIconButton(onClick = { onShowQr(DetailQrPayload("Username", username)) }) {
                            Icon(VetraIcons.QrCode, contentDescription = stringResource(R.string.detail_show_qr), modifier = Modifier.size(18.dp))
                        }
                    }
                    FilledTonalIconButton(onClick = onCopyUsername) {
                        Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        VetraConnectedCard(index = if (hasUsername) 1 else 0, count = cardCount) {
            val revealed = if (isScreenRecordingActive) null else revealedPassword
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(text = stringResource(R.string.detail_password), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            passwordStrengthTier?.let { tier ->
                                val res = when (tier) {
                                    0 -> R.string.strength_weak
                                    1 -> R.string.strength_fair
                                    2 -> R.string.strength_good
                                    else -> R.string.strength_strong
                                }
                                VetraPasswordStrengthBadge(label = stringResource(res), tier = tier)
                            }
                        }
                        when {
                            isScreenRecordingActive -> {
                                VetraMaskedSecretBox(maskText = "••••••••••••")
                            }
                            revealed == null -> {
                                VetraForceLtr {
                                    Text(text = "••••••••••••", style = VetraSecretTypography.passwordMono)
                                }
                            }
                            else -> {
                                VetraForceLtr {
                                    SelectionContainer {
                                        Text(
                                            text = rememberGroupedHighlightedPassword(revealed),
                                            style = VetraSecretTypography.passwordMono,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    FilledTonalIconButton(enabled = !isScreenRecordingActive, onClick = onToggleRevealPassword) {
                        Icon(
                            imageVector = if (revealed != null) DetailVisibilityOffIcon else VetraActionIcons.Visibility,
                            contentDescription = stringResource(if (revealed == null) R.string.detail_reveal else R.string.detail_hide),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (!isScreenRecordingActive && !revealed.isNullOrEmpty()) {
                        FilledTonalIconButton(onClick = { onShowQr(DetailQrPayload("Password", revealed)) }) {
                            Icon(VetraIcons.QrCode, contentDescription = stringResource(R.string.detail_show_qr), modifier = Modifier.size(18.dp))
                        }
                    }
                    FilledTonalIconButton(onClick = onCopyPassword) {
                        Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_blind_copy_password), modifier = Modifier.size(18.dp))
                    }
                }
                if (!isScreenRecordingActive && !revealed.isNullOrEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { showIndexGrid = !showIndexGrid },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = if (showIndexGrid) VetraExtraIcons.ExpandLess else VetraExtraIcons.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(if (showIndexGrid) R.string.detail_password_index_grid_hide else R.string.detail_password_index_grid_show),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                    AnimatedVisibility(visible = showIndexGrid) {
                        VetraPasswordIndexGrid(
                            password = revealed,
                            isScreenRecordingActive = isScreenRecordingActive,
                        )
                    }
                }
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
    VetraConnectedCardGroup(title = stringResource(R.string.detail_section_totp)) {
        VetraConnectedCard(index = 0, count = 1) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                        if (isScreenRecordingActive) {
                            VetraMaskedSecretBox(maskText = "••••••")
                        } else {
                            VetraForceLtr {
                                Text(
                                    text = formatOtpCode(otp.code),
                                    style = VetraSecretTypography.otpHero,
                                    color = if (expiringSoon) LocalVetraExtendedColors.current.otpWarning else MaterialTheme.colorScheme.primary,
                                )
                                if (expiringSoon && nextOtp != null) {
                                    Text(
                                        text = stringResource(R.string.vault_otp_next_preview, formatOtpCode(nextOtp.code)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    VetraOtpCountdownRing(
                        remainingSeconds = otp.remainingSec.coerceAtLeast(0),
                        periodSeconds = otp.periodSec.coerceAtLeast(1),
                    )
                    if (!isScreenRecordingActive) {
                        FilledTonalIconButton(onClick = onShowTotpQr) {
                            Icon(VetraIcons.QrCode, contentDescription = stringResource(R.string.detail_totp_show_qr), modifier = Modifier.size(18.dp))
                        }
                        FilledTonalIconButton(onClick = { onCopyTotp(otp.code) }) {
                            Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), modifier = Modifier.size(18.dp))
                        }
                    }
                }
                VetraOtpLinearProgress(remainingSeconds = otp.remainingSec, periodSeconds = otp.periodSec)
            }
        }
    }
}

internal fun collectEntryDetailUrls(
    rawUrls: List<String>,
    customFields: List<CustomFieldMeta>,
): List<String> {
    val result = LinkedHashSet<String>()
    splitMultiLineUrls(rawUrls).forEach { result.add(it) }
    customFields.forEach { field ->
        if (!field.isProtected) {
            field.plainValue?.lineSequence()?.map { it.trim() }?.forEach { candidate ->
                if (EntryFacetAppResolver.isFacetUri(candidate)) result.add(candidate)
            }
        }
    }
    return result.toList()
}

@Composable
internal fun EntryDetailUrlsCard(
    urls: List<String>,
    isScreenRecordingActive: Boolean,
    onCopyUrl: (String) -> Unit,
    onShowQr: (DetailQrPayload) -> Unit,
) {
    if (urls.isEmpty()) return
    val context = LocalContext.current
    VetraConnectedCardGroup(title = stringResource(R.string.detail_section_urls)) {
        urls.forEachIndexed { index, url ->
            if (EntryFacetAppResolver.isFacetUri(url)) {
                EntryFacetAppCard(
                    rawUri = url,
                    onCopyUri = onCopyUrl,
                    position = ConnectedCardPosition.fromIndex(index = index, count = urls.size),
                )
            } else {
                val launchable = remember(url) { normalizeLaunchableHttpUrl(url) }
                VetraConnectedCard(index = index, count = urls.size) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            VetraForceLtr {
                                SelectionContainer { Text(text = url, style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                        if (launchable != null) {
                            FilledTonalIconButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(launchable))) } }) {
                                Icon(VetraExtraIcons.Globe, contentDescription = stringResource(R.string.detail_open_url), modifier = Modifier.size(18.dp))
                            }
                        }
                        if (!isScreenRecordingActive) {
                            FilledTonalIconButton(onClick = { onShowQr(DetailQrPayload("URL", url)) }) {
                                Icon(VetraIcons.QrCode, contentDescription = stringResource(R.string.detail_show_qr), modifier = Modifier.size(18.dp))
                            }
                        }
                        FilledTonalIconButton(onClick = { onCopyUrl(url) }) {
                            Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryDetailNotesCard(
    notes: String,
    onCopyNotes: (String) -> Unit,
) {
    if (notes.isBlank()) return
    VetraConnectedCardGroup(title = stringResource(R.string.detail_section_notes)) {
        VetraConnectedCard(index = 0, count = 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                SelectionContainer(modifier = Modifier.weight(1f)) { Text(text = notes, style = MaterialTheme.typography.bodyMedium) }
                FilledTonalIconButton(onClick = { onCopyNotes(notes) }) {
                    Icon(VetraIcons.Copy, contentDescription = stringResource(R.string.detail_copy), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
