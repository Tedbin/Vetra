package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIconSize
import dev.tedbin.vetra.core.designsystem.VetraIcons

/**
 * Monica Pass `SteamIdentityInfoCard`: compact clickable `16.dp` card displaying the Friend Code,
 * opening an `AlertDialog` with Friend Code / SteamID3 / SteamID2 / SteamID64 + Community Profile link.
 */
@Composable
internal fun SteamIdentityInfoCard(
    steamIdRaw: String,
    onCopyValue: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bundle = remember(steamIdRaw) { SteamIdFormatter.formatFromAny(steamIdRaw) } ?: return
    var detailsVisible by rememberSaveable(steamIdRaw) { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    MonicaItemCard(
        shape = RoundedCornerShape(16.dp),
        onClick = { detailsVisible = true },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = VetraActionIcons.Fingerprint,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.steam_friend_code_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VetraForceLtr {
                    Text(
                        text = bundle.friendCode,
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.steam_identity_tap_for_details),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = VetraIcons.ChevronRight,
                contentDescription = stringResource(R.string.steam_identity_dialog_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (detailsVisible) {
        val rows = listOf(
            stringResource(R.string.steam_friend_code_label) to bundle.friendCode,
            stringResource(R.string.steam_id3_label) to bundle.steamId3,
            stringResource(R.string.steam_id2_label) to bundle.steamId2,
            stringResource(R.string.steam_id64_label) to bundle.steamId64,
        )
        AlertDialog(
            onDismissRequest = { detailsVisible = false },
            icon = { Icon(VetraActionIcons.Fingerprint, contentDescription = null) },
            title = { Text(stringResource(R.string.steam_identity_dialog_title)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.steam_identity_dialog_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    rows.forEachIndexed { index, (label, value) ->
                        if (index > 0) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                VetraForceLtr {
                                    SelectionContainer {
                                        Text(
                                            text = value,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onCopyValue(value) },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    imageVector = VetraIcons.Copy,
                                    contentDescription = stringResource(R.string.steam_copy_value),
                                    modifier = Modifier.size(VetraIconSize.Action),
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                uriHandler.openUri("https://steamcommunity.com/profiles/${bundle.steamId64}")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(VetraIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.steam_identity_open_profile), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsVisible = false }) {
                    Text(stringResource(R.string.steam_close))
                }
            },
        )
    }
}
