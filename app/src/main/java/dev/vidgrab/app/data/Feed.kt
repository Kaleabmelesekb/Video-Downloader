package dev.vidgrab.app.data

import android.app.Application
import java.io.File
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject

/** A group of suggestions on the Home page. Each is made by searching for [queries]. */
class Category(val key: String, val label: String, val queries: List<String>)

object Feed {
    private lateinit var dir: File

    fun init(app: Application) {
        dir = File(app.cacheDir, "feed").also { it.mkdirs() }
    }

    private val year get() = Calendar.getInstance().get(Calendar.YEAR)

    val trending get() = Category("trending", "Trending", listOf("most viewed videos this week", "viral videos today"))

    /** The fixed groups, after the "For you" one. */
    val categories: List<Category>
        get() = listOf(
            trending,
            Category("music", "Music", listOf("top songs $year", "new music videos this week")),
            Category("movies", "Movies", listOf("new movie trailers $year", "official trailer this week")),
            Category("comedy", "Comedy", listOf("funny videos this week", "stand up comedy $year")),
            Category("gaming", "Gaming", listOf("gaming highlights this week", "new game trailers $year")),
            Category("news", "News", listOf("breaking news today", "world news today")),
            Category("sports", "Sports", listOf("football highlights today", "sports highlights this week")),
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
            )
        }
        Cached(o.optLong("at"), list)
    } catch (_: Throwable) {
        null
    }

    fun store(key: String, items: List<Entry>) {
        try {
            val a = JSONArray()
            items.forEach { a.put(JSONObject().put("t", it.title).put("l", it.url).put("p", it.thumbnail ?: "").put("d", it.durationSec).put("u", it.uploader).put("v", it.views)) }
            File(dir, "$key.json").writeText(JSONObject().put("at", System.currentTimeMillis()).put("items", a).toString())
        } catch (_: Throwable) {
        }
    }
}
