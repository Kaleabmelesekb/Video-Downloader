package dev.vidgrab.app.engine

import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.Kind
import dev.vidgrab.app.data.MediaInfo
import org.json.JSONArray
import org.json.JSONObject

/** Everything about reading the engine's answers and building its commands that needs no Android, so it can be tested. */
object Parse {
    private fun str(o: JSONObject, key: String): String = if (o.isNull(key)) "" else o.optString(key, "")

    private fun num(o: JSONObject, key: String): Long = if (o.isNull(key)) 0L else o.optDouble(key, 0.0).toLong()

    /** A link with both a video and a playlist in it means the video; a link that is only a playlist means the playlist. */
    fun needsNoPlaylist(url: String): Boolean =
        url.contains("list=") && (url.contains("v=") || url.contains("youtu.be/"))

    private val ytIdRe = Regex("""(?:youtube\.com/(?:watch\?(?:.*&)?v=|shorts/)|youtu\.be/)([\w-]{11})""")

    fun youtubeId(url: String): String? = ytIdRe.find(url)?.groupValues?.get(1)

    /** A link that is only a playlist (no single video in it): it needs reading before it can be offered. */
    fun looksLikePlaylist(url: String): Boolean =
        (url.contains("list=") && !needsNoPlaylist(url)) || url.contains("/playlist") || url.contains("/sets/") ||
            url.contains("/channel/") || url.contains("/@") || url.contains("/user/") || url.contains("/c/")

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
                var thumb = str(e, "thumbnail").ifBlank {
                    val t = e.optJSONArray("thumbnails")
                    if (t != null && t.length() > 0) str(t.optJSONObject(t.length() - 1) ?: JSONObject(), "url") else ""
                }
                // YouTube's small picture is quick to load and always there.
                val yt = youtubeId(u)
                if (yt != null) thumb = "https://i.ytimg.com/vi/$yt/mqdefault.jpg"
                entries.add(
                    Entry(
                        str(e, "title").ifBlank { u }, u, thumb.ifBlank { null }, num(e, "duration").toInt(),
                        uploader = str(e, "channel").ifBlank { str(e, "uploader") }, views = num(e, "view_count"),
                    ),
                )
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
    fun options(
        c: Choice, outTemplate: String, embedSubs: Boolean, singleItem: Boolean = true, fast: Boolean = false, infoFile: String? = null,
    ): List<Pair<String, String?>> {
        val o = ArrayList<Pair<String, String?>>()
        // The link was already read, so start from that answer instead of reading the site again.
        if (infoFile != null) o.add("--load-info-json" to infoFile)
        if (fast) {
            // aria2 opens several connections to the same file, which is what makes a throttled site fast.
            o.add("--downloader" to "libaria2c.so")
            o.add("--external-downloader-args" to "aria2c:-c -j 4 -x 16 -s 16 -k 1M --file-allocation=none --summary-interval=1")
        }
        if (singleItem) o.add("--no-playlist" to null)
        o.add("--no-mtime" to null)
        o.add("--concurrent-fragments" to "8")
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

    // ---- YouTube search answers ------------------------------------------------------------------------------

    /** "1.2M views", "12,345 views", "No views" -> a number. */
    fun parseViews(text: String): Long {
        val m = Regex("""([\d.,]+)\s*([KMBkmb]?)""").find(text) ?: return 0
        val n = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return 0
        val mul = when (m.groupValues[2].uppercase()) { "K" -> 1e3; "M" -> 1e6; "B" -> 1e9; else -> 1.0 }
        return (n * mul).toLong()
    }

    /** "1:02:03" or "4:05" -> seconds. */
    fun parseDuration(text: String): Int {
        val parts = text.trim().split(":").mapNotNull { it.toIntOrNull() }
        if (parts.isEmpty() || parts.size > 3) return 0
        return parts.fold(0) { acc, p -> acc * 60 + p }
    }

    private fun text(o: JSONObject?): String {
        if (o == null) return ""
        o.optString("simpleText").takeIf { it.isNotEmpty() }?.let { return it }
        val runs = o.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
    }

    private fun avatarOf(v: JSONObject): String? {
        val t = v.optJSONObject("channelThumbnailSupportedRenderers")?.optJSONObject("channelThumbnailWithLinkRenderer")
            ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails") ?: return null
        val u = t.optJSONObject(0)?.optString("url").orEmpty()
        return when {
            u.startsWith("//") -> "https:$u"
            u.startsWith("http") -> u
            else -> null
        }
    }

    /** Reads `window.google.ac.h(["query",[["one",0],["two",0]],{...}])` into the list of suggestions. */
    fun suggestions(body: String): List<String> {
        val start = body.indexOf('[')
        val end = body.lastIndexOf(')')
        if (start < 0 || end <= start) return emptyList()
        return try {
            val a = JSONArray(body.substring(start, end))
            val list = a.optJSONArray(1) ?: return emptyList()
            (0 until list.length()).mapNotNull { i -> list.optJSONArray(i)?.optString(0)?.takeIf { it.isNotBlank() } }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** "1 month ago" -> "1mo ago", "Streamed 3 days ago" -> "3d ago". */
    fun shortAgo(text: String): String {
        val m = Regex("(\\d+)\\s+(second|minute|hour|day|week|month|year)s?\\s+ago").find(text) ?: return text.trim()
        val unit = when (m.groupValues[2]) { "second" -> "s"; "minute" -> "min"; "hour" -> "h"; "day" -> "d"; "week" -> "w"; "month" -> "mo"; else -> "y" }
        return "${m.groupValues[1]}$unit ago"
    }

    /** Reads the videos out of what YouTube's search answers with, wherever in the answer they sit. */
    fun searchResults(json: String): List<Entry> {
        val out = ArrayList<Entry>()
        val seen = HashSet<String>()
        fun walk(n: Any?) {
            when (n) {
                is JSONObject -> {
                    val v = n.optJSONObject("videoRenderer")
                    if (v != null) {
                        val id = v.optString("videoId")
                        if (id.length == 11 && seen.add(id)) {
                            val views = text(v.optJSONObject("viewCountText")).ifEmpty { text(v.optJSONObject("shortViewCountText")) }
                            out.add(
                                Entry(
                                    text(v.optJSONObject("title")).ifEmpty { id }, "https://www.youtube.com/watch?v=$id",
                                    "https://i.ytimg.com/vi/$id/mqdefault.jpg", parseDuration(text(v.optJSONObject("lengthText"))),
                                    uploader = text(v.optJSONObject("ownerText")), views = parseViews(views),
                                    avatar = avatarOf(v), published = shortAgo(text(v.optJSONObject("publishedTimeText"))),
                                ),
                            )
                        }
                    }
                    val it = n.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        if (k != "videoRenderer") walk(n.opt(k))
                    }
                }
                is JSONArray -> for (i in 0 until n.length()) walk(n.opt(i))
            }
        }
        walk(JSONObject(json))
        return out
    }

    // ---- Comments, likes, subtitles -------------------------------------------------------------------------------

    /** Finds the code that asks YouTube for a video's comments inside the answer to a "next" request. */
    fun commentToken(json: String): String? {
        fun tokenIn(n: Any?): String? {
            when (n) {
                is JSONObject -> {
                    n.optJSONObject("continuationCommand")?.optString("token")?.takeIf { it.isNotEmpty() }?.let { return it }
                    val it = n.keys()
                    while (it.hasNext()) tokenIn(n.opt(it.next()))?.let { t -> return t }
                }
                is JSONArray -> for (i in 0 until n.length()) tokenIn(n.opt(i))?.let { return it }
            }
            return null
        }
        fun find(n: Any?): String? {
            when (n) {
                is JSONObject -> {
                    if (n.optString("sectionIdentifier") == "comment-item-section" || n.optString("targetId").let { it == "comments-section" || it == "engagement-panel-comments-section" }) {
                        tokenIn(n)?.let { return it }
                    }
                    val it = n.keys()
                    while (it.hasNext()) find(n.opt(it.next()))?.let { t -> return t }
                }
                is JSONArray -> for (i in 0 until n.length()) find(n.opt(i))?.let { return it }
            }
            return null
        }
        return try { find(JSONObject(json)) } catch (_: Throwable) { null }
    }

    /** Reads the comments out of YouTube's answer, in either of the two shapes it uses. */
    fun comments(json: String): List<dev.vidgrab.app.data.Comment> {
        val out = ArrayList<dev.vidgrab.app.data.Comment>()
        try {
            val root = JSONObject(json)
            val muts = root.optJSONObject("frameworkUpdates")?.optJSONObject("entityBatchUpdate")?.optJSONArray("mutations")
            if (muts != null) for (i in 0 until muts.length()) {
                val p = muts.optJSONObject(i)?.optJSONObject("payload")?.optJSONObject("commentEntityPayload") ?: continue
                val props = p.optJSONObject("properties")
                val text = props?.optJSONObject("content")?.optString("content").orEmpty()
                if (text.isBlank()) continue
                val au = p.optJSONObject("author")
                out.add(
                    dev.vidgrab.app.data.Comment(
                        au?.optString("displayName").orEmpty(), text, props?.optString("publishedTime").orEmpty(),
                        p.optJSONObject("toolbar")?.optString("likeCountNotliked").orEmpty().let { if (it == "0") "" else it },
                        au?.optString("avatarThumbnailUrl")?.ifBlank { null },
                    ),
                )
            }
            fun walk(n: Any?) {
                when (n) {
                    is JSONObject -> {
                        val c = n.optJSONObject("commentRenderer")
                        if (c != null) {
                            val runs = c.optJSONObject("contentText")?.optJSONArray("runs")
                            val sb = StringBuilder()
                            if (runs != null) for (i in 0 until runs.length()) sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
                            if (sb.isNotBlank()) out.add(
                                dev.vidgrab.app.data.Comment(
                                    c.optJSONObject("authorText")?.optString("simpleText").orEmpty(), sb.toString(),
                                    c.optJSONObject("publishedTimeText")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty(),
                                    c.optJSONObject("voteCount")?.optString("simpleText").orEmpty(),
                                    c.optJSONObject("authorThumbnail")?.optJSONArray("thumbnails")?.optJSONObject(0)?.optString("url")?.ifBlank { null },
                                ),
                            )
                        }
                        val it = n.keys()
                        while (it.hasNext()) walk(n.opt(it.next()))
                    }
                    is JSONArray -> for (i in 0 until n.length()) walk(n.opt(i))
                }
            }
            walk(root)
        } catch (_: Throwable) {
        }
        return out.distinctBy { it.author + it.text }.take(40)
    }

    fun likeCount(raw: String): Long = try { JSONObject(raw).optLong("like_count") } catch (_: Throwable) { 0L }

    fun hasSubtitles(raw: String): Boolean = try {
        JSONObject(raw).optJSONObject("subtitles")?.keys()?.asSequence()?.any { it != "live_chat" } == true
    } catch (_: Throwable) { false }

    /** "3d ago" -> 72.0, "1mo ago" -> 720.0: how old something is, for putting newest first. Unknown is very old. */
    fun ageHours(text: String): Double {
        val m = Regex("(\\d+)\\s*(s|min|h|d|w|mo|y)\\b").find(text) ?: return 1e9
        val n = m.groupValues[1].toDouble()
        return when (m.groupValues[2]) { "s" -> n / 3600; "min" -> n / 60; "h" -> n; "d" -> n * 24; "w" -> n * 168; "mo" -> n * 720; else -> n * 8760 }
    }

    // ---- Picking something to play before it is downloaded -----------------------------------------------------

    /** What to play: one address, or a picture and a sound to play together, and the headers the site wants. */
    class StreamSpec(val url: String, val audioUrl: String?, val headers: Map<String, String>)

    private class Fmt(val url: String, val h: Int, val v: String, val a: String, val proto: String, val ext: String, val abr: Double, val headers: Map<String, String>)

    private fun headersOf(o: JSONObject?): Map<String, String> {
        val h = o?.optJSONObject("http_headers") ?: return emptyMap()
        val m = HashMap<String, String>()
        val it = h.keys()
        while (it.hasNext()) { val k = it.next(); m[k] = h.optString(k) }
        return m
    }

    /** The best way to preview a link: a ready-made file up to [maxHeight], else a picture and a sound together. */
    fun pickStream(json: String, maxHeight: Int = 720): StreamSpec? {
        val o = JSONObject(json)
        val fs = o.optJSONArray("formats")
        val all = ArrayList<Fmt>()
        if (fs != null) for (i in 0 until fs.length()) {
            val f = fs.optJSONObject(i) ?: continue
            val url = str(f, "url")
            if (url.isEmpty()) continue
            all.add(
                Fmt(
                    url, if (f.isNull("height")) 0 else f.optInt("height", 0), str(f, "vcodec").ifEmpty { "none" }, str(f, "acodec").ifEmpty { "none" },
                    str(f, "protocol"), str(f, "ext"), if (f.isNull("abr")) 0.0 else f.optDouble("abr", 0.0), headersOf(f).ifEmpty { headersOf(o) },
                ),
            )
        }
        val http = all.filter { it.proto.startsWith("http") && !it.proto.contains("m3u8") && !it.proto.contains("dash") }
        val ok = { f: Fmt -> f.h <= maxHeight }
        val ready = http.filter { it.v != "none" && it.a != "none" && ok(it) }
            .maxWithOrNull(compareBy<Fmt> { it.h }.thenBy { if (it.ext == "mp4") 1 else 0 })
        val video = http.filter { it.v != "none" && it.a == "none" && it.h > 0 && ok(it) }
            .maxWithOrNull(compareBy<Fmt> { it.h }.thenBy { if (it.ext == "mp4") 1 else 0 })
        val audio = http.filter { it.v == "none" && it.a != "none" }
            .maxWithOrNull(compareBy<Fmt> { if (it.ext == "m4a") 1 else 0 }.thenBy { it.abr })
        // A picture and sound joined can be sharper than the ready-made file; use them only when they are.
        if (video != null && audio != null && (ready == null || video.h > ready.h)) return StreamSpec(video.url, audio.url, video.headers)
        if (ready != null) return StreamSpec(ready.url, null, ready.headers)
        all.filter { it.proto.contains("m3u8") && it.v != "none" && it.a != "none" && ok(it) }.maxByOrNull { it.h }
            ?.let { return StreamSpec(it.url, null, it.headers) }
        val top = str(o, "url")
        return if (top.startsWith("http")) StreamSpec(top, null, headersOf(o)) else null
    }

    class Progress(val total: String, val speed: String, val percent: Float = -1f, val etaSec: Long = -1)

    private val totalRe = Regex("""\[download]\s+[\d.]+%\s+of\s+~?\s*(\S+)""")
    private val speedRe = Regex("""\bat\s+(\d\S*/s)""")
    private val ariaRe = Regex("""\[#\w+\s+\S+/(\S+?)\((\d+)%\).*?DL:(\S+?)(?:\s+ETA:(\S+?))?]""")
    private val etaPart = Regex("""(\d+)([hms])""")

    private fun etaSeconds(s: String?): Long {
        if (s.isNullOrEmpty()) return -1
        var total = 0L
        for (m in etaPart.findAll(s)) {
            val n = m.groupValues[1].toLong()
            total += when (m.groupValues[2]) { "h" -> n * 3600; "m" -> n * 60; else -> n }
        }
        return total
    }

    /** Reads the total size and speed out of one of the engine's progress lines (its own or aria2's), or null. */
    fun progress(line: String): Progress? {
        val a = ariaRe.find(line)
        if (a != null) {
            return Progress(a.groupValues[1], a.groupValues[3] + "/s", a.groupValues[2].toFloat(), etaSeconds(a.groupValues[4]))
        }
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
