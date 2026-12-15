package dev.tedbin.vetra.feature.steam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.MonicaItemCard
import dev.tedbin.vetra.core.designsystem.MonicaItemCardShape
import dev.tedbin.vetra.core.designsystem.MonicaM3eProgressIndicator
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import dev.tedbin.vetra.core.model.SteamGuardMetadata

internal fun filterSteamAccounts(
    accounts: List<SteamGuardMetadata>,
    query: String,
): List<SteamGuardMetadata> {
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) return accounts
    return accounts.filter { acc ->
        acc.accountName.lowercase().contains(needle) || acc.steamId.lowercase().contains(needle)
    }
}

@Composable
internal fun SteamAccountListCard(
    account: SteamGuardMetadata,
    otp: OtpCodeSnapshot?,
    isScreenRecordingActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val remaining = (otp?.remainingSec ?: 0).coerceAtLeast(0)
    val period = (otp?.periodSec ?: 30).coerceAtLeast(1)
    val isWarning = otp != null && remaining in 1..5
    val elapsedProgress = if (otp != null) ((period - remaining).toFloat() / period.toFloat()).coerceIn(0f, 1f) else 0f
    val codeColor = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    MonicaItemCard(
        shape = MonicaItemCardShape,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_steam_guard),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = account.accountName.ifBlank { account.steamId },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (account.steamId.isNotBlank() && account.accountName.isNotBlank()) {
                        Text(
                            text = account.steamId,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                VetraForceLtr {
                    Text(
                        text = if (isScreenRecordingActive) "•• •••" else formatSteamCodeSpaced(otp?.code ?: "-----"),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = codeColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = VetraIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (otp != null) {
                MonicaM3eProgressIndicator(progress = elapsedProgress, isWarning = isWarning)
            }
        }
    }
}

@Composable
internal fun SteamBatchConfirmationBar(
    selectedCount: Int,
    totalCount: Int,
    isBusy: Boolean,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onRejectSelected: () -> Unit,
    onAllowSelected: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = monicaSteamCardBorder(),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.steam_batch_selected_count, selectedCount),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (selectedCount < totalCount) {
                        TextButton(onClick = onSelectAll, enabled = !isBusy) {
                            Text(stringResource(R.string.steam_batch_select_all), maxLines = 1, softWrap = false)
                        }
                    }
                    if (selectedCount > 0) {
                        TextButton(onClick = onClearSelection, enabled = !isBusy) {
                            Text(stringResource(R.string.steam_batch_clear), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            if (selectedCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = onRejectSelected,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.steam_batch_reject, selectedCount),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        enabled = !isBusy,
                        onClick = onAllowSelected,
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.steam_batch_allow, selectedCount),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
