package dev.tedbin.vetra.feature.vault

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import dev.tedbin.vetra.core.designsystem.LocalVetraExtendedColors
import dev.tedbin.vetra.core.designsystem.LocalVetraFaviconEnabled
import dev.tedbin.vetra.core.designsystem.VetraActionIcons
import dev.tedbin.vetra.core.designsystem.VetraEntryAvatar
import dev.tedbin.vetra.core.designsystem.VetraForceLtr
import dev.tedbin.vetra.core.designsystem.VetraIcons
import dev.tedbin.vetra.core.designsystem.VetraM3eTokens
import dev.tedbin.vetra.core.designsystem.VetraOtpCountdownRing
import dev.tedbin.vetra.core.designsystem.VetraSecretTypography
import dev.tedbin.vetra.core.designsystem.formatOtpCode
import dev.tedbin.vetra.core.iconloader.IconResolveRequest
import dev.tedbin.vetra.core.iconloader.ResolvedIcon
import dev.tedbin.vetra.core.iconloader.ThreeTierIconResolver
import dev.tedbin.vetra.core.model.OtpCodeSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun VaultKdbx3UpgradeBanner(
    onUpgradeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        border = VetraM3eTokens.cardBorderStroke(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(VetraActionIcons.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = stringResource(R.string.vault_upgrade_kdbx3_hint),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onUpgradeClick) {
                Text(stringResource(R.string.vault_upgrade_kdbx3_action))
            }
        }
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
internal fun VaultEntryOtpBadge(
    otpSnapshot: OtpCodeSnapshot,
    @Suppress("UNUSED_PARAMETER") nextOtpCode: String?,
    isScreenRecordingActive: Boolean,
    isMultiSelectActive: Boolean,
    onCopyOtp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canCopy = !isScreenRecordingActive && !isMultiSelectActive
    val isWarning = otpSnapshot.remainingSec <= 5
    val extended = LocalVetraExtendedColors.current
    val containerColor = if (isWarning) {
        extended.otpWarning.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
    }
    val contentColor = if (isWarning) extended.otpWarning else MaterialTheme.colorScheme.onPrimaryContainer
    VetraForceLtr {
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .widthIn(max = 128.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = canCopy, role = Role.Button) { onCopyOtp(otpSnapshot.code) },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = containerColor,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VetraOtpCountdownRing(
                        remainingSeconds = otpSnapshot.remainingSec,
                        periodSeconds = otpSnapshot.periodSec,
                        size = 16.dp,
                        strokeWidth = 2.dp,
                        showSecondsText = false,
                    )
                    Text(
                        text = if (isScreenRecordingActive) "••••••" else formatOtpCode(otpSnapshot.code),
                        style = VetraSecretTypography.otpInline,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
    size: Dp = 40.dp,
    cornerRadius: Dp = 12.dp,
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
