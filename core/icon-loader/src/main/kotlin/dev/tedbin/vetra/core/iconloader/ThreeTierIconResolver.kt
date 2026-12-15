package dev.tedbin.vetra.core.iconloader

import android.content.Context
import android.graphics.Bitmap
import java.util.Locale

enum class OfflineMatchSource {
    DOMAIN,
    PACKAGE_NAME,
    TITLE,
}

data class IconResolveRequest(
    val rawUrls: List<String> = emptyList(),
    val allowOnlineFaviconFetch: Boolean = false,
    val sizePx: Int = 96,
    val onCacheToKdbxCustomIcon: ((host: String, imageBytes: ByteArray) -> String?)? = null,
    val title: String? = null,
    val customIconUuid: String? = null,
    val customIconBytes: ByteArray? = null,
    val packageName: String? = null,
)

sealed interface ResolvedIcon {
    val tier: Int

    /** Tier 1: KDBX embedded custom icon bytes. */
    data class CustomIcon(
        val uuid: String?,
        val imageBytes: ByteArray,
    ) : ResolvedIcon {
        override val tier: Int = 1

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is CustomIcon) return false
            return uuid == other.uuid && imageBytes.contentEquals(other.imageBytes)
        }

        override fun hashCode(): Int = 31 * (uuid?.hashCode() ?: 0) + imageBytes.contentHashCode()
    }

    /** Tier 2: Offline curated brand vector icon (matched by URL domain, package name, or title). */
    data class OfflineVector(
        val spec: OfflineVectorIconSpec,
        val matchedHost: String,
        val matchSource: OfflineMatchSource = OfflineMatchSource.DOMAIN,
    ) : ResolvedIcon {
        override val tier: Int = 2
    }

    /** Tier 3: Locally installed Android app icon (`android://` or `androidapp://`). */
    data class InstalledApp(
        val packageName: String,
        val appLabel: String?,
        val iconBitmap: Bitmap?,
    ) : ResolvedIcon {
        override val tier: Int = 3
    }

    /** Tier 4: User-enabled local cached HTTPS Favicon (strictly opt-in, default false). */
    data class OnlineFavicon(
        val host: String,
        val imageBytes: ByteArray,
        val kdbxCustomIconUuid: String? = null,
    ) : ResolvedIcon {
        override val tier: Int = 4

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is OnlineFavicon) return false
            return host == other.host &&
                kdbxCustomIconUuid == other.kdbxCustomIconUuid &&
                imageBytes.contentEquals(other.imageBytes)
        }

        override fun hashCode(): Int {
            var result = host.hashCode()
            result = 31 * result + imageBytes.contentHashCode()
            result = 31 * result + (kdbxCustomIconUuid?.hashCode() ?: 0)
            return result
        }
    }

    /** Tier 5: Single-character low-saturation Monogram fallback (never 2-letter text blocks). */
    data class Monogram(
        val character: String,
        val seed: String,
    ) : ResolvedIcon {
        override val tier: Int = 5
    }

    data object None : ResolvedIcon {
        override val tier: Int = 0
    }
}

/**
 * Five-tier offline-first icon resolution engine (zero implicit network):
 * - Tier 1 (100% offline): KDBX embedded custom icon (`customIconBytes` or `customIconUuid`).
 * - Tier 2 (100% offline): Embedded curated brand vector catalog matched by URL domain,
 *   Android package name, or entry title.
 * - Tier 3 (100% offline): Locally installed Android app icon (`android://` & `androidapp://`).
 * - Tier 4 (explicit opt-in only, default `false`): Local cached HTTPS Favicon with optional
 *   KDBX custom-icon persistence callback. Zero implicit network requests.
 * - Tier 5 (100% offline): Single-character low-saturation Monogram (when [IconResolveRequest.title]
 *   is provided; otherwise [ResolvedIcon.None]).
 */
