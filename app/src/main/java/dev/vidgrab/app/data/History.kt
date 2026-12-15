package dev.vidgrab.app.data

import android.app.Application
import dev.vidgrab.app.engine.Event
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** A small file of what the person searched, opened and downloaded, which the Home page learns from. */
object History {
    private lateinit var file: File
    private val items = ArrayList<Event>()

    @Synchronized
    fun init(app: Application) {
        file = File(app.filesDir, "history.json")
        try {
            if (file.exists()) {
                val a = JSONArray(file.readText())
                for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    items.add(Event(o.optString("k"), o.optString("t"), o.optString("u"), o.optString("q"), o.optLong("at"), o.optString("l"), o.optString("p")))
                }
            }
        } catch (_: Throwable) {
            items.clear()
        }
    }

    @Synchronized
    fun events(): List<Event> = items.toList()

    /** The videos opened, newest first, each once. */
    @Synchronized
    fun opened(): List<Entry> = items.asReversed().filter { it.kind == "open" && it.url.isNotBlank() }
        .distinctBy { it.url }.map { Entry(it.title, it.url, it.thumb.ifBlank { null }, 0, uploader = it.uploader) }

    /** Searches made, newest first, each once. */
    @Synchronized
    fun searches(): List<String> = items.asReversed().filter { it.kind == "search" && it.query.isNotBlank() }.map { it.query }.distinct()

    @Synchronized
    fun record(kind: String, title: String = "", uploader: String = "", query: String = "", url: String = "", thumb: String = "") {
        items.add(Event(kind, title, uploader, query, System.currentTimeMillis(), url, thumb))
        while (items.size > 300) items.removeAt(0)
        save()
    }

    @Synchronized
    fun clear() {
        items.clear()
        try { file.delete() } catch (_: Throwable) {}
    }

    private fun save() {
        try {
            val a = JSONArray()
            items.forEach {
                a.put(JSONObject().put("k", it.kind).put("t", it.title).put("u", it.uploader).put("q", it.query).put("at", it.at).put("l", it.url).put("p", it.thumb))
            }
            file.writeText(a.toString())
        } catch (_: Throwable) {
        }
    }
}
