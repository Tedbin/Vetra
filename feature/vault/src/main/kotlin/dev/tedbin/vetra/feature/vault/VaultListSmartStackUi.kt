package dev.tedbin.vetra.feature.vault

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.designsystem.LocalVetraCustomIconLoader
import dev.tedbin.vetra.core.designsystem.LocalVetraFaviconEnabled
import dev.tedbin.vetra.core.designsystem.ConnectedCardPosition
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEmptyStateCard
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraExtraIcons
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraOtpLinearProgress
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.connectedCardShape
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.model.EntrySummary
import dev.tedbin.vetra.core.iconloader.IconResolveRequest
import dev.tedbin.vetra.core.iconloader.ResolvedIcon
import dev.tedbin.vetra.core.iconloader.ThreeTierIconResolver
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun VaultThreeStateEmptyCard(
    emptyKind: VaultEmptyStateKind,
    isReadOnly: Boolean,
    onCreateEntryClick: () -> Unit,
    onClearFiltersClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (emptyKind) {
        VaultEmptyStateKind.EMPTY_RECYCLE_BIN -> VetraEmptyStateCard(
            icon = VetraActionIcons.Delete,
            title = stringResource(R.string.vault_empty_recycle_bin_title),
            subtitle = stringResource(R.string.vault_empty_recycle_bin_subtitle),
            actionLabel = null,
            onActionClick = null,
            modifier = modifier,
        )
        VaultEmptyStateKind.NO_SEARCH_OR_FILTER_MATCH -> VetraEmptyStateCard(
            icon = VetraIcons.Search,
            title = stringResource(R.string.vault_empty_search_title),
            subtitle = stringResource(R.string.vault_empty_search_subtitle),
            actionLabel = stringResource(R.string.vault_empty_clear_filters),
            onActionClick = onClearFiltersClick,
            modifier = modifier,
        )
        VaultEmptyStateKind.EMPTY_VAULT -> VetraEmptyStateCard(
            icon = VetraIcons.Vault,
            title = stringResource(R.string.vault_empty_vault_title),
            subtitle = stringResource(R.string.vault_empty_vault_subtitle),
            actionLabel = if (!isReadOnly) stringResource(R.string.edit_new_entry) else null,
            onActionClick = if (!isReadOnly) onCreateEntryClick else null,
            modifier = modifier,
        )
    }
}

@Composable
internal fun VaultPullToSearchIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(visible = progress > 0.04f, modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = VetraIcons.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(
                            if (progress >= 0.98f) R.string.vault_pull_search_release
                            else R.string.vault_pull_search_prompt,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(999.dp)),
                )
            }
        }
    }
}

