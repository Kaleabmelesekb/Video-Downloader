package dev.vidgrab.app.data

import android.app.Application
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A channel the person follows. */
data class Sub(val name: String, val avatar: String?)

/** Channels followed inside this app (not a YouTube account). Their newest videos show on the Subscription page. */
object Subs {
    private lateinit var file: File
    private val _items = MutableStateFlow<List<Sub>>(emptyList())
    val items: StateFlow<List<Sub>> = _items

    fun init(app: Application) {
        file = File(app.filesDir, "subs.json")
        try {
            if (file.exists()) {
                val a = JSONArray(file.readText())
                _items.value = (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { Sub(it.optString("n"), it.optString("a").ifBlank { null }) } }
            }
        } catch (_: Throwable) {
        }
    }

    fun has(name: String) = _items.value.any { it.name.equals(name, true) }

    /** Returns true when the channel is now followed. */
    fun toggle(name: String, avatar: String?): Boolean {
        if (name.isBlank()) return false
        _items.value = if (has(name)) _items.value.filterNot { it.name.equals(name, true) } else listOf(Sub(name, avatar)) + _items.value
        try {
            val a = JSONArray()
            _items.value.forEach { a.put(JSONObject().put("n", it.name).put("a", it.avatar ?: "")) }
            file.writeText(a.toString())
        } catch (_: Throwable) {
        }
        return has(name)
    }
}
