package dev.tedbin.vetra.core.iconloader

import android.content.Context
import android.graphics.Bitmap

data class IconResolveRequest(
    val rawUrls: List<String>,
    val allowOnlineFaviconFetch: Boolean = false,
    val sizePx: Int = 96,
    val onCacheToKdbxCustomIcon: ((host: String, imageBytes: ByteArray) -> String?)? = null,
)

sealed interface ResolvedIcon {
    val tier: Int

    data class InstalledApp(
        val packageName: String,
        val appLabel: String?,
        val iconBitmap: Bitmap?,
    ) : ResolvedIcon {
        override val tier: Int = 1
    }

    data class OfflineVector(
        val spec: OfflineVectorIconSpec,
        val matchedHost: String,
    ) : ResolvedIcon {
        override val tier: Int = 2
    }

    data class OnlineFavicon(
        val host: String,
        val imageBytes: ByteArray,
        val kdbxCustomIconUuid: String? = null,
    ) : ResolvedIcon {
        override val tier: Int = 3
    }

    data object None : ResolvedIcon {
        override val tier: Int = 0
    }
}

/**
 * Three-tier offline-first icon resolution engine:
 * - Tier 1 (100% offline): `android://` & `androidapp://` -> locally installed app icon & label.
 * - Tier 2 (100% offline): embedded open-source vector icon catalog for major domains.
 * - Tier 3 (explicit opt-in only, default `false`): on-demand HTTPS Favicon fetch with optional
 *   KDBX custom-icon persistence callback. Zero implicit network requests.
 */
class ThreeTierIconResolver(
    private val installedAppLookup: (packageName: String, sizePx: Int) -> InstalledAppInfo?,
    private val onlineFaviconFetcher: suspend (rawUrl: String, allowOnlineFetch: Boolean) -> ByteArray?,
    private val defaultAllowOnlineFaviconFetch: Boolean = false,
) : IconLoader {

    constructor(
        context: Context,
        installedCatalog: InstalledIconCatalog = InstalledIconCatalog(context),
        faviconFetcher: FaviconFetcher = FaviconFetcher(context),
    ) : this(
        installedAppLookup = { pkg, sizePx -> installedCatalog.loadAppInfo(pkg, sizePx) },
        onlineFaviconFetcher = { rawUrl, allow -> faviconFetcher.fetchFaviconBytes(rawUrl, allow) },
    )

    suspend fun resolve(request: IconResolveRequest): ResolvedIcon {
        val cleaned = request.rawUrls.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return ResolvedIcon.None

        // Tier 1: Local installed Android app (`android://` or `androidapp://`) — 100% offline
        val androidPackage = InstalledIconCatalog.extractPackageFromUrls(cleaned)
        if (androidPackage != null) {
            val appInfo = runCatching { installedAppLookup(androidPackage, request.sizePx) }.getOrNull()
            if (appInfo != null) {
                return ResolvedIcon.InstalledApp(
                    packageName = appInfo.packageName,
                    appLabel = appInfo.appLabel,
                    iconBitmap = appInfo.iconBitmap,
                )
            }
        }

        // Tier 2: Embedded open-source offline vector icon catalog — 100% offline
        for (url in cleaned) {
            val host = OfflineVectorIconCatalog.extractHost(url) ?: continue
            val spec = OfflineVectorIconCatalog.matchHost(host)
            if (spec != null) {
                return ResolvedIcon.OfflineVector(spec = spec, matchedHost = host)
            }
        }

        // Tier 3: Online Favicon fetch — strictly opt-in (`allowOnlineFaviconFetch == true`)
        if (!request.allowOnlineFaviconFetch) {
            return ResolvedIcon.None
        }
        for (url in cleaned) {
            val safeHost = FaviconFetcher.extractSafeHttpsHost(url) ?: continue
            val bytes = onlineFaviconFetcher(url, true) ?: continue
            if (bytes.isEmpty() || bytes.size > FaviconFetcher.MAX_FAVICON_BYTES) continue
            if (!FaviconFetcher.looksLikeSupportedImage(bytes)) continue
            val cachedUuid = runCatching {
                request.onCacheToKdbxCustomIcon?.invoke(safeHost, bytes)
            }.getOrNull()
            return ResolvedIcon.OnlineFavicon(
                host = safeHost,
                imageBytes = bytes,
                kdbxCustomIconUuid = cachedUuid,
            )
        }
        return ResolvedIcon.None
    }

    override suspend fun resolveIconUri(domainOrPackage: String): String? {
        val resolved = resolve(
            IconResolveRequest(
                rawUrls = listOf(domainOrPackage),
                allowOnlineFaviconFetch = defaultAllowOnlineFaviconFetch,
            ),
        )
        return when (resolved) {
            is ResolvedIcon.InstalledApp -> "androidapp://${resolved.packageName}"
            is ResolvedIcon.OfflineVector -> "offline-vector://${resolved.spec.id}"
            is ResolvedIcon.OnlineFavicon ->
                resolved.kdbxCustomIconUuid?.let { "custom:$it" } ?: "https://${resolved.host}/favicon.ico"
            ResolvedIcon.None -> null
        }
    }
}
