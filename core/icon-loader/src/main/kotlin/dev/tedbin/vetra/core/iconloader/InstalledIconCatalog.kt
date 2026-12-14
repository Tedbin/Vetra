package dev.tedbin.vetra.core.iconloader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache

data class InstalledAppInfo(
    val packageName: String,
    val appLabel: String?,
    val iconBitmap: Bitmap?,
)

/**
 * Tier 1 offline icon resolver: reads native icons and display labels of locally installed
 * Android applications for `android://` and `androidapp://` URLs with a bounded LRU cache.
 * 100% offline; zero network access.
 */
class InstalledIconCatalog(
    private val context: Context,
    maxEntries: Int = 64,
) {
    private val iconCache = LruCache<String, Bitmap>(maxEntries.coerceAtLeast(8))
    private val labelCache = LruCache<String, String>(maxEntries.coerceAtLeast(8))

    fun loadAppIconBitmap(packageName: String, sizePx: Int = 96): Bitmap? {
        val clean = packageName.trim()
        if (clean.isEmpty()) return null
        iconCache.get(clean)?.let { return it }
        val drawable = runCatching {
            context.packageManager.getApplicationIcon(clean)
        }.getOrNull() ?: return null
        val bmp = drawableToBitmap(drawable, sizePx.coerceIn(32, 192))
        iconCache.put(clean, bmp)
        return bmp
    }

    fun loadAppLabel(packageName: String): String? {
        val clean = packageName.trim()
        if (clean.isEmpty()) return null
        labelCache.get(clean)?.let { return it }
        val label = runCatching {
            val appInfo = context.packageManager.getApplicationInfo(clean, 0)
            context.packageManager.getApplicationLabel(appInfo).toString().trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        labelCache.put(clean, label)
        return label
    }

    fun loadAppInfo(packageName: String, sizePx: Int = 96): InstalledAppInfo? {
        val clean = packageName.trim()
        if (clean.isEmpty()) return null
        val icon = loadAppIconBitmap(clean, sizePx)
        val label = loadAppLabel(clean)
        if (icon == null && label == null) return null
        return InstalledAppInfo(packageName = clean, appLabel = label, iconBitmap = icon)
    }

    fun extractAndroidAppPackage(urls: List<String>): String? = extractPackageFromUrls(urls)

    fun clear() {
        iconCache.evictAll()
        labelCache.evictAll()
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, sizePx, sizePx, true)
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    companion object {
        private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+)+$")

        fun extractPackageFromUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            val remainder = when {
                trimmed.startsWith("androidapp://", ignoreCase = true) ->
                    trimmed.substring("androidapp://".length)
                trimmed.startsWith("android://", ignoreCase = true) ->
                    trimmed.substring("android://".length)
                else -> return null
            }
            val candidate = remainder
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .trim()
            // Keep support for `android://<certHash>@<packageName>` KeePassDX/KeePass2Android syntax
            val pkg = candidate.substringAfter('@', candidate).trim()
            return pkg.takeIf { it.isNotEmpty() && PACKAGE_REGEX.matches(it) }
        }

        fun extractPackageFromUrls(urls: List<String>): String? {
            for (url in urls) {
                extractPackageFromUrl(url)?.let { return it }
            }
            return null
        }
    }
}
