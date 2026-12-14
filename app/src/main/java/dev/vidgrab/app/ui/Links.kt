package dev.vidgrab.app.ui

import android.net.Uri

object Links {
    private val urlRe = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /** The first web address inside some text (a shared message, the clipboard), or null. */
    fun extract(text: String?): String? = text?.let { urlRe.find(it)?.value?.trimEnd('.', ',', ')', ']', '!') }

    fun looksLikeUrl(s: String): Boolean {
        val t = s.trim()
        if (t.contains(' ')) return false
        return t.startsWith("http://", true) || t.startsWith("https://", true) || Regex("""^[\w-]+(\.[\w-]+)+(/.*)?$""").matches(t)
    }

    fun normalise(s: String): String {
        val t = s.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }

    fun searchUrl(q: String): String = "https://m.youtube.com/results?search_query=" + Uri.encode(q.trim())

    fun host(url: String): String = try { Uri.parse(url).host?.removePrefix("www.")?.removePrefix("m.") ?: url } catch (_: Throwable) { url }
}

fun formatDuration(sec: Int): String {
    if (sec <= 0) return ""
    val h = sec / 3600
    val m = sec / 60 % 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return ""
    val units = arrayOf("B", "KB", "MB", "GB")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return if (i == 0) "${bytes} B" else "%.1f %s".format(v, units[i])
}
