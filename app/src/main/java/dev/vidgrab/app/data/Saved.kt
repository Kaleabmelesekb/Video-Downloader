package dev.vidgrab.app.data

import android.app.Application
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Videos the person kept in their playlist with the + button, to find again later. */
object Saved {
    private lateinit var file: File
    private val _items = MutableStateFlow<List<Entry>>(emptyList())
    val items: StateFlow<List<Entry>> = _items

    fun init(app: Application) {
        file = File(app.filesDir, "saved.json")
        try {
            if (file.exists()) {
                val a = JSONArray(file.readText())
                _items.value = (0 until a.length()).mapNotNull { i ->
                    val o = a.optJSONObject(i) ?: return@mapNotNull null
                    Entry(
                        o.optString("t"), o.optString("l"), o.optString("p").ifBlank { null }, o.optInt("d"), uploader = o.optString("u"),
                        views = o.optLong("v"), avatar = o.optString("a").ifBlank { null }, published = o.optString("pub"),
                    )
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun has(url: String) = _items.value.any { it.url == url }

    fun toggle(e: Entry) {
        _items.value = if (has(e.url)) _items.value.filter { it.url != e.url } else listOf(e) + _items.value
        try {
            val a = JSONArray()
            _items.value.forEach {
                a.put(JSONObject().put("t", it.title).put("l", it.url).put("p", it.thumbnail ?: "").put("d", it.durationSec).put("u", it.uploader).put("v", it.views).put("a", it.avatar ?: "").put("pub", it.published))
            }
            file.writeText(a.toString())
        } catch (_: Throwable) {
        }
    }
}
