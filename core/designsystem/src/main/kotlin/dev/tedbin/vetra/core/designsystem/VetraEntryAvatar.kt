package dev.tedbin.vetra.core.designsystem

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.iconloader.FaviconFetcher
import dev.tedbin.vetra.core.iconloader.InstalledIconCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Ambient opt-in flag for HTTPS favicon fetching in [VetraEntryAvatar].
 */
val LocalVetraFaviconEnabled = compositionLocalOf { false }

/**
 * Ambient loader for KeePass KDBX custom icon bytes (`customIconUuid -> ByteArray?`).
 * Provided at the NavHost level whenever a vault is unlocked.
 */
val LocalVetraCustomIconLoader = compositionLocalOf<((String) -> ByteArray?)?> { null }

private object AvatarBitmapCache {
    val cache = LruCache<String, ImageBitmap>(128)
}

/** Clears all cached decrypted custom icons and favicons from memory on vault lock. */
fun clearVetraAvatarCache() {
    AvatarBitmapCache.cache.evictAll()
}

@Immutable
private data class BrandSignature(
    val keywords: List<String>,
    val monogram: String,
    val lightBg: Color,
    val lightFg: Color,
    val darkBg: Color,
    val darkFg: Color,
)

private val OFFLINE_BRAND_CATALOG = listOf(
    BrandSignature(listOf("github.com", "github"), "GH", Color(0xFFE6E8EC), Color(0xFF1F2328), Color(0xFF2B3137), Color(0xFFF0F6FC)),
    BrandSignature(listOf("google.com", "gmail", "google"), "G", Color(0xFFDCE8FC), Color(0xFF1A56C4), Color(0xFF1D3557), Color(0xFFA8C7FA)),
    BrandSignature(listOf("apple.com", "icloud", "apple"), "AP", Color(0xFFE8E8ED), Color(0xFF1D1D1F), Color(0xFF2C2C2E), Color(0xFFF2F2F7)),
    BrandSignature(listOf("steampowered", "steam"), "ST", Color(0xFFD6E4F0), Color(0xFF1B2838), Color(0xFF1B2838), Color(0xFF66C0F4)),
    BrandSignature(listOf("microsoft.com", "outlook", "live.com", "microsoft"), "MS", Color(0xFFD8ECFA), Color(0xFF005A9E), Color(0xFF163853), Color(0xFF7CC4FA)),
    BrandSignature(listOf("amazon.", "aws.amazon", "amazon"), "AZ", Color(0xFFFFEBD6), Color(0xFF8C4A00), Color(0xFF472A0A), Color(0xFFFFB86B)),
    BrandSignature(listOf("discord.com", "discord"), "DC", Color(0xFFE3E5FC), Color(0xFF3E49B8), Color(0xFF2B3063), Color(0xFFB5BCFF)),
    BrandSignature(listOf("twitter.com", "x.com"), "X", Color(0xFFE5E7EB), Color(0xFF111827), Color(0xFF27272A), Color(0xFFF4F4F5)),
    BrandSignature(listOf("reddit.com", "reddit"), "RD", Color(0xFFFFE4DC), Color(0xFFB5330A), Color(0xFF4D1E12), Color(0xFFFF9B7D)),
    BrandSignature(listOf("netflix.com", "netflix"), "NF", Color(0xFFFCE0E2), Color(0xFFB3141F), Color(0xFF4C1419), Color(0xFFFF8F96)),
    BrandSignature(listOf("spotify.com", "spotify"), "SP", Color(0xFFD9F3E2), Color(0xFF126E35), Color(0xFF133B22), Color(0xFF6EE79A)),
    BrandSignature(listOf("paypal.com", "paypal"), "PP", Color(0xFFD9E8FA), Color(0xFF003087), Color(0xFF132D54), Color(0xFF8CC2FF)),
    BrandSignature(listOf("stripe.com", "stripe"), "SR", Color(0xFFE6E3FC), Color(0xFF463BB5), Color(0xFF2D2761), Color(0xFFBDB6FF)),
    BrandSignature(listOf("cloudflare.com", "cloudflare"), "CF", Color(0xFFFFE8D6), Color(0xFFA84900), Color(0xFF4B260A), Color(0xFFFFB074)),
    BrandSignature(listOf("proton.me", "protonmail", "proton"), "PM", Color(0xFFE9E2FC), Color(0xFF5235A8), Color(0xFF32235E), Color(0xFFC9B8FF)),
    BrandSignature(listOf("telegram.org", "t.me", "telegram"), "TG", Color(0xFFD8EFFB), Color(0xFF006494), Color(0xFF12394D), Color(0xFF7FD1FA)),
    BrandSignature(listOf("slack.com", "slack"), "SL", Color(0xFFF5E0F0), Color(0xFF611F69), Color(0xFF421C47), Color(0xFFE8A7ED)),
    BrandSignature(listOf("notion.so", "notion"), "N", Color(0xFFEAEAE6), Color(0xFF262624), Color(0xFF2E2E2B), Color(0xFFECECE7)),
    BrandSignature(listOf("figma.com", "figma"), "FG", Color(0xFFFCE2EB), Color(0xFF9C2550), Color(0xFF4B192B), Color(0xFFFF9EC0)),
    BrandSignature(listOf("linkedin.com", "linkedin"), "IN", Color(0xFFD8E8F8), Color(0xFF0A4E8C), Color(0xFF133452), Color(0xFF84C2FA)),
    BrandSignature(listOf("instagram.com", "instagram"), "IG", Color(0xFFFCE2EE), Color(0xFFA6245E), Color(0xFF4E1932), Color(0xFFFF9EC9)),
    BrandSignature(listOf("facebook.com", "meta.com", "facebook"), "FB", Color(0xFFDCE8FC), Color(0xFF1652B3), Color(0xFF19325C), Color(0xFF8AB8FF)),
    BrandSignature(listOf("weixin", "wechat", "qq.com"), "WX", Color(0xFFD9F3E0), Color(0xFF077D3B), Color(0xFF123D24), Color(0xFF6CE69C)),
    BrandSignature(listOf("alipay.com", "alipay"), "AL", Color(0xFFD6EAFC), Color(0xFF0A66C2), Color(0xFF123659), Color(0xFF7CC2FF)),
    BrandSignature(listOf("taobao.com", "tmall.com", "taobao"), "TB", Color(0xFFFFE5D6), Color(0xFFB54100), Color(0xFF4F220B), Color(0xFFFFA575)),
    BrandSignature(listOf("bilibili.com", "bilibili"), "BL", Color(0xFFFDE2EC), Color(0xFFAD3162), Color(0xFF4D1C30), Color(0xFFFF9EC3)),
    BrandSignature(listOf("zhihu.com", "zhihu"), "ZH", Color(0xFFD8EAFC), Color(0xFF0057B8), Color(0xFF123359), Color(0xFF80C0FF)),
    BrandSignature(listOf("visa"), "VI", Color(0xFFDCE4FA), Color(0xFF1A368A), Color(0xFF192957), Color(0xFF9BB4FF)),
    BrandSignature(listOf("mastercard"), "MC", Color(0xFFFFE6D6), Color(0xFFA83E00), Color(0xFF4D2109), Color(0xFFFFA978)),
    BrandSignature(listOf("gitlab.com", "gitlab"), "GL", Color(0xFFFFE6DA), Color(0xFFB03F10), Color(0xFF4D210F), Color(0xFFFFA580)),
)

