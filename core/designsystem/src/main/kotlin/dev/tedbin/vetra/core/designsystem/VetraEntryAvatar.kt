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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.tedbin.vetra.core.iconloader.CardNetworkCatalog
import dev.tedbin.vetra.core.iconloader.CardNetworkVectorSpec
import dev.tedbin.vetra.core.iconloader.FaviconFetcher
import dev.tedbin.vetra.core.iconloader.InstalledIconCatalog
import dev.tedbin.vetra.core.iconloader.OfflineVectorIconCatalog
import dev.tedbin.vetra.core.iconloader.OfflineVectorIconSpec
import dev.tedbin.vetra.core.iconloader.ThreeTierIconResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Semantic avatar sizing tokens (Single Source of Truth for entry & card avatars).
 */
object VetraAvatarTokens {
    val ListRowSize: Dp = 40.dp
    val ListRowCornerRadius: Dp = 10.dp
    val DetailHeroSize: Dp = 54.dp
    val DetailHeroCornerRadius: Dp = 14.dp
    val CompactTileSize: Dp = 36.dp
    val CompactTileCornerRadius: Dp = 10.dp
    val MinAvatarSize: Dp = 32.dp
}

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

private object OfflineVectorCache {
    val brandVectors = LruCache<String, ImageVector>(128)
    val cardNetworkVectors = LruCache<String, ImageVector>(16)

    fun brandVectorFor(spec: OfflineVectorIconSpec): ImageVector? {
        brandVectors.get(spec.id)?.let { return it }
        val built = runCatching {
            val nodes = PathParser().parsePathString(spec.vectorPathData).toNodes()
            ImageVector.Builder(
                name = "vetra_brand_${spec.id}",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).addPath(
                pathData = nodes,
                fill = SolidColor(Color.Black),
            ).build()
        }.getOrNull() ?: return null
        brandVectors.put(spec.id, built)
        return built
    }

    fun cardNetworkVectorFor(spec: CardNetworkVectorSpec): ImageVector? {
        cardNetworkVectors.get(spec.id)?.let { return it }
        val built = runCatching {
            val builder = ImageVector.Builder(
                name = "vetra_card_network_${spec.id}",
                defaultWidth = spec.viewportWidth.dp,
                defaultHeight = spec.viewportHeight.dp,
                viewportWidth = spec.viewportWidth,
                viewportHeight = spec.viewportHeight,
            )
            for (layer in spec.vectorPaths) {
                val nodes = PathParser().parsePathString(layer.pathData).toNodes()
                builder.addPath(
                    pathData = nodes,
                    fill = SolidColor(Color(layer.colorArgb)),
                )
            }
            builder.build()
        }.getOrNull() ?: return null
        cardNetworkVectors.put(spec.id, built)
        return built
    }
}

/** Clears all cached decrypted custom icons and favicons from memory on vault lock. */
fun clearVetraAvatarCache() {
    AvatarBitmapCache.cache.evictAll()
}

private val TONAL_MONOGRAM_LIGHT = listOf(
    Color(0xFFE0ECEB) to Color(0xFF1F4E4C),
    Color(0xFFE3E7F6) to Color(0xFF2D3E73),
    Color(0xFFF2E6DC) to Color(0xFF663F20),
    Color(0xFFF2E2EA) to Color(0xFF69314D),
    Color(0xFFE3ECE0) to Color(0xFF2F5428),
    Color(0xFFE9E3F5) to Color(0xFF4B3773),
)

private val TONAL_MONOGRAM_DARK = listOf(
    Color(0xFF264544) to Color(0xFFC4ECE8),
    Color(0xFF2F3B61) to Color(0xFFD2DCFA),
    Color(0xFF523926) to Color(0xFFF5D4B8),
    Color(0xFF542E42) to Color(0xFFF7CEE0),
    Color(0xFF2E4729) to Color(0xFFCCE8C4),
    Color(0xFF3E3159) to Color(0xFFDFD4F7),
)

