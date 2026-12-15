package dev.vidgrab.app.sonara.player

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Preview pictures for the video list, kept in memory so scrolling back is instant. */
object VideoThumbs {
    private val cache = object : LruCache<Long, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }
    private val misses = HashSet<Long>()

    fun cached(id: Long): Bitmap? = cache.get(id)

    suspend fun load(context: Context, id: Long): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(id)?.let { return@withContext it }
        if (synchronized(misses) { id in misses }) return@withContext null
        val bmp = try {
            if (Build.VERSION.SDK_INT >= 29) {
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                context.contentResolver.loadThumbnail(uri, Size(480, 270), null)
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
            }
        } catch (_: Throwable) {
            null
        }
        if (bmp != null) cache.put(id, bmp) else synchronized(misses) { misses.add(id) }
        bmp
    }
}
