package dev.vidgrab.app.engine

import android.app.Application
import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.MediaInfo
import dev.vidgrab.app.data.Prefs
import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** The download engine: yt-dlp with its own Python and ffmpeg, which knows how to read about a thousand sites. */
object Engine {
    val ready = MutableStateFlow(false)
    val failure = MutableStateFlow<String?>(null)
    val version = MutableStateFlow<String?>(null)

    fun init(app: Application) {
        // Unpacking the engine takes a few seconds the first time, so it is done off the main thread.
        thread(name = "engine-init") {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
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

    /** Finds out what a link is: how long, what qualities, or what a playlist holds. */
    suspend fun analyze(url: String): MediaInfo = withContext(Dispatchers.IO) {
        awaitReady()
        val req = YoutubeDLRequest(url)
        req.addOption("-J")
        req.addOption("--flat-playlist")
        req.addOption("--no-warnings")
        req.addOption("--socket-timeout", "20")
        if (Parse.needsNoPlaylist(url)) req.addOption("--no-playlist")
        try {
            val resp = withTimeout(120_000) { YoutubeDL.getInstance().execute(req) }
            Parse.info(resp.out, url)
        } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
            throw IllegalStateException("The site took too long to answer.")
        } catch (t: Throwable) {
            throw IllegalStateException(Parse.friendlyError(t.message))
        }
    }

    /**
     * Downloads [url] into [dir] and returns the finished file. [processId] is how it can be stopped. Whatever was
     * already downloaded is kept in [dir], so running it again carries on where it stopped.
     */
    suspend fun download(
        url: String, choice: Choice, dir: File, processId: String, embedSubs: Boolean,
        onLine: (progress: Float, etaSec: Long, line: String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        awaitReady()
        dir.mkdirs()
        val req = YoutubeDLRequest(url)
        for ((opt, arg) in Parse.options(choice, File(dir, "%(title)s.%(ext)s").absolutePath, embedSubs)) {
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
