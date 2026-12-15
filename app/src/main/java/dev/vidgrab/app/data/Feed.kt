package dev.vidgrab.app.data

import android.app.Application
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** A group of suggestions on the Home page. Each is made by searching for [queries]. */
class Category(val key: String, val label: String, val queries: List<String>, val params: String? = null)

object Feed {
    private lateinit var dir: File

    fun init(app: Application) {
        dir = File(app.cacheDir, "feed").also { it.mkdirs() }
    }


    /** YouTube's filter codes: most viewed this week, and newest uploaded today. */
    private const val POPULAR_WEEK = "CAMSBAgDEAE="
    private const val NEWEST_TODAY = "CAISBAgCEAE="

    // Trending is what is most watched this week across the usual topics.
    val trending get() = Category("trending", "Trending", listOf("music video", "funny", "news", "movie trailer", "sports"), POPULAR_WEEK)

    /** The fixed groups, after the "For you" one. */
    val categories: List<Category>
        get() = listOf(
            trending,
            Category("music", "Music", listOf("music video", "new songs", "live performance"), POPULAR_WEEK),
            Category("movies", "Movies", listOf("official trailer", "movie clip", "movie scene"), POPULAR_WEEK),
            Category("comedy", "Comedy", listOf("comedy", "funny moments", "stand up"), POPULAR_WEEK),
            Category("gaming", "Gaming", listOf("gameplay", "gaming highlights", "game trailer"), POPULAR_WEEK),
            Category("news", "News", listOf("news", "world news", "breaking news"), NEWEST_TODAY),
            Category("sports", "Sports", listOf("sports highlights", "football highlights", "basketball highlights"), POPULAR_WEEK),
        )

    class Cached(val at: Long, val items: List<Entry>)

    fun cached(key: String): Cached? = try {
        val o = JSONObject(File(dir, "$key.json").readText())
        val a = o.getJSONArray("items")
        val list = (0 until a.length()).mapNotNull { i ->
            val e = a.optJSONObject(i) ?: return@mapNotNull null
            Entry(
                e.optString("t"), e.optString("l"), e.optString("p").ifBlank { null }, e.optInt("d"),
                uploader = e.optString("u"), views = e.optLong("v"),
                avatar = e.optString("a").ifBlank { null }, published = e.optString("pub"),
            )
        }
        Cached(o.optLong("at"), list)
    } catch (_: Throwable) {
        null
    }

    fun store(key: String, items: List<Entry>) {
        try {
            val a = JSONArray()
            items.forEach { a.put(JSONObject().put("t", it.title).put("l", it.url).put("p", it.thumbnail ?: "").put("d", it.durationSec).put("u", it.uploader).put("v", it.views).put("a", it.avatar ?: "").put("pub", it.published)) }
            File(dir, "$key.json").writeText(JSONObject().put("at", System.currentTimeMillis()).put("items", a).toString())
        } catch (_: Throwable) {
        }
    }
}
