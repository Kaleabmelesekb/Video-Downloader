package dev.vidgrab.app.sonara.player

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Album art for songs: the system thumbnail, then the album-art provider, then the picture inside the file. */
object ArtLoader {
    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 10).toInt().coerceAtLeast(4 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val misses = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun key(songId: Long, albumId: Long, size: Int) =
        (if (albumId > 0) "a$albumId" else "s$songId") + "_$size"

    fun cached(songId: Long, albumId: Long, size: Int): Bitmap? = cache.get(key(songId, albumId, size))

    suspend fun load(context: Context, songId: Long, albumId: Long, size: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            if (songId < 0) return@withContext null
            val k = key(songId, albumId, size)
            cache.get(k)?.let { return@withContext it }
            if (k in misses) return@withContext null
            val app = context.applicationContext
            val cr = app.contentResolver
            val songUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
            var bmp: Bitmap? = null
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    bmp = cr.loadThumbnail(songUri, Size(size, size), null)
                } catch (_: Throwable) {
                }
            }
            if (bmp == null && albumId > 0) {
                try {
                    val artUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
                    cr.openInputStream(artUri)?.use { bmp = decode(it.readBytes(), size) }
                } catch (_: Throwable) {
                }
            }
            if (bmp == null) {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(app, songUri)
                    r.embeddedPicture?.let { bmp = decode(it, size) }
                } catch (_: Throwable) {
                } finally {
                    try {
                        r.release()
                    } catch (_: Throwable) {
                    }
                }
            }
            val out = bmp
            if (out != null) cache.put(k, out) else misses.add(k)
            out
        }

    private fun decode(bytes: ByteArray, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    /**
     * Two colours for a backdrop. Covers usually sit on a flat background colour (mint, sand, grey), and that is the
     * colour a person sees first, so the top and bottom bands of the picture are averaged before any "vibrant" accent
     * (an orange swimsuit on a mint cover) is considered. Null if the picture has no usable colour.
     */
    suspend fun colors(bitmap: Bitmap): Pair<Int, Int>? = withContext(Dispatchers.Default) {
        try {
            val small = Bitmap.createScaledBitmap(bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap, 24, 24, true)
            fun band(y0: Int, y1: Int): Int {
                var r = 0L; var g = 0L; var b = 0L; var n = 0
                for (y in y0 until y1) for (x in 0 until 24) {
                    val c = small.getPixel(x, y)
                    r += android.graphics.Color.red(c); g += android.graphics.Color.green(c); b += android.graphics.Color.blue(c); n++
                }
                return android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
            }
            val top = band(0, 6)
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(top, hsv)
            if (hsv[1] >= 0.1f && hsv[2] >= 0.2f) {
                val second = android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + 16f) % 360f, hsv[1], hsv[2]))
                return@withContext top to second
            }
            val p = Palette.from(bitmap).maximumColorCount(16).generate()
            val main = p.getVibrantColor(p.getMutedColor(p.getDominantColor(0)))
            if (main == 0) return@withContext null
            val dark = p.getDarkMutedColor(p.getDarkVibrantColor(main))
            main to dark
        } catch (_: Throwable) {
            null
        }
    }
}
