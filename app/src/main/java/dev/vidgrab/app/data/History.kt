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
                    items.add(Event(o.optString("k"), o.optString("t"), o.optString("u"), o.optString("q"), o.optLong("at")))
                }
            }
        } catch (_: Throwable) {
            items.clear()
        }
    }

    @Synchronized
    fun events(): List<Event> = items.toList()

    @Synchronized
    fun record(kind: String, title: String = "", uploader: String = "", query: String = "") {
        items.add(Event(kind, title, uploader, query, System.currentTimeMillis()))
        while (items.size > 300) items.removeAt(0)
        try {
            val a = JSONArray()
            items.forEach { a.put(JSONObject().put("k", it.kind).put("t", it.title).put("u", it.uploader).put("q", it.query).put("at", it.at)) }
            file.writeText(a.toString())
        } catch (_: Throwable) {
        }
    }

    @Synchronized
    fun clear() {
        items.clear()
        try { file.delete() } catch (_: Throwable) {}
    }
}
