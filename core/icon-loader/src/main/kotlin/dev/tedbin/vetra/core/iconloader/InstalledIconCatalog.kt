package dev.tedbin.vetra.core.iconloader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * Resolves installed Android application icons by package name (e.g. from `androidapp://`
 * URLs or Autofill targets) with a bounded in-memory LRU cache. Pure offline; zero network.
 */
class InstalledIconCatalog(
    private val context: Context,
    maxEntries: Int = 64,
) {
    private val cache = LruCache<String, Bitmap>(maxEntries.coerceAtLeast(8))

    fun loadAppIconBitmap(packageName: String, sizePx: Int = 96): Bitmap? {
        val clean = packageName.trim()
        if (clean.isEmpty()) return null
        cache.get(clean)?.let { return it }
        val drawable = runCatching {
            context.packageManager.getApplicationIcon(clean)
        }.getOrNull() ?: return null
        val bmp = drawableToBitmap(drawable, sizePx.coerceIn(32, 192))
        cache.put(clean, bmp)
        return bmp
    }

    fun extractAndroidAppPackage(urls: List<String>): String? {
        for (url in urls) {
            val trimmed = url.trim()
            if (trimmed.startsWith("androidapp://", ignoreCase = true)) {
                return trimmed.substringAfter("://").substringBefore('/').trim().takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    fun clear() {
        cache.evictAll()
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
}