/**
 * Unified entry avatar composable strictly enforcing the 5-tier offline-first fallback chain:
 * 1. KDBX embedded custom icon ([customIconBytes] or [LocalVetraCustomIconLoader] + [iconKey])
 * 2. Offline curated brand vector icon ([OfflineVectorIconCatalog] matched by URL domain, package name, or title)
 * 3. Locally installed Android app icon (`android://` or `androidapp://`)
 * 4. User-enabled local cached HTTPS Favicon (strictly opt-in via [faviconEnabled], default `false`)
 * 5. Single-character low-saturation Monogram (or [fallbackIcon] for specialized entry types; never 2-letter blocks)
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
    size: Dp = VetraAvatarTokens.ListRowSize,
    cornerRadius: Dp = VetraAvatarTokens.ListRowCornerRadius,
) {
    val context = LocalContext.current
    val customIconLoader = LocalVetraCustomIconLoader.current
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    val isOled = isDark && (LocalVetraOledPureBlack.current || scheme.surface == Color.Black)
    val resolvedSize = size.coerceAtLeast(VetraAvatarTokens.MinAvatarSize)

    val customUuid = remember(iconKey) {
        iconKey?.takeIf { it.isNotBlank() && it.toIntOrNull() == null }
    }

    val androidAppPkg = remember(urls) {
        InstalledIconCatalog.extractPackageFromUrls(urls)
    }
    val primaryUrl = remember(urls) {
        urls.firstOrNull {
            it.isNotBlank() &&
                !it.startsWith("androidapp://", ignoreCase = true) &&
                !it.startsWith("android://", ignoreCase = true)
        }
    }

    // Tier 2: Instant 100% offline curated brand vector lookup (domain -> package -> title)
    val matchedBrand = remember(title, urls, androidAppPkg) {
        OfflineVectorIconCatalog.matchEntry(
            title = title,
            urls = urls,
            packageName = androidAppPkg,
        )
    }
    val brandVector = remember(matchedBrand) {
        matchedBrand?.let { OfflineVectorCache.brandVectorFor(it) }
    }

    // Distinct tier-specific cache keys so Tier-3 app icons and Tier-4 favicons never collide
    // or pollute each other when faviconEnabled or primaryUrl changes.
    val tier1CacheKey = remember(customUuid, customIconBytes, customIconLoader) {
        when {
            customIconBytes != null && customIconBytes.isNotEmpty() ->
                "t1:bytes:${customIconBytes.contentHashCode()}"
            customUuid != null && customIconLoader != null ->
                "t1:custom:$customUuid"
            else -> null
        }
    }
    val tier3CacheKey = remember(matchedBrand, androidAppPkg) {
        if (matchedBrand == null && androidAppPkg != null) "t3:app:$androidAppPkg" else null
    }
    val tier4CacheKey = remember(matchedBrand, faviconEnabled, primaryUrl) {
        if (matchedBrand == null && faviconEnabled && primaryUrl != null) "t4:fav:$primaryUrl" else null
    }

    var resolvedBitmap by remember(tier1CacheKey, tier3CacheKey, tier4CacheKey) {
        val cached = tier1CacheKey?.let { AvatarBitmapCache.cache.get(it) }
            ?: tier3CacheKey?.let { AvatarBitmapCache.cache.get(it) }
            ?: tier4CacheKey?.let { AvatarBitmapCache.cache.get(it) }
        mutableStateOf(cached)
    }

    LaunchedEffect(
        tier1CacheKey,
        tier3CacheKey,
        tier4CacheKey,
        customIconLoader,
        matchedBrand,
        faviconEnabled,
        primaryUrl,
    ) {
        if (resolvedBitmap != null) return@LaunchedEffect
        if (tier1CacheKey == null && tier3CacheKey == null && tier4CacheKey == null) return@LaunchedEffect

        val resolved: Pair<String, ImageBitmap>? = withContext(Dispatchers.IO) {
            // Tier 1: KDBX embedded custom icon
            if (tier1CacheKey != null) {
                val rawBytes = when {
                    customIconBytes != null && customIconBytes.isNotEmpty() -> customIconBytes
                    customUuid != null -> runCatching { customIconLoader?.invoke(customUuid) }.getOrNull()
                    else -> null
                }
                if (rawBytes != null && rawBytes.isNotEmpty()) {
                    val bmp = runCatching {
                        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)?.asImageBitmap()
                    }.getOrNull()
                    if (bmp != null) return@withContext tier1CacheKey to bmp
                }
            }

            // If Tier 1 didn't produce a bitmap and Tier 2 exists, stop here (Tier 2 beats Tiers 3 & 4)
            if (matchedBrand != null) return@withContext null

            // Tier 3: Installed Android app icon (cached strictly under tier3CacheKey)
            if (tier3CacheKey != null && androidAppPkg != null) {
                val appBmp = runCatching {
                    InstalledIconCatalog(context.applicationContext)
                        .loadAppIconBitmap(androidAppPkg, sizePx = 96)
                }.getOrNull()
                if (appBmp != null) return@withContext tier3CacheKey to appBmp.asImageBitmap()
            }

            // Tier 4: User-enabled local cached Favicon (zero implicit network; cached strictly under tier4CacheKey)
            if (tier4CacheKey != null && faviconEnabled && primaryUrl != null) {
                val favBytes = runCatching {
                    FaviconFetcher(context.applicationContext)
                        .fetchFaviconBytes(primaryUrl, enabled = true)
                }.getOrNull()
                if (favBytes != null && favBytes.isNotEmpty()) {
                    val favBmp = runCatching {
                        BitmapFactory.decodeByteArray(favBytes, 0, favBytes.size)?.asImageBitmap()
                    }.getOrNull()
                    if (favBmp != null) return@withContext tier4CacheKey to favBmp
                }
            }
            null
        }
        if (resolved != null) {
            val (winningKey, bmp) = resolved
            AvatarBitmapCache.cache.put(winningKey, bmp)
            resolvedBitmap = bmp
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val surfaceHigh = scheme.surfaceContainerHigh
    val surfaceHighest = scheme.surfaceContainerHighest
    val onSurface = scheme.onSurface
    val (bgColor, fgColor) = remember(
        matchedBrand,
        title,
        isDark,
        isOled,
        surfaceHigh,
        surfaceHighest,
        onSurface,
    ) {
        if (matchedBrand != null) {
            resolveBrandContainerColors(
                brandColor = Color(matchedBrand.accentColorArgb),
                isDark = isDark,
                isOled = isOled,
                surfaceContainerHigh = surfaceHigh,
                surfaceContainerHighest = surfaceHighest,
                onSurface = onSurface,
            )
        } else {
            val palette = if (isDark) TONAL_MONOGRAM_DARK else TONAL_MONOGRAM_LIGHT
            val seed = title.trim().lowercase(Locale.ROOT).hashCode()
            val (tonalBg, tonalFg) = palette[(seed and Int.MAX_VALUE) % palette.size]
            if (isDark) {
                // Elevate fallback monogram container above Dark/OLED cards with high-contrast foreground
                val elevatedBase = if (isOled) surfaceHighest else surfaceHigh
                val resolvedBg = lerp(elevatedBase, tonalBg, 0.48f)
                val resolvedFg = lerp(onSurface, tonalFg, 0.45f)
                resolvedBg to resolvedFg
            } else {
                tonalBg to tonalFg
            }
        }
    }

    Box(
        modifier = modifier
            .size(resolvedSize)
            .clip(shape)
            .background(if (resolvedBitmap != null) scheme.surfaceContainerHigh else bgColor),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = resolvedBitmap
        when {
            // Tier 1 (KDBX custom icon), or Tier 3 (installed app) / Tier 4 (favicon) when Tier 2 absent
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
            // Tier 2: Offline curated brand vector emblem (never a 2-letter text square)
            brandVector != null -> {
                Icon(
                    imageVector = brandVector,
                    contentDescription = matchedBrand?.displayName,
                    tint = fgColor,
                    modifier = Modifier.size(resolvedSize * 0.54f),
                )
            }
            // Specialized entry-type vector fallback (e.g. secure note, passkey, card)
            fallbackIcon != null -> {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(resolvedSize * 0.5f),
                )
            }
            // Tier 5: Single-character low-saturation Monogram (strictly 1 character)
            else -> {
                val letter = ThreeTierIconResolver.extractSingleMonogramChar(title)
                Text(
                    text = letter,
                    style = if (resolvedSize >= 48.dp) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor,
                )
            }
        }
    }
}

/**
 * Renders an offline multi-color payment card network vector badge (Visa, Mastercard,
 * American Express, UnionPay, JCB, Discover) from [CardNetworkCatalog].
 */