private val TONAL_MONOGRAM_LIGHT = listOf(
    Color(0xFFD8ECEA) to Color(0xFF0E4D4B),
    Color(0xFFDFE4F9) to Color(0xFF283A7A),
    Color(0xFFF4E3D6) to Color(0xFF6E3B16),
    Color(0xFFF5DFEA) to Color(0xFF732A4E),
    Color(0xFFE0ECDA) to Color(0xFF2A5722),
    Color(0xFFE8E1F7) to Color(0xFF49327A),
)

private val TONAL_MONOGRAM_DARK = listOf(
    Color(0xFF1B3B3A) to Color(0xFF96DDD8),
    Color(0xFF253054) to Color(0xFFB7C4FF),
    Color(0xFF472C19) to Color(0xFFF2BC94),
    Color(0xFF4B2237) to Color(0xFFF5B2D1),
    Color(0xFF233B1F) to Color(0xFFAAD99C),
    Color(0xFF33264F) to Color(0xFFCDBBFF),
)

/**
 * Unified entry avatar composable implementing the 4-tier resolution order:
 * 1. KeePass custom icon bytes (direct [customIconBytes] or via [LocalVetraCustomIconLoader] + [iconKey])
 * 2. Offline installed Android app icon (`androidapp://`) or brand matcher ([OFFLINE_BRAND_CATALOG])
 * 3. Privacy-first HTTPS [FaviconFetcher] (when [faviconEnabled] is true and a valid URL exists)
 * 4. Deterministic low-saturation tonal monogram (or [fallbackIcon] for specialized entry types)
 */