@Composable
internal fun VaultDomainStackHeaderCard(
    domain: String,
    entries: List<EntrySummary>,
    isExpanded: Boolean,
    position: ConnectedCardPosition,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = connectedCardShape(
        position = position,
        outerRadius = VetraM3eTokens.ConnectedCardOuterRadius,
        innerRadius = VetraM3eTokens.ConnectedCardInnerRadius,
    )
    val representative = entries.first()
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = VetraM3eTokens.cardBorderStroke(),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Button, onClick = onToggleExpand),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VaultThreeTierEntryAvatar(
                title = domain,
                urls = representative.urls,
                iconKey = representative.iconKey,
                size = 38.dp,
                cornerRadius = 11.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = domain,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.vault_domain_stack_count, entries.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = if (isExpanded) "▲" else "▼",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
internal fun VaultEntryOtpBadge(
    otpSnapshot: OtpCodeSnapshot,
    nextOtpCode: String?,
    isScreenRecordingActive: Boolean,
    isMultiSelectActive: Boolean,
    onCopyOtp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canCopy = !isScreenRecordingActive && !isMultiSelectActive
    VetraForceLtr {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = canCopy, role = Role.Button) { onCopyOtp(otpSnapshot.code) },
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isScreenRecordingActive) "••••••" else formatOtpCode(otpSnapshot.code),
                    style = VetraSecretTypography.otpInline,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (otpSnapshot.remainingSec <= 5 && nextOtpCode != null && !isScreenRecordingActive) {
                    Text(
                        text = stringResource(R.string.vault_otp_next_preview, formatOtpCode(nextOtpCode)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                    )
                }
                if (canCopy) {
                    Icon(
                        imageVector = VetraIcons.Copy,
                        contentDescription = stringResource(R.string.vault_copy_otp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
                VetraOtpLinearProgress(
                    remainingSeconds = otpSnapshot.remainingSec,
                    periodSeconds = otpSnapshot.periodSec,
                    modifier = Modifier.width(72.dp),
                )
            }
        }
    }
}

@Composable
internal fun VaultMultiSelectActionBar(
    selectedCount: Int,
    totalCount: Int,
    onToggleSelectAll: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMoveClick: () -> Unit,
    onTagClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onClearClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val allSelected = totalCount > 0 && selectedCount >= totalCount
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = VetraM3eTokens.modalSurfaceContainerColor(),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.padding(horizontal = 12.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$selectedCount",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            TextButton(onClick = onToggleSelectAll) {
                Text(
                    text = stringResource(
                        if (allSelected) R.string.vault_batch_deselect_all else R.string.vault_batch_select_all,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            IconButton(onClick = onFavoriteClick) {
                Icon(VetraIcons.Star, contentDescription = stringResource(R.string.vault_swipe_favorite), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onMoveClick) {
                Icon(VetraExtraIcons.MoveFolder, contentDescription = stringResource(R.string.vault_batch_move), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onTagClick) {
                Icon(VetraExtraIcons.Tag, contentDescription = stringResource(R.string.vault_batch_tag), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDeleteClick) {
                Icon(
                    VetraActionIcons.Delete,
                    contentDescription = stringResource(R.string.vault_swipe_trash),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onClearClick) {
                Icon(VetraIcons.Close, contentDescription = stringResource(R.string.group_cancel), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun VaultHomeQuickShortcutsRow(
    onOpenWalletCards: () -> Unit,
    onOpenSecureNotes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssistChip(
            onClick = onOpenWalletCards,
            leadingIcon = { Icon(VetraActionIcons.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(stringResource(R.string.vault_shortcut_wallet)) },
        )
        AssistChip(
            onClick = onOpenSecureNotes,
            leadingIcon = { Icon(VetraActionIcons.Description, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(stringResource(R.string.vault_shortcut_notes)) },
        )
    }
}

@Composable
internal fun VaultEntryQuickCopyActions(
    showUsernameAction: Boolean,
    onQuickCopyUsername: () -> Unit,
    onQuickCopyPassword: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showUsernameAction) {
            FilledTonalIconButton(onClick = onQuickCopyUsername, modifier = Modifier.size(34.dp)) {
                Icon(VetraActionIcons.Badge, stringResource(R.string.vault_copy_username), Modifier.size(16.dp))
            }
        }
        FilledTonalIconButton(onClick = onQuickCopyPassword, modifier = Modifier.size(34.dp)) {
            Icon(VetraIcons.Copy, stringResource(R.string.vault_copy_password), Modifier.size(16.dp))
        }
    }
}

private object ThreeTierResolvedIconCache {
    val cache = LruCache<String, ResolvedIcon>(128)
}

@Composable
internal fun VaultThreeTierEntryAvatar(
    title: String,
    urls: List<String> = emptyList(),
    iconKey: String? = null,
    fallbackIcon: ImageVector? = null,
    faviconEnabled: Boolean = LocalVetraFaviconEnabled.current,
    size: Dp = 44.dp,
    cornerRadius: Dp = 14.dp,
    modifier: Modifier = Modifier,
) {
    val hasCustomIcon = iconKey?.let { it.isNotBlank() && it.toIntOrNull() == null } == true && LocalVetraCustomIconLoader.current != null
    if (hasCustomIcon || urls.isEmpty()) {
        VetraEntryAvatar(title = title, modifier = modifier, urls = urls, iconKey = iconKey, fallbackIcon = fallbackIcon, faviconEnabled = faviconEnabled, size = size, cornerRadius = cornerRadius)
        return
    }
    val context = LocalContext.current
    val cacheKey = remember(urls, faviconEnabled) { "${faviconEnabled}:${urls.joinToString("|")}" }
    var resolved by remember(cacheKey) { mutableStateOf(ThreeTierResolvedIconCache.cache.get(cacheKey)) }
    LaunchedEffect(cacheKey) {
        if (resolved != null) return@LaunchedEffect
        val result = withContext(Dispatchers.IO) {
            runCatching {
                ThreeTierIconResolver(context.applicationContext).resolve(
                    IconResolveRequest(rawUrls = urls, allowOnlineFaviconFetch = faviconEnabled, sizePx = 96),
                )
            }.getOrDefault(ResolvedIcon.None)
        }
        ThreeTierResolvedIconCache.cache.put(cacheKey, result)
        resolved = result
    }
    val shape = RoundedCornerShape(cornerRadius)
    val innerShape = RoundedCornerShape((cornerRadius - 3.dp).coerceAtLeast(4.dp))
    val fallback: @Composable () -> Unit = { VetraEntryAvatar(title, modifier, urls, iconKey, fallbackIcon = fallbackIcon, faviconEnabled = faviconEnabled, size = size, cornerRadius = cornerRadius) }
    when (val icon = resolved) {
        is ResolvedIcon.InstalledApp -> icon.iconBitmap?.let { bmp ->
            Box(modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                Image(bmp.asImageBitmap(), icon.appLabel ?: icon.packageName, Modifier.fillMaxSize().padding(4.dp).clip(innerShape), contentScale = ContentScale.Crop)
            }
        } ?: fallback()
        is ResolvedIcon.OfflineVector -> Box(modifier.size(size).clip(shape).background(Color(icon.spec.accentColorArgb).copy(alpha = 0.16f)), Alignment.Center) {
            Text(icon.spec.monogram, style = if (size >= 48.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color(icon.spec.accentColorArgb))
        }
        is ResolvedIcon.OnlineFavicon -> remember(icon.imageBytes) { runCatching { BitmapFactory.decodeByteArray(icon.imageBytes, 0, icon.imageBytes.size)?.asImageBitmap() }.getOrNull() }?.let { bmp ->
            Box(modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                Image(bmp, icon.host, Modifier.fillMaxSize().padding(4.dp).clip(innerShape), contentScale = ContentScale.Crop)
            }
        } ?: fallback()
        else -> fallback()
    }
}
