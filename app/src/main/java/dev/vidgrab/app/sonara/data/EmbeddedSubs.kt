package dev.vidgrab.app.sonara.data

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer

/**
 * Reads a subtitle track that is inside a video file into plain cues, so it can be shifted in time in both directions
 * like a loaded subtitle file. The player does not expose the cues of its own tracks ahead of time, so this reads them
 * straight from the container.
 */
object EmbeddedSubs {
    private fun isText(mime: String?): Boolean =
        mime != null && (mime.startsWith("text/") || mime == "application/x-subrip" || mime == "application/x-quicktime-tx3g" ||
            mime == "application/ttml+xml" || mime == "application/x-ass")

    /** [nth] counts only the text tracks, in file order, which is the order the track list shows them in. */
    fun extract(context: Context, uri: Uri, nth: Int): List<Cue> {
        val ex = MediaExtractor()
        try {
            if (uri.scheme == "http" || uri.scheme == "https") ex.setDataSource(uri.toString()) else ex.setDataSource(context, uri, null)
            val textTracks = (0 until ex.trackCount).filter { isText(ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)) }
            val index = textTracks.getOrNull(nth) ?: return emptyList()
            val mime = ex.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
            ex.selectTrack(index)
            val buf = ByteBuffer.allocate(1 shl 20)
            val raw = ArrayList<Pair<Long, String>>()
            while (true) {
                buf.clear()
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                val bytes = ByteArray(n)
                buf.position(0)
                buf.get(bytes, 0, n)
                raw += (ex.sampleTime / 1000) to decode(mime, bytes)
                ex.advance()
            }
            val out = ArrayList<Cue>()
            for ((i, e) in raw.withIndex()) {
                val (start, text) = e
                if (text.isBlank()) continue
                val next = raw.getOrNull(i + 1)?.first ?: Long.MAX_VALUE
                // The container gives no length, so a cue lasts about as long as it takes to read, up to the next one.
                val readable = (text.length * 70L).coerceIn(1500L, 7000L)
                out += Cue(start, minOf(next, start + readable).coerceAtLeast(start + 300), text.trim())
            }
            return out
        } catch (_: Throwable) {
            return emptyList()
        } finally {
            try {
                ex.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun decode(mime: String, bytes: ByteArray): String {
        var text = if (mime == "application/x-quicktime-tx3g" && bytes.size >= 2) {
            val len = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
            String(bytes, 2, len.coerceIn(0, bytes.size - 2), Charsets.UTF_8)
        } else {
            String(bytes, Charsets.UTF_8)
        }
        if (mime == "text/x-ssa" || mime == "application/x-ass" || Regex("^\\d+,\\d+,").containsMatchIn(text)) {
            // Matroska ASS: ReadOrder,Layer,Style,Name,MarginL,MarginR,MarginV,Effect,Text
            val parts = text.split(",", limit = 9)
            if (parts.size == 9) text = parts[8]
            text = text.replace(Regex("\\{[^}]*\\}"), "").replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
        }
        return text.replace(Regex("</?[a-zA-Z][^>]*>"), "")
    }
}