@Composable
fun VetraEntryAvatar(
    title: String,
    modifier: Modifier = Modifier,
    urls: List<String> = emptyList(),
    iconKey: String? = null,
    customIconBytes: ByteArray? = null,
    fallbackIcon: ImageVector? = null,
    faviconEnabled: Boolean = LocalVetraFaviconEnabled.current,
    size: Dp = 44.dp,
    cornerRadius: Dp = 14.dp,
) {
    val context = LocalContext.current
    val customIconLoader = LocalVetraCustomIconLoader.current
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f

    val customUuid = remember(iconKey) {
        iconKey?.takeIf { it.isNotBlank() && it.toIntOrNull() == null }
    }
    val primaryUrl = remember(urls) {
        urls.firstOrNull { it.isNotBlank() && !it.startsWith("androidapp://", ignoreCase = true) }
    }
    val androidAppPkg = remember(urls) {
        urls.firstOrNull { it.startsWith("androidapp://", ignoreCase = true) }
            ?.substringAfter("://")
            ?.substringBefore('/')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    val cacheKey = remember(customUuid, customIconBytes, androidAppPkg, primaryUrl, faviconEnabled) {
        when {
            customIconBytes != null && customIconBytes.isNotEmpty() -> "bytes:${customIconBytes.contentHashCode()}"
            customUuid != null -> "custom:$customUuid"
            androidAppPkg != null -> "app:$androidAppPkg"
            faviconEnabled && primaryUrl != null -> "fav:$primaryUrl"
            else -> null
        }
    }

    var resolvedBitmap by remember(cacheKey) {
        mutableStateOf(cacheKey?.let { AvatarBitmapCache.cache.get(it) })
    }

    LaunchedEffect(cacheKey, customIconLoader) {
        if (cacheKey == null || resolvedBitmap != null) return@LaunchedEffect
        val decoded: ImageBitmap? = withContext(Dispatchers.IO) {
            val rawBytes = when {
                customIconBytes != null && customIconBytes.isNotEmpty() -> customIconBytes
                customUuid != null -> runCatching { customIconLoader?.invoke(customUuid) }.getOrNull()
                else -> null
            }
            if (rawBytes != null && rawBytes.isNotEmpty()) {
                return@withContext runCatching {
                    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)?.asImageBitmap()
                }.getOrNull()
            }
            if (androidAppPkg != null) {
                val appBmp = runCatching {
                    InstalledIconCatalog(context.applicationContext).loadAppIconBitmap(androidAppPkg, sizePx = 96)
                }.getOrNull()
                if (appBmp != null) return@withContext appBmp.asImageBitmap()
            }
            if (faviconEnabled && primaryUrl != null) {
                val favBytes = runCatching {
                    FaviconFetcher(context.applicationContext).fetchFaviconBytes(primaryUrl, enabled = true)
                }.getOrNull()
                if (favBytes != null && favBytes.isNotEmpty()) {
                    return@withContext runCatching {
                        BitmapFactory.decodeByteArray(favBytes, 0, favBytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
            }
            null
        }
        if (decoded != null) {
            AvatarBitmapCache.cache.put(cacheKey, decoded)
            resolvedBitmap = decoded
        }
    }

    val matchedBrand = remember(title, urls) {
        matchOfflineBrand(title, urls)
    }

    val shape = RoundedCornerShape(cornerRadius)
    val (bgColor, fgColor) = remember(matchedBrand, title, isDark) {
        if (matchedBrand != null) {
            if (isDark) matchedBrand.darkBg to matchedBrand.darkFg
            else matchedBrand.lightBg to matchedBrand.lightFg
        } else {
            val palette = if (isDark) TONAL_MONOGRAM_DARK else TONAL_MONOGRAM_LIGHT
            val seed = title.trim().lowercase(Locale.ROOT).hashCode()
            palette[(seed and Int.MAX_VALUE) % palette.size]
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(if (resolvedBitmap != null) scheme.surfaceContainerHigh else bgColor),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = resolvedBitmap
        when {
            bmp != null -> {
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                        .clip(RoundedCornerShape((cornerRadius - 3.dp).coerceAtLeast(4.dp))),
                )
            }
            matchedBrand != null -> {
                Text(
                    text = matchedBrand.monogram,
                    style = if (size >= 48.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = fgColor,
                )
            }
            fallbackIcon != null -> {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(size * 0.5f),
                )
            }
            else -> {
                val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "V"
                Text(
                    text = letter,
                    style = if (size >= 48.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor,
                )
            }
        }
    }
}

private fun matchOfflineBrand(title: String, urls: List<String>): BrandSignature? {
    val haystack = buildString {
        append(title.lowercase(Locale.ROOT))
        urls.forEach { url ->
            append(' ')
            append(url.lowercase(Locale.ROOT))
        }
    }
    if (haystack.isBlank()) return null
    return OFFLINE_BRAND_CATALOG.firstOrNull { brand ->
        brand.keywords.any { kw -> kw in haystack }
    }
}
