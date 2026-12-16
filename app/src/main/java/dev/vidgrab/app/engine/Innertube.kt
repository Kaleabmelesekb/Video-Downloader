package dev.vidgrab.app.engine

import dev.vidgrab.app.data.Entry
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * YouTube's own search, asked directly. It answers in well under a second, where starting the download engine just to
 * search takes several, so all the suggestions on the Home page come from here.
 */
object Innertube {
    /** [params] is YouTube's filter code (for example "most viewed this week"); null means plain relevance. */
    fun search(query: String, params: String?): List<Entry> {
        val client = JSONObject().put("clientName", "WEB").put("clientVersion", "2.20251201.01.00").put("hl", "en").put("gl", "US")
        val body = JSONObject().put("context", JSONObject().put("client", client)).put("query", query)
        if (params != null) body.put("params", params)
        val c = URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            c.setRequestProperty("X-YouTube-Client-Name", "1")
            c.setRequestProperty("X-YouTube-Client-Version", "2.20251201.01.00")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return Parse.searchResults(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    /** What YouTube would complete the typed words to, best first. */
    fun suggest(query: String): List<String> {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val c = URL("https://suggestqueries-clients6.youtube.com/complete/search?client=youtube&hl=en&ds=yt&q=$q").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 4000
            c.readTimeout = 4000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
            if (c.responseCode !in 200..299) return emptyList()
            return Parse.suggestions(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    private fun post(path: String, body: JSONObject): String {
        val client = JSONObject().put("clientName", "WEB").put("clientVersion", "2.20251201.01.00").put("hl", "en").put("gl", "US")
        body.put("context", JSONObject().put("client", client))
        val c = URL("https://www.youtube.com/youtubei/v1/$path?prettyPrint=false").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            c.setRequestProperty("X-YouTube-Client-Name", "1")
            c.setRequestProperty("X-YouTube-Client-Version", "2.20251201.01.00")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** The first page of comments under a YouTube video. Empty when comments are off or YouTube answers differently than expected. */
    fun comments(videoId: String): List<dev.vidgrab.app.data.Comment> {
        val page = post("next", JSONObject().put("videoId", videoId))
        val token = Parse.commentToken(page) ?: return emptyList()
        return Parse.comments(post("next", JSONObject().put("continuation", token)))
    }

    private const val VR_UA = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"

    /**
     * Asks YouTube directly, the way its VR app does, for everything the download engine would find out about a video,
     * and answers in the engine's own format (so it can be used for the picker, the preview and the download).
     * Takes under a second, where starting the engine's Python takes several. Throws if YouTube will not give addresses.
     */
    fun playerInfo(videoId: String): String {
        val client = JSONObject().put("clientName", "ANDROID_VR").put("clientVersion", "1.60.19").put("deviceMake", "Oculus")
            .put("deviceModel", "Quest 3").put("osName", "Android").put("osVersion", "12L").put("androidSdkVersion", 32)
            .put("hl", "en").put("gl", "US").put("userAgent", VR_UA)
        val body = JSONObject().put("context", JSONObject().put("client", client)).put("videoId", videoId)
            .put("contentCheckOk", true).put("racyCheckOk", true)
        val c = URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false").openConnection() as HttpURLConnection
        val text = try {
            c.requestMethod = "POST"
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", VR_UA)
            c.setRequestProperty("X-YouTube-Client-Name", "28")
            c.setRequestProperty("X-YouTube-Client-Version", "1.60.19")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
        return Parse.infoFromPlayer(text, videoId, VR_UA)
    }

    /** The replies under one comment, from the code its [dev.vidgrab.app.data.Comment.replyToken] holds. */
    fun replies(token: String): List<dev.vidgrab.app.data.Comment> = Parse.comments(post("next", JSONObject().put("continuation", token)))
}