@Composable
fun VetraCardNetworkBadge(
    spec: CardNetworkVectorSpec,
    modifier: Modifier = Modifier,
    width: Dp = 44.dp,
    height: Dp = 28.dp,
) {
    val vector = remember(spec.id) { OfflineVectorCache.cardNetworkVectorFor(spec) }
    if (vector != null) {
        Image(
            imageVector = vector,
            contentDescription = spec.displayName,
            contentScale = ContentScale.Fit,
            modifier = modifier.size(width = width, height = height),
        )
    }
}

/**
 * Convenience overload resolving a card network directly from card number / issuer hint.
 */
@Composable
fun VetraCardNetworkBadge(
    cardNumber: String?,
    networkHint: String? = null,
    modifier: Modifier = Modifier,
    width: Dp = 44.dp,
    height: Dp = 28.dp,
) {
    val spec = remember(cardNumber, networkHint) {
        CardNetworkCatalog.resolve(cardNumber = cardNumber, networkHint = networkHint)
    }
    if (spec != null) {
        VetraCardNetworkBadge(
            spec = spec,
            modifier = modifier,
            width = width,
            height = height,
        )
    }
}

private fun resolveBrandContainerColors(
    brandColor: Color,
    isDark: Boolean,
    isOled: Boolean,
    surfaceContainerHigh: Color,
    surfaceContainerHighest: Color,
    onSurface: Color,
): Pair<Color, Color> {
    val lum = brandColor.luminance()
    return if (isDark) {
        val base = if (isOled) surfaceContainerHighest else surfaceContainerHigh
        val bg = if (lum < 0.08f) {
            // Keep very dark brand containers (e.g. GitHub, Apple, Vercel) visibly elevated on Dark/OLED cards
            lerp(base, Color(0xFF323942), 0.45f)
        } else {
            lerp(base, brandColor, 0.26f)
        }
        val fg = when {
            lum < 0.12f -> lerp(brandColor, onSurface, 0.90f)
            lum < 0.30f -> lerp(brandColor, Color.White, 0.50f)
            else -> lerp(brandColor, Color.White, 0.22f)
        }
        bg to fg
    } else {
        val bg = if (lum > 0.65f) {
            lerp(Color.White, brandColor, 0.26f)
        } else {
            lerp(Color.White, brandColor, 0.14f)
        }
        val fg = if (lum > 0.55f) {
            lerp(brandColor, Color(0xFF1B1E23), 0.48f)
        } else {
            brandColor
        }
        bg to fg
    }
}
