package dev.vidgrab.app.engine

import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.Kind
import dev.vidgrab.app.data.MediaInfo
import org.json.JSONObject

/** Everything about reading the engine's answers and building its commands that needs no Android, so it can be tested. */
object Parse {
    private fun str(o: JSONObject, key: String): String = if (o.isNull(key)) "" else o.optString(key, "")

    private fun num(o: JSONObject, key: String): Long = if (o.isNull(key)) 0L else o.optDouble(key, 0.0).toLong()

    /** A link with both a video and a playlist in it means the video; a link that is only a playlist means the playlist. */
    fun needsNoPlaylist(url: String): Boolean =
        url.contains("list=") && (url.contains("v=") || url.contains("youtu.be/"))

    /** Reads what the engine printed for [url] (a single video, or a flat playlist). */
    fun info(json: String, url: String): MediaInfo {
        val o = JSONObject(json)
        val site = str(o, "extractor_key").ifBlank { str(o, "extractor") }
        val entriesJson = o.optJSONArray("entries")
        if (entriesJson != null && !o.has("formats")) {
            val entries = ArrayList<Entry>()
            for (i in 0 until entriesJson.length()) {
                val e = entriesJson.optJSONObject(i) ?: continue
                var u = str(e, "url").ifBlank { str(e, "webpage_url") }
                val id = str(e, "id")
                if (!u.startsWith("http") && id.isNotBlank() && str(e, "ie_key").equals("Youtube", true)) {
                    u = "https://www.youtube.com/watch?v=$id"
                }
                if (!u.startsWith("http")) continue
                val thumb = str(e, "thumbnail").ifBlank {
                    val t = e.optJSONArray("thumbnails")
                    if (t != null && t.length() > 0) str(t.optJSONObject(t.length() - 1) ?: JSONObject(), "url") else ""
                }
                entries.add(Entry(str(e, "title").ifBlank { u }, u, thumb.ifBlank { null }, num(e, "duration").toInt()))
            }
            val first = entries.firstOrNull()
            return MediaInfo(
                url = url, title = str(o, "title").ifBlank { "Playlist" }, thumbnail = first?.thumbnail,
                durationSec = 0, uploader = str(o, "uploader").ifBlank { str(o, "channel") }, site = site,
                heights = emptyList(), sizeByHeight = emptyMap(), audioSize = 0, entries = entries,
            )
        }

        // First the biggest sound-only file, so the picture sizes can include it.
        val formats = o.optJSONArray("formats")
        var audioSize = 0L
        if (formats != null) {
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val v = str(f, "vcodec")
                val a = str(f, "acodec")
                if ((v == "none" || v.isEmpty()) && a != "none") {
                    audioSize = maxOf(audioSize, num(f, "filesize").takeIf { it > 0 } ?: num(f, "filesize_approx"))
                }
            }
        }
        val sizes = HashMap<Int, Long>()
        if (formats != null) {
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val v = str(f, "vcodec")
                val a = str(f, "acodec")
                val h = if (f.isNull("height")) 0 else f.optInt("height", 0)
                if (v == "none" || v.isEmpty() || h <= 0) continue
                val own = num(f, "filesize").takeIf { it > 0 } ?: num(f, "filesize_approx")
                val withSound = if (a == "none") own + audioSize else own
                sizes[h] = maxOf(sizes[h] ?: 0L, withSound)
            }
        }
        val heights = sizes.keys.sortedDescending()
        // Some sites give only one combined file and a top-level height.
        val topHeight = if (o.isNull("height")) 0 else o.optInt("height", 0)
        val finalHeights = if (heights.isEmpty() && topHeight > 0) listOf(topHeight) else heights
        return MediaInfo(
            url = url, title = str(o, "title").ifBlank { str(o, "fulltitle") }.ifBlank { url },
            thumbnail = str(o, "thumbnail").ifBlank { null }, durationSec = num(o, "duration").toInt(),
            uploader = str(o, "uploader").ifBlank { str(o, "channel") }, site = site,
            heights = finalHeights, sizeByHeight = sizes, audioSize = audioSize, entries = emptyList(),
        )
    }

    /** The options for downloading one item, as (option, argument) pairs; an argument of null means a plain switch. */
    fun options(c: Choice, outTemplate: String, embedSubs: Boolean, singleItem: Boolean = true): List<Pair<String, String?>> {
        val o = ArrayList<Pair<String, String?>>()
        if (singleItem) o.add("--no-playlist" to null)
        o.add("--no-mtime" to null)
        o.add("--concurrent-fragments" to "4")
        o.add("--retries" to "10")
        o.add("--fragment-retries" to "10")
        o.add("--socket-timeout" to "30")
        o.add("--trim-filenames" to "120")
        o.add("-o" to outTemplate)
        when (c.kind) {
            Kind.Video -> {
                val f = if (c.height == 0) "bv*+ba/b" else "bv*[height<=${c.height}]+ba/b[height<=${c.height}]"
                o.add("-f" to f)
                // Among equally tall choices prefer the plain MP4 kind: it plays on every phone.
                o.add("-S" to "res,ext:mp4:m4a")
                o.add("--merge-output-format" to "mp4")
                if (embedSubs) {
                    o.add("--write-subs" to null)
                    o.add("--sub-langs" to "en.*")
                    o.add("--embed-subs" to null)
                }
            }
            Kind.Audio -> {
                o.add("-f" to "ba/b")
                o.add("-x" to null)
                o.add("--audio-format" to c.audioFormat)
                if (c.audioFormat == "mp3") o.add("--audio-quality" to (if (c.audioKbps == 0) "0" else "${c.audioKbps}K"))
                o.add("--embed-metadata" to null)
                o.add("--embed-thumbnail" to null)
                o.add("--convert-thumbnails" to "jpg")
            }
        }
        return o
    }

    class Progress(val total: String, val speed: String)

    private val totalRe = Regex("""\[download]\s+[\d.]+%\s+of\s+~?\s*(\S+)""")
    private val speedRe = Regex("""\bat\s+(\d\S*/s)""")

    /** Reads the total size and speed out of one of the engine's progress lines, or null for any other line. */
    fun progress(line: String): Progress? {
        val t = totalRe.find(line) ?: return null
        val s = speedRe.find(line)
        return Progress(t.groupValues[1], s?.groupValues?.get(1) ?: "")
    }

    /** A short name for what the engine is doing after the download proper, or null. */
    fun phase(line: String): String? = when {
        line.startsWith("[Merger]") -> "Joining video and sound"
        line.startsWith("[ExtractAudio]") -> "Making the sound file"
        line.startsWith("[EmbedThumbnail]") || line.startsWith("[Metadata]") || line.startsWith("[ThumbnailsConvertor]") -> "Adding cover and details"
        line.startsWith("[EmbedSubtitle]") || line.startsWith("[SubtitlesConvertor]") -> "Adding subtitles"
        line.startsWith("[Fixup") -> "Tidying the file"
        else -> null
    }

    /** Turns the engine's long error into one sentence a person can act on. */
    fun friendlyError(raw: String?): String {
        val text = raw.orEmpty()
        val line = text.lines().lastOrNull { it.contains("ERROR:") }?.substringAfter("ERROR:")?.trim() ?: text.lines().lastOrNull { it.isNotBlank() }.orEmpty()
        return when {
            line.contains("Unsupported URL", true) -> "This link isn't supported. Open the page and try the Download button there."
            line.contains("not a bot", true) || line.contains("Sign in to confirm", true) ->
                "The site wants proof you're not a bot. Update the engine in Settings and try again later."
            line.contains("Private video", true) || line.contains("login", true) || line.contains("Sign in", true) ->
                "This needs you to be signed in, so it can't be downloaded."
            line.contains("HTTP Error 403", true) -> "The site refused the download (error 403). Try again, or update the engine in Settings."
            line.contains("HTTP Error 429", true) -> "Too many requests. Wait a few minutes and try again."
            line.contains("Video unavailable", true) || line.contains("removed", true) || line.contains("not available", true) ->
                "This video isn't available any more, or isn't available in your country."
            line.contains("DRM", true) -> "This video is copy-protected (DRM) and can't be downloaded."
            line.contains("Unable to resolve host", true) || line.contains("timed out", true) || line.contains("Network is unreachable", true) ->
                "Can't reach the site. Check your internet connection."
            line.isBlank() -> "Something went wrong."
            else -> line.take(200)
        }
    }

    /** Words to use in a file name: no characters Android or other systems refuse. */
    fun safeName(s: String): String = s.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim().take(120).ifBlank { "download" }
}