class ThreeTierIconResolver(
    private val installedAppLookup: (packageName: String, sizePx: Int) -> InstalledAppInfo?,
    private val onlineFaviconFetcher: suspend (rawUrl: String, allowOnlineFetch: Boolean) -> ByteArray?,
    private val defaultAllowOnlineFaviconFetch: Boolean = false,
    private val customIconLookup: ((uuid: String) -> ByteArray?)? = null,
) : IconLoader {

    constructor(
        context: Context,
        installedCatalog: InstalledIconCatalog = InstalledIconCatalog(context),
        faviconFetcher: FaviconFetcher = FaviconFetcher(context),
        customIconLookup: ((uuid: String) -> ByteArray?)? = null,
    ) : this(
        installedAppLookup = { pkg, sizePx -> installedCatalog.loadAppInfo(pkg, sizePx) },
        onlineFaviconFetcher = { rawUrl, allow -> faviconFetcher.fetchFaviconBytes(rawUrl, allow) },
        customIconLookup = customIconLookup,
    )

    suspend fun resolve(request: IconResolveRequest): ResolvedIcon {
        val cleanedUrls = request.rawUrls.map { it.trim() }.filter { it.isNotEmpty() }
        val resolvedPkg = request.packageName?.trim()?.takeIf { it.isNotEmpty() }
            ?: InstalledIconCatalog.extractPackageFromUrls(cleanedUrls)

        // Tier 1: KDBX embedded custom icon — 100% offline
        val customBytes = when {
            request.customIconBytes != null && request.customIconBytes.isNotEmpty() -> request.customIconBytes
            !request.customIconUuid.isNullOrBlank() && request.customIconUuid.toIntOrNull() == null ->
                runCatching { customIconLookup?.invoke(request.customIconUuid.trim()) }.getOrNull()
                    ?.takeIf { it.isNotEmpty() }
            else -> null
        }
        if (customBytes != null) {
            return ResolvedIcon.CustomIcon(
                uuid = request.customIconUuid?.trim()?.takeIf { it.isNotEmpty() },
                imageBytes = customBytes,
            )
        }

        // Tier 2: Offline curated brand vector icon (URL domain -> package name -> entry title)
        for (url in cleanedUrls) {
            val host = OfflineVectorIconCatalog.extractHost(url) ?: continue
            val spec = OfflineVectorIconCatalog.matchHost(host)
            if (spec != null) {
                return ResolvedIcon.OfflineVector(
                    spec = spec,
                    matchedHost = host,
                    matchSource = OfflineMatchSource.DOMAIN,
                )
            }
        }
        if (resolvedPkg != null) {
            val pkgSpec = OfflineVectorIconCatalog.matchPackageName(resolvedPkg)
            if (pkgSpec != null) {
                return ResolvedIcon.OfflineVector(
                    spec = pkgSpec,
                    matchedHost = resolvedPkg,
                    matchSource = OfflineMatchSource.PACKAGE_NAME,
                )
            }
        }
        val titleTrimmed = request.title?.trim()?.takeIf { it.isNotEmpty() }
        if (titleTrimmed != null) {
            val titleSpec = OfflineVectorIconCatalog.matchTitle(titleTrimmed)
            if (titleSpec != null) {
                return ResolvedIcon.OfflineVector(
                    spec = titleSpec,
                    matchedHost = titleTrimmed,
                    matchSource = OfflineMatchSource.TITLE,
                )
            }
        }

        // Tier 3: Locally installed Android app icon — 100% offline
        if (resolvedPkg != null) {
            val appInfo = runCatching { installedAppLookup(resolvedPkg, request.sizePx) }.getOrNull()
            if (appInfo != null) {
                return ResolvedIcon.InstalledApp(
                    packageName = appInfo.packageName,
                    appLabel = appInfo.appLabel,
                    iconBitmap = appInfo.iconBitmap,
                )
            }
        }

        // Tier 4: User-enabled local cached Favicon — strictly opt-in (`allowOnlineFaviconFetch == true`)
        if (request.allowOnlineFaviconFetch) {
            for (url in cleanedUrls) {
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
        }

        // Tier 5: Single-character low-saturation Monogram when title is available
        if (titleTrimmed != null) {
            return ResolvedIcon.Monogram(
                character = extractSingleMonogramChar(titleTrimmed),
                seed = titleTrimmed.lowercase(Locale.ROOT),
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
            is ResolvedIcon.CustomIcon -> resolved.uuid?.let { "custom:$it" } ?: "custom:embedded"
            is ResolvedIcon.OfflineVector -> "offline-vector://${resolved.spec.id}"
            is ResolvedIcon.InstalledApp -> "androidapp://${resolved.packageName}"
            is ResolvedIcon.OnlineFavicon ->
                resolved.kdbxCustomIconUuid?.let { "custom:$it" } ?: "https://${resolved.host}/favicon.ico"
            is ResolvedIcon.Monogram, ResolvedIcon.None -> null
        }
    }

    companion object {
        /**
         * Extracts a single uppercase character for Tier 5 monogram fallback.
         * Never returns a 2-letter abbreviation.
         */
        fun extractSingleMonogramChar(title: String?): String {
            val trimmed = title?.trim().orEmpty()
            if (trimmed.isEmpty()) return "V"
            val ch = trimmed.firstOrNull { it.isLetterOrDigit() } ?: trimmed.first()
            return ch.toString().uppercase(Locale.ROOT).take(1)
        }
    }
}
