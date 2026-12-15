package dev.vidgrab.app.ui

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/** The headers (mostly the client's User-Agent) the site wants for the stream now being previewed. */
object StreamHeaders {
    @Volatile var headers: Map<String, String> = emptyMap()
}

/**
 * YouTube's servers refuse one long request for a whole file (the HTTP error 403), and want it in pieces, which is what
 * the download engine does too. This reads a googlevideo address a few megabytes at a time; anything else passes straight through.
 */
@OptIn(UnstableApi::class)
class ChunkedDataSource(private val inner: DataSource, private val chunkSize: Long = 4L * 1024 * 1024) : DataSource {
    private val unset = C.LENGTH_UNSET.toLong()
    private var chunked = false
    private lateinit var spec: DataSpec
    private var pos = 0L
    private var stop = unset
    private var asked = 0L
    private var got = 0L

    override fun addTransferListener(transferListener: TransferListener) {
        inner.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        chunked = dataSpec.uri.host.orEmpty().endsWith("googlevideo.com")
        if (!chunked) return inner.open(dataSpec)
        spec = dataSpec
        pos = dataSpec.position
        // The address carries the file's length ("clen"), which is how the end is known.
        val total = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull() ?: unset
        stop = if (dataSpec.length != unset) pos + dataSpec.length else total
        openChunk()
        return if (stop != unset) stop - pos else unset
    }

    private fun openChunk() {
        asked = if (stop != unset) minOf(chunkSize, stop - pos) else chunkSize
        got = 0
        inner.open(spec.buildUpon().setPosition(pos).setLength(asked).setHttpRequestHeaders(spec.httpRequestHeaders + StreamHeaders.headers).build())
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!chunked) return inner.read(buffer, offset, length)
        if (length == 0) return 0
        while (true) {
            val n = inner.read(buffer, offset, length)
            if (n != C.RESULT_END_OF_INPUT) {
                pos += n
                got += n
                return n
            }
            // This piece is done. If it was short, or the file's end was reached, that is all of it.
            if ((stop != unset && pos >= stop) || got < asked) return C.RESULT_END_OF_INPUT
            inner.close()
            openChunk()
        }
    }

    override fun getUri(): Uri? = inner.uri

    override fun getResponseHeaders(): Map<String, List<String>> = inner.responseHeaders

    override fun close() {
        inner.close()
    }
}

/** The player's usual way of building sources, plus one made of a picture and a sound given as "vgmerge://stream?v=...&a=...". */
@OptIn(UnstableApi::class)
class MergeAwareFactory private constructor(private val base: androidx.media3.exoplayer.source.DefaultMediaSourceFactory) :
    androidx.media3.exoplayer.source.MediaSource.Factory by base {
    constructor(dataSource: DataSource.Factory, extractors: androidx.media3.extractor.ExtractorsFactory) :
        this(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSource, extractors))

    override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): androidx.media3.exoplayer.source.MediaSource {
        val u = mediaItem.localConfiguration?.uri
        if (u != null && u.scheme == "vgmerge") {
            val v = u.getQueryParameter("v").orEmpty()
            val a = u.getQueryParameter("a").orEmpty()
            return androidx.media3.exoplayer.source.MergingMediaSource(
                base.createMediaSource(mediaItem.buildUpon().setUri(v).build()),
                base.createMediaSource(androidx.media3.common.MediaItem.fromUri(a)),
            )
        }
        return base.createMediaSource(mediaItem)
    }
}
