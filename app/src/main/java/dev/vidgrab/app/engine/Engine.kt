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

    private suspend fun read(url: String): MediaInfo {
        awaitReady()
        val req = YoutubeDLRequest(url)
        req.addOption("-J")
        req.addOption("--flat-playlist")
        req.addOption("--no-warnings")
        req.addOption("--socket-timeout", "15")
        req.addOption("--extractor-args", "youtube:skip=translated_subs")
        if (Parse.needsNoPlaylist(url)) req.addOption("--no-playlist")
        try {
            val resp = withTimeout(90_000) { YoutubeDL.getInstance().execute(req) }
            return Parse.info(resp.out, url)
        } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
            throw IllegalStateException("The site took too long to answer.")
        } catch (t: Throwable) {
            throw IllegalStateException(Parse.friendlyError(t.message))
        }
    }

    /** Searches YouTube from inside the app: [count] results with picture, length, channel and views. */
    suspend fun search(query: String, count: Int): List<Entry> = withContext(Dispatchers.IO) {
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
        val req = YoutubeDLRequest(url)
        for ((opt, arg) in Parse.options(choice, File(dir, "%(title)s.%(ext)s").absolutePath, embedSubs, fast = fast && aria)) {
            if (arg == null) req.addOption(opt) else req.addOption(opt, arg)
        }
        YoutubeDL.getInstance().execute(req, processId) { p, eta, line -> onLine(p, eta, line) }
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
