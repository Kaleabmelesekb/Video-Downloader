package dev.vidgrab.app.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Puts a finished file where the gallery, music and file apps can see it: Movies/Vidgrab or Music/Vidgrab. */
object Saver {
    class Saved(val uri: Uri, val name: String, val bytes: Long)

    fun mimeOf(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    suspend fun save(ctx: Context, file: File, kind: Kind): Saved {
        val mime = mimeOf(file.name)
        val audio = kind == Kind.Audio || mime.startsWith("audio/")
        if (Build.VERSION.SDK_INT >= 29) {
            val collection = if (audio) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, (if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES) + "/Vidgrab")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(collection, values) ?: throw IllegalStateException("Could not create the file in your storage.")
            try {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: throw IllegalStateException("Could not write the file.")
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (t: Throwable) {
                try { resolver.delete(uri, null, null) } catch (_: Throwable) {}
                throw t
            }
            return Saved(uri, file.name, file.length())
        }
        val dir = File(Environment.getExternalStoragePublicDirectory(if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES), "Vidgrab")
        dir.mkdirs()
        var target = File(dir, file.name)
        var n = 1
        while (target.exists()) target = File(dir, file.nameWithoutExtension + " (${n++})." + file.extension)
        file.copyTo(target)
        val uri = suspendCancellableCoroutine<Uri?> { cont ->
            MediaScannerConnection.scanFile(ctx, arrayOf(target.absolutePath), arrayOf(mime)) { _, u -> if (cont.isActive) cont.resume(u) }
        } ?: Uri.fromFile(target)
        return Saved(uri, target.name, target.length())
    }

    fun delete(ctx: Context, uri: String?) {
        if (uri == null) return
        try {
            val u = Uri.parse(uri)
            if (u.scheme == "file") File(u.path ?: return).delete() else ctx.contentResolver.delete(u, null, null)
        } catch (_: Throwable) {
        }
    }

    /** True when the saved file can still be opened (it may have been deleted in a file manager). */
    fun exists(ctx: Context, uri: String?): Boolean {
        if (uri == null) return false
        return try {
            ctx.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
        } catch (_: Throwable) {
            false
        }
    }
}
