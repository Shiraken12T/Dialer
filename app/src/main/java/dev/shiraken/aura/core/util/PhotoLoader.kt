package dev.shiraken.aura.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Small, dependency-free contact photo loader with an LRU memory cache sized to the heap. */
object PhotoLoader {
    private val cache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 16).toInt().coerceAtMost(24 * 1024 * 1024),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private fun key(uri: String, size: Int) = "$uri@$size"

    fun cached(uri: String?, size: Int): ImageBitmap? = uri?.let { cache.get(key(it, size)) }

    fun invalidate(uri: String) {
        cache.snapshot().keys.filter { it.startsWith("$uri@") }.forEach { cache.remove(it) }
    }

    suspend fun load(context: Context, uri: String, size: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(key(uri, size))?.let { return@withContext it }
        val bitmap: Bitmap? = runCatching {
            val parsed = Uri.parse(uri)
            if (parsed.scheme == "file" || parsed.scheme == null) {
                decodeFile(File(parsed.path ?: uri), size)
            } else {
                try {
                    context.contentResolver.loadThumbnail(parsed, Size(size, size), null)
                } catch (_: Exception) {
                    context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it) }
                }
            }
        }.getOrNull()
        bitmap?.asImageBitmap()?.also { cache.put(key(uri, size), it) }
    }

    private fun decodeFile(file: File, size: Int): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
