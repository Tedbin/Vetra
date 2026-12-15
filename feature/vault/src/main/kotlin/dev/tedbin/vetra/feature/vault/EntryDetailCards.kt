package dev.tedbin.vetra.feature.vault

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraConnectedCardGroup
import dev.tedbin.vetra.core.designsystem.VetraConnectedGroupHeader
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraGroupedFieldRow
import dev.tedbin.vetra.core.designsystem.VetraGroupedSection
import dev.tedbin.vetra.core.designsystem.VetraHairlineDivider
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraPasswordIndexGrid
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.rememberGroupedHighlightedPassword
import dev.tedbin.vetra.core.model.CustomFieldMeta
import dev.tedbin.vetra.core.model.OtpCodeSnapshot

/**
 * Single 1Password 8 [VetraGroupedSection] unifying Username, Password, Website(s), and
 * inline TOTP separated by crisp `0.5.dp` [VetraHairlineDivider]s.
 * - Whole-row tap-to-copy on every row (preserving clipboard auto-clear countdown).
 * - Password row caps trailing icons at 1 (visibility toggle only) while tucking strength badge,
 *   character grid toggle, and QR trigger into a compact inline row right beneath the password.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryDetailCredentialsGroup(
    username: String,
    revealedPassword: String?,
    passwordStrengthTier: Int?,
    inlineUrls: List<String> = emptyList(),
    otpSnapshot: OtpCodeSnapshot? = null,
    nextOtpSnapshot: OtpCodeSnapshot? = null,
    isScreenRecordingActive: Boolean,
    onToggleRevealPassword: () -> Unit,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    onCopyUrl: (String) -> Unit = {},
    onCopyTotp: (String) -> Unit = {},
    onShowTotpQr: (() -> Unit)? = null,
    onShowQr: (DetailQrPayload) -> Unit,
) {
    val context = LocalContext.current
    val hasUsername = username.isNotBlank()
    val revealed = if (isScreenRecordingActive) null else revealedPassword
    var showIndexGrid by remember { mutableStateOf(false) }

    LaunchedEffect(isScreenRecordingActive, revealedPassword) {
        if (isScreenRecordingActive || revealedPassword.isNullOrEmpty()) {
            showIndexGrid = false
        }
    }

    val hasInlineUtilities = passwordStrengthTier != null || (!isScreenRecordingActive && !revealed.isNullOrEmpty())
    val hasRowsBelowPassword = inlineUrls.isNotEmpty() || otpSnapshot != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
    ) {
        VetraGroupedSection {
            if (hasUsername) {
                VetraGroupedFieldRow(
                    label = stringResource(R.string.detail_username),
                    value = username,
                    leadingIcon = VetraActionIcons.Badge,
                    forceLtrValue = true,
                    showBottomDivider = true,
                    onRowClick = onCopyUsername,
                    trailingActionIcon = VetraIcons.Copy,
                    trailingActionContentDescription = stringResource(R.string.detail_copy),
                    onTrailingActionClick = onCopyUsername,
                )
            }

            VetraGroupedFieldRow(
                label = stringResource(R.string.detail_password),
                value = "",
                leadingIcon = VetraIcons.Key,
                showBottomDivider = !hasInlineUtilities && hasRowsBelowPassword,
                onRowClick = onCopyPassword,
                valueContent = {
                    when {
                        isScreenRecordingActive -> VetraMaskedSecretBox(maskText = "••••••••••••")
                        revealed == null -> VetraForceLtr {
                            Text(text = "••••••••••••", style = VetraSecretTypography.passwordMono)
                        }
                        else -> VetraForceLtr {
                            SelectionContainer {
                                Text(
                                    text = rememberGroupedHighlightedPassword(revealed),
                                    style = VetraSecretTypography.passwordMono,
                                )
                            }
                        }
                    }
                },
                trailingContent = {
                    IconButton(
                        enabled = !isScreenRecordingActive,
                        onClick = onToggleRevealPassword,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = if (revealed != null) VetraIcons.VisibilityOff else VetraIcons.VisibilityOn,
                            contentDescription = stringResource(if (revealed == null) R.string.detail_reveal else R.string.detail_hide),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )

            if (hasInlineUtilities) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 48.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        passwordStrengthTier?.let { tier ->
                            val res = when (tier) {
                                0 -> R.string.strength_weak
                                1 -> R.string.strength_fair
                                2 -> R.string.strength_good
                                else -> R.string.strength_strong
                            }
                            VetraPasswordStrengthBadge(label = stringResource(res), tier = tier)
                        }
                        if (!isScreenRecordingActive && !revealed.isNullOrEmpty()) {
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
                                    text = stringResource(
                                        if (showIndexGrid) R.string.detail_password_index_grid_hide else R.string.detail_password_index_grid_show,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                            TextButton(
                                onClick = { onShowQr(DetailQrPayload("Password", revealed)) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.QrCode,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.detail_show_qr),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                        }
                    }
                    if (!isScreenRecordingActive && !revealed.isNullOrEmpty()) {
                        AnimatedVisibility(visible = showIndexGrid) {
                            VetraPasswordIndexGrid(
                                password = revealed,
                                isScreenRecordingActive = isScreenRecordingActive,
                            )
                        }
                    }
                }
                if (hasRowsBelowPassword) {
                    VetraHairlineDivider(startIndent = 48.dp)
                }
            }

            inlineUrls.forEachIndexed { idx, url ->
                val launchable = remember(url) { normalizeLaunchableHttpUrl(url) }
                val showDivider = idx < inlineUrls.lastIndex || otpSnapshot != null
                VetraGroupedFieldRow(
                    label = stringResource(R.string.detail_urls),
                    value = url,
                    leadingIcon = VetraExtraIcons.Globe,
                    forceLtrValue = true,
                    showBottomDivider = showDivider,
                    onRowClick = { onCopyUrl(url) },
                    trailingContent = if (launchable != null) {
                        {
                            IconButton(
                                onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(launchable))) } },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.OpenInNew,
                                    contentDescription = stringResource(R.string.detail_open_url),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    } else null,
                )
            }

            if (otpSnapshot != null) {
                EntryDetailTotpBlockContent(
                    otp = otpSnapshot,
                    nextOtp = nextOtpSnapshot,
                    isScreenRecordingActive = isScreenRecordingActive,
                    onShowTotpQr = onShowTotpQr,
                    onCopyTotp = onCopyTotp,
                )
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
    onCopyUrl: (String) -> Unit,
) {
    if (urls.isEmpty()) return
    val context = LocalContext.current
    val (facetUrls, httpUrls) = remember(urls) {
        urls.partition { EntryFacetAppResolver.isFacetUri(it) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (httpUrls.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                VetraConnectedGroupHeader(title = stringResource(R.string.detail_section_urls))
                VetraGroupedSection {
                    httpUrls.forEachIndexed { index, url ->
                        val launchable = remember(url) { normalizeLaunchableHttpUrl(url) }
                        VetraGroupedFieldRow(
                            label = stringResource(R.string.detail_urls),
                            value = url,
                            leadingIcon = VetraExtraIcons.Globe,
                            forceLtrValue = true,
                            showBottomDivider = index < httpUrls.lastIndex,
                            onRowClick = { onCopyUrl(url) },
                            trailingContent = if (launchable != null) {
                                {
                                    IconButton(
                                        onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(launchable))) } },
                                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                    ) {
                                        Icon(
                                            imageVector = VetraIcons.OpenInNew,
                                            contentDescription = stringResource(R.string.detail_open_url),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            } else null,
                        )
                    }
                }
            }
        }
        if (facetUrls.isNotEmpty()) {
            VetraConnectedCardGroup(title = if (httpUrls.isEmpty()) stringResource(R.string.detail_section_urls) else null) {
                facetUrls.forEachIndexed { index, url ->
                    EntryFacetAppCard(
                        rawUri = url,
                        onCopyUri = onCopyUrl,
                        position = ConnectedCardPosition.fromIndex(index = index, count = facetUrls.size),
                    )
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        VetraConnectedGroupHeader(title = stringResource(R.string.detail_section_notes))
        VetraGroupedSection {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                SelectionContainer(modifier = Modifier.weight(1f)) {
                    Text(text = notes, style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(
                    onClick = { onCopyNotes(notes) },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = VetraIcons.Copy,
                        contentDescription = stringResource(R.string.detail_copy),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
