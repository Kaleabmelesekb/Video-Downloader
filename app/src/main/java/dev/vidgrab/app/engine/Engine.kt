package dev.vidgrab.app.engine

import android.app.Application
import android.content.Context
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.MediaInfo
import dev.vidgrab.app.data.Prefs
import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** The download engine: yt-dlp with its own Python and ffmpeg, which knows how to read about a thousand sites. */
object Engine {
    val ready = MutableStateFlow(false)
    val failure = MutableStateFlow<String?>(null)
    val version = MutableStateFlow<String?>(null)
    @Volatile private var aria = true
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cache = HashMap<String, Pair<Long, MediaInfo>>()
    private val inflight = HashMap<String, Deferred<MediaInfo>>()
    private val rawCache = HashMap<String, Pair<Long, String>>()
    /** Links whose addresses were already tried with a real request and accepted. */
    private val verified = HashSet<String>()

    fun init(app: Application) {
        // Unpacking the engine takes a few seconds the first time, so it is done off the main thread.
        thread(name = "engine-init") {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                try { Aria2c.getInstance().init(app) } catch (_: Throwable) { aria = false }
                version.value = try { YoutubeDL.version(app) } catch (_: Throwable) { null }
                ready.value = true
                maybeUpdate(app)
            } catch (t: Throwable) {
                failure.value = t.message ?: t.toString()
            }
        }
    }

    /** The sites change often, and so does the engine: once a day it fetches its newest version. */
    private fun maybeUpdate(app: Application) {
        val day = 24L * 3600_000
        if (System.currentTimeMillis() - Prefs.lastEngineUpdate.v < day) return
        try {
            YoutubeDL.getInstance().updateYoutubeDL(app)
            Prefs.lastEngineUpdate.v = System.currentTimeMillis()
            version.value = YoutubeDL.version(app)
        } catch (_: Throwable) {
        }
    }

    /** Fetches the newest engine now. Returns a sentence about how it went. */
    suspend fun update(ctx: Context): String = withContext(Dispatchers.IO) {
        try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(ctx)
            Prefs.lastEngineUpdate.v = System.currentTimeMillis()
            version.value = YoutubeDL.version(ctx)
            if (status?.name == "ALREADY_UP_TO_DATE") "The engine is already up to date." else "The engine was updated."
        } catch (t: Throwable) {
            "Could not update: " + Parse.friendlyError(t.message)
        }
    }

    private suspend fun awaitReady() {
        failure.value?.let { throw IllegalStateException("The download engine could not start: $it") }
        withTimeout(60_000) { ready.first { it || failure.value != null } }
        failure.value?.let { throw IllegalStateException("The download engine could not start: $it") }
    }

    /**
     * Finds out what a link is: how long, what qualities, or what a playlist holds. Answers seen in the last half hour
     * come back at once, and asking twice for the same link while it is being read shares the one reading.
     */
    suspend fun analyze(url: String): MediaInfo {
        synchronized(this) {
            cache[url]?.let { (at, info) -> if (System.currentTimeMillis() - at < 30 * 60_000L) return info }
        }
        val job = synchronized(this) {
            inflight.getOrPut(url) {
                scope.async {
                    try {
                        val info = read(url)
                        synchronized(this@Engine) { cache[url] = System.currentTimeMillis() to info }
                        info
                    } finally {
                        synchronized(this@Engine) { inflight.remove(url) }
                    }
                }
            }
        }
        return job.await()
    }

    /** What was read for [url] recently, if anything. */
    fun cachedInfo(url: String): MediaInfo? = synchronized(this) {
        cache[url]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000L }?.second
    }

    /** The engine's full answer for [url] if it was read in the last 20 minutes (the picture and sound addresses expire). */
    fun rawJson(url: String): String? = synchronized(this) {
        rawCache[url]?.takeIf { System.currentTimeMillis() - it.first < 20 * 60_000L }?.second
    }

    /** True when the address answers a one-byte request the way the player would ask it. Other sites are taken as they are. */
    private fun reachable(spec: Parse.StreamSpec): Boolean {
        fun ok(u: String): Boolean {
            if (!u.contains("googlevideo.com")) return true
            return try {
                val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                spec.headers.forEach { (k, v) -> if (!k.equals("Accept-Encoding", true)) c.setRequestProperty(k, v) }
                c.setRequestProperty("Range", "bytes=0-1")
                val code = c.responseCode
                c.disconnect()
                code == 200 || code == 206
            } catch (_: Throwable) {
                false
            }
        }
        return ok(spec.url) && (spec.audioUrl == null || ok(spec.audioUrl))
    }

    private val previewClients = listOf("ios", "tv", "mweb", "web_safari")

    /**
     * Something to play before downloading. The address from the first reading is tried with a one-byte request;
     * if YouTube refuses it (403), other YouTube clients are asked in turn until one is accepted. Null if none is.
     */
    suspend fun previewStream(url: String, skipFirst: Boolean = false): Parse.StreamSpec? = withContext(Dispatchers.IO) {
        if (!skipFirst) {
            rawJson(url)?.let { raw ->
                val spec = Parse.pickStream(raw)
                if (spec != null && (url in verified || reachable(spec))) return@withContext spec
                if (spec != null && !isYoutube(url)) return@withContext spec
            }
        }
        if (!isYoutube(url)) return@withContext null
        awaitReady()
        for (client in previewClients) {
            try {
                val req = YoutubeDLRequest(url)
                req.addOption("-J")
                req.addOption("--no-playlist")
                req.addOption("--no-warnings")
                req.addOption("--socket-timeout", "15")
                req.addOption("--extractor-args", "youtube:player_client=$client;skip=translated_subs")
                val resp = withTimeout(60_000) { YoutubeDL.getInstance().execute(req) }
                val spec = Parse.pickStream(resp.out)
                if (spec != null && reachable(spec)) return@withContext spec
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
        null
    }

    private fun isYoutube(url: String) = url.contains("youtube.com") || url.contains("youtu.be")

    private suspend fun read(url: String): MediaInfo {
        // YouTube: ask it directly (under a second). The engine's own reading is the backup if YouTube does not hand out addresses.
        val id = if (isYoutube(url) && !Prefs.embedSubs.v) Parse.youtubeId(url) else null
        if (id != null && !Parse.looksLikePlaylist(url)) {
            try {
                val json = withContext(Dispatchers.IO) { withTimeout(10_000) { Innertube.playerInfo(id) } }
                val spec = Parse.pickStream(json)
                if (spec != null && withContext(Dispatchers.IO) { reachable(spec) }) {
                    val info = Parse.info(json, url)
                    synchronized(this) { rawCache[url] = System.currentTimeMillis() to json; verified.add(url) }
                    return info
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
        awaitReady()
        // YouTube's "android_vr" way in needs no puzzle solving, so it answers much faster; if it is refused, the normal way.
        return if (isYoutube(url)) {
            try { extract(url, fast = true) } catch (e: CancellationException) { throw e } catch (_: Throwable) { extract(url, fast = false) }
        } else extract(url, fast = false)
    }

    private suspend fun extract(url: String, fast: Boolean): MediaInfo {
        val req = YoutubeDLRequest(url)
        req.addOption("-J")
        req.addOption("--flat-playlist")
        req.addOption("--no-warnings")
        req.addOption("--socket-timeout", "15")
        if (isYoutube(url)) req.addOption("--extractor-args", if (fast) "youtube:player_client=android_vr;skip=translated_subs" else "youtube:skip=translated_subs")
        if (Parse.needsNoPlaylist(url)) req.addOption("--no-playlist")
        try {
            val resp = withTimeout(90_000) { YoutubeDL.getInstance().execute(req) }
            val info = Parse.info(resp.out, url)
            if (!info.isPlaylist) synchronized(this) { rawCache[url] = System.currentTimeMillis() to resp.out }
            return info
        } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
            throw IllegalStateException("The site took too long to answer.")
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            throw IllegalStateException(Parse.friendlyError(t.message))
        }
    }

    /**
     * Searches YouTube: asked directly first (fast), and through the engine if that does not work. [params] is a filter
     * code for the direct way, such as most viewed this week.
     */
    suspend fun search(query: String, count: Int, params: String? = null): List<Entry> = withContext(Dispatchers.IO) {
        try {
            val direct = Innertube.search(query, params).ifEmpty { if (params != null) Innertube.search(query, null) else emptyList() }
            if (direct.isNotEmpty()) return@withContext direct.take(count)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        awaitReady()
        val req = YoutubeDLRequest("ytsearch$count:$query")
        req.addOption("-J")
        req.addOption("--flat-playlist")
        req.addOption("--no-warnings")
        req.addOption("--socket-timeout", "15")
        try {
            val resp = withTimeout(60_000) { YoutubeDL.getInstance().execute(req) }
            Parse.info(resp.out, query).entries
        } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
            throw IllegalStateException("The search took too long.")
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            throw IllegalStateException(Parse.friendlyError(t.message))
        }
    }

    /**
     * Downloads [url] into [dir] and returns the finished file. [processId] is how it can be stopped. Whatever was
     * already downloaded is kept in [dir], so running it again carries on where it stopped.
     */
    suspend fun download(
        url: String, choice: Choice, dir: File, processId: String, embedSubs: Boolean, fast: Boolean,
        onLine: (progress: Float, etaSec: Long, line: String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        awaitReady()
        dir.mkdirs()
        // Start from what was already read for this link (usually while the person was choosing), so nothing waits on the site again.
        var raw: String? = null
        if (!Parse.looksLikePlaylist(url)) {
            raw = rawJson(url) ?: try { analyze(url); rawJson(url) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
        }
        fun run(infoFile: String?) {
            val req = YoutubeDLRequest(url)
            for ((opt, arg) in Parse.options(choice, File(dir, "%(title)s.%(ext)s").absolutePath, embedSubs, fast = fast && aria, infoFile = infoFile)) {
                if (arg == null) req.addOption(opt) else req.addOption(opt, arg)
            }
            YoutubeDL.getInstance().execute(req, processId) { p, eta, line -> onLine(p, eta, line) }
        }
        if (raw != null) {
            val f = File(dir, "info.json")
            f.writeText(raw)
            try {
                run(f.absolutePath)
            } catch (t: Throwable) {
                val m = t.message.orEmpty()
                // The saved answer can go stale (the addresses in it expire): then read the site again.
                if (t is CancellationException || !(m.contains("403") || m.contains("410") || m.contains("expire", true) || m.contains("load-info", true))) throw t
                f.delete()
                run(null)
            }
        } else run(null)
        val media = setOf("mp4", "mkv", "webm", "mov", "m4v", "flv", "3gp", "ts", "mp3", "m4a", "opus", "ogg", "aac", "flac", "wav", "weba")
        dir.listFiles { f -> f.isFile && f.extension.lowercase() in media }?.maxByOrNull { it.length() }
            ?: throw IllegalStateException("The download finished but no file was made.")
    }

    fun cancel(processId: String) {
        try {
            YoutubeDL.getInstance().destroyProcessById(processId)
        } catch (_: Throwable) {
        }
    }
}
