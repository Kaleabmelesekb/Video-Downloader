package dev.vidgrab.app.data

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** The list of downloads, kept in a file so it survives the app being closed. */
class TaskStore(private val file: File) {
    fun load(): List<Task> = try {
        val a = JSONArray(file.readText())
        (0 until a.length()).mapNotNull { runCatching { fromJson(a.getJSONObject(it)) }.getOrNull() }
    } catch (_: Throwable) {
        emptyList()
    }

    fun save(tasks: List<Task>) {
        try {
            val a = JSONArray()
            tasks.forEach { a.put(toJson(it)) }
            val tmp = File(file.path + ".tmp")
            tmp.writeText(a.toString())
            tmp.renameTo(file)
        } catch (_: Throwable) {
        }
    }

    companion object {
        fun toJson(t: Task) = JSONObject().apply {
            put("id", t.id); put("url", t.url); put("title", t.title); put("thumb", t.thumbnail ?: ""); put("site", t.site)
            put("kind", t.choice.kind.name); put("height", t.choice.height); put("afmt", t.choice.audioFormat); put("kbps", t.choice.audioKbps)
            put("status", t.status.name); put("progress", t.progress.toDouble()); put("outUri", t.outUri ?: ""); put("outName", t.outName ?: "")
            put("bytes", t.bytes); put("error", t.error ?: ""); put("created", t.createdAt); put("total", t.totalText); put("dur", t.durationSec); put("q", t.quality); put("hid", t.hidden); put("cc", t.cc)
        }

        fun fromJson(o: JSONObject): Task = Task(
            id = o.getString("id"), url = o.getString("url"), title = o.optString("title"),
            thumbnail = o.optString("thumb").ifBlank { null }, site = o.optString("site"),
            choice = Choice(Kind.valueOf(o.optString("kind", "Video")), o.optInt("height"), o.optString("afmt", "mp3"), o.optInt("kbps")),
            status = Status.valueOf(o.optString("status", "Failed")), progress = o.optDouble("progress", 0.0).toFloat(),
            totalText = o.optString("total"),
            outUri = o.optString("outUri").ifBlank { null }, outName = o.optString("outName").ifBlank { null },
            bytes = o.optLong("bytes"), error = o.optString("error").ifBlank { null }, createdAt = o.optLong("created"), durationSec = o.optInt("dur"), quality = o.optString("q"), hidden = o.optBoolean("hid"), cc = o.optBoolean("cc"),
        )
    }
}
