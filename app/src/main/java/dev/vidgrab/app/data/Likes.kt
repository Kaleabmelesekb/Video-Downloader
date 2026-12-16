package dev.vidgrab.app.data

import android.app.Application
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/** Videos the person liked with the thumb button. Kept on the phone and used by the Home page to suggest more like them. */
object Likes {
    private lateinit var file: File
    private val _urls = MutableStateFlow<Set<String>>(emptySet())
    val urls: StateFlow<Set<String>> = _urls

    fun init(app: Application) {
        file = File(app.filesDir, "likes.json")
        try {
            if (file.exists()) {
                val a = JSONArray(file.readText())
                _urls.value = (0 until a.length()).map { a.optString(it) }.toSet()
            }
        } catch (_: Throwable) {
        }
    }

    /** Returns true when the video is now liked. */
    fun toggle(url: String): Boolean {
        val now = if (url in _urls.value) _urls.value - url else _urls.value + url
        _urls.value = now
        try { file.writeText(JSONArray(now.toList()).toString()) } catch (_: Throwable) {}
        return url in now
    }
}
