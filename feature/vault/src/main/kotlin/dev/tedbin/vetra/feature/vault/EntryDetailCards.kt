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
import dev.tedbin.vetra.core.designsystem.MonicaDetailGroupItem
import dev.tedbin.vetra.core.designsystem.MonicaDetailSectionLayout
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraGroupedFieldRow
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraMaskedSecretBox
import dev.tedbin.vetra.core.designsystem.VetraPasswordIndexGrid
import dev.tedbin.vetra.core.designsystem.VetraPasswordStrengthBadge
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.rememberGroupedHighlightedPassword
import dev.tedbin.vetra.core.model.CustomFieldMeta

@Composable
internal fun EntryDetailCredentialsGroup(
    username: String,
    revealedPassword: String?,
    passwordStrengthTier: Int?,
    inlineUrls: List<String> = emptyList(),
    isScreenRecordingActive: Boolean,
    onToggleRevealPassword: () -> Unit,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    onCopyUrl: (String) -> Unit = {},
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

    val totalCards = (if (hasUsername) 1 else 0) + 1 + inlineUrls.size
    var cardIndex = 0

    MonicaDetailSectionLayout(
        title = stringResource(R.string.detail_section_credentials),
        modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
    ) {
        if (hasUsername) {
            MonicaDetailGroupItem(
                index = cardIndex++,
                count = totalCards,
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                VetraGroupedFieldRow(
                    label = stringResource(R.string.detail_username),
                    value = username,
                    leadingIcon = VetraActionIcons.Badge,
                    forceLtrValue = true,
                    showBottomDivider = false,
                    onRowClick = onCopyUsername,
                    trailingActionIcon = VetraIcons.Copy,
                    trailingActionContentDescription = stringResource(R.string.detail_copy),
                    onTrailingActionClick = onCopyUsername,
                )
            }
        }

        MonicaDetailGroupItem(
            index = cardIndex++,
            count = totalCards,
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            VetraGroupedFieldRow(
                label = stringResource(R.string.detail_password),
                value = "",
                leadingIcon = VetraIcons.Key,
                showBottomDivider = false,
                onRowClick = onCopyPassword,
                valueContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        passwordStrengthTier?.let { tier ->
                            val res = when (tier) {
                                0 -> R.string.strength_weak
                                1 -> R.string.strength_fair
                                2 -> R.string.strength_good
                                else -> R.string.strength_strong
                            }
                            VetraPasswordStrengthBadge(label = stringResource(res), tier = tier)
                        }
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
                    if (!isScreenRecordingActive && !revealed.isNullOrEmpty()) {
                        IconButton(
                            onClick = { onShowQr(DetailQrPayload("Password", revealed)) },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.QrCode,
                                contentDescription = stringResource(R.string.detail_show_qr),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onCopyPassword,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = VetraIcons.Copy,
                            contentDescription = stringResource(R.string.detail_blind_copy_password),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )

            if (!isScreenRecordingActive && !revealed.isNullOrEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 12.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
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
                                text = stringResource(
                                    if (showIndexGrid) R.string.detail_password_index_grid_hide else R.string.detail_password_index_grid_show,
                                ),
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

        inlineUrls.forEach { url ->
            val launchable = remember(url) { normalizeLaunchableHttpUrl(url) }
            MonicaDetailGroupItem(
                index = cardIndex++,
                count = totalCards,
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                VetraGroupedFieldRow(
                    label = stringResource(R.string.detail_urls),
                    value = url,
                    leadingIcon = VetraExtraIcons.Globe,
                    forceLtrValue = true,
                    showBottomDivider = false,
                    onRowClick = { onCopyUrl(url) },
                    trailingContent = {
                        if (launchable != null) {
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
                        IconButton(
                            onClick = { onCopyUrl(url) },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = VetraIcons.Copy,
                                contentDescription = stringResource(R.string.detail_copy),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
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
    MonicaDetailSectionLayout(
        title = stringResource(R.string.detail_section_urls),
        modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
    ) {
        urls.forEachIndexed { index, url ->
            if (EntryFacetAppResolver.isFacetUri(url)) {
                EntryFacetAppCard(
                    rawUri = url,
                    onCopyUri = onCopyUrl,
                    position = ConnectedCardPosition.fromIndex(index = index, count = urls.size),
                )
            } else {
                val launchable = remember(url) { normalizeLaunchableHttpUrl(url) }
                MonicaDetailGroupItem(
                    index = index,
                    count = urls.size,
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    VetraGroupedFieldRow(
                        label = stringResource(R.string.detail_urls),
                        value = url,
                        leadingIcon = VetraExtraIcons.Globe,
                        forceLtrValue = true,
                        showBottomDivider = false,
                        onRowClick = { onCopyUrl(url) },
                        trailingContent = {
                            if (launchable != null) {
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
                            IconButton(
                                onClick = { onCopyUrl(url) },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.Copy,
                                    contentDescription = stringResource(R.string.detail_copy),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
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
    MonicaDetailSectionLayout(
        title = stringResource(R.string.detail_section_notes),
        modifier = Modifier.padding(horizontal = VetraM3eTokens.ListHorizontalPadding),
    ) {
        MonicaDetailGroupItem(index = 0, count = 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                SelectionContainer(modifier = Modifier.weight(1f)) { Text(text = notes, style = MaterialTheme.typography.bodyMedium) }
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
