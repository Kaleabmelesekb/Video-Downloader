package dev.vidgrab.app.sonara.data

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** One line of subtitles, shown from [startMs] until [endMs]. */
data class Cue(val startMs: Long, val endMs: Long, val text: String)

/**
 * Reads SRT, WebVTT and ASS/SSA subtitle files. Doing it here instead of in the player is what makes a delay
 * possible in both directions, and a size, colour and position that apply to every file the same way.
 */
object Subtitles {

    /** Turns file bytes into cues, choosing the format from the name or, failing that, from the content. */
    fun parse(fileName: String, bytes: ByteArray): List<Cue> {
        val text = decode(bytes)
        val name = fileName.lowercase()
        val cues = when {
            name.endsWith(".ass") || name.endsWith(".ssa") || text.contains("[Events]") -> parseAss(text)
            else -> parseSrtOrVtt(text)
        }
        return cues.filter { it.text.isNotBlank() }.sortedBy { it.startMs }
    }

    /** UTF-8 when the bytes are valid UTF-8, otherwise Windows-1252 (what old Western subtitle files use). */
    fun decode(bytes: ByteArray): String {
        var start = 0
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) start = 3
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, start, bytes.size - start))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, start, bytes.size - start, Charset.forName("windows-1252"))
        }
    }

    private val TIME = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})""")
    private val TAGS = Regex("""<[^>]*>|\{[^}]*\}""")

    private fun timeOf(m: MatchResult): Long {
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLong()
        val s = m.groupValues[3].toLong()
        val ms = m.groupValues[4].padEnd(3, '0').take(3).toLong()
        return ((h * 60 + min) * 60 + s) * 1000 + ms
    }

    fun parseSrtOrVtt(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        val blocks = text.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n\\s*\n"))
        for (block in blocks) {
            val lines = block.trim('\n').split('\n')
            val at = lines.indexOfFirst { "-->" in it }
            if (at < 0) continue
            val times = TIME.findAll(lines[at]).toList()
            if (times.size < 2) continue
            val body = lines.drop(at + 1).joinToString("\n") { it.trim() }
                .replace(TAGS, "")
                .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .trim()
            out += Cue(timeOf(times[0]), timeOf(times[1]), body)
        }
        return out
    }

    fun parseAss(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        var startIx = 1
        var endIx = 2
        var textIx = 9
        var fields = 10
        var inEvents = false
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val line = raw.trim()
            if (line.startsWith("[")) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents) continue
            if (line.startsWith("Format:", ignoreCase = true)) {
                val names = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                fields = names.size
                names.indexOf("start").takeIf { it >= 0 }?.let { startIx = it }
                names.indexOf("end").takeIf { it >= 0 }?.let { endIx = it }
                names.indexOf("text").takeIf { it >= 0 }?.let { textIx = it }
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val parts = line.substringAfter(':').trimStart().split(',', limit = fields)
                if (parts.size <= maxOf(startIx, endIx, textIx)) continue
                val a = assTime(parts[startIx].trim()) ?: continue
                val b = assTime(parts[endIx].trim()) ?: continue
                val body = parts[textIx]
                    .replace(Regex("""\{[^}]*\}"""), "")
                    .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
                    .trim()
                out += Cue(a, b, body)
            }
        }
        return out
    }

    private fun assTime(s: String): Long? {
        val m = Regex("""(\d+):(\d{2}):(\d{2})[.](\d{1,3})""").matchEntire(s) ?: return null
        val ms = m.groupValues[4].padEnd(3, '0').take(3).toLong()
        return ((m.groupValues[1].toLong() * 60 + m.groupValues[2].toLong()) * 60 + m.groupValues[3].toLong()) * 1000 + ms
    }

    /** The lines to show at [positionMs] once [delayMs] is applied (positive delay shows them later). */
    fun activeAt(cues: List<Cue>, positionMs: Long, delayMs: Long = 0L): List<Cue> {
        if (cues.isEmpty()) return emptyList()
        val t = positionMs - delayMs
        // Cues are sorted by start; find the last one that has started, then look back for overlaps.
        var lo = 0
        var hi = cues.size - 1
        var last = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].startMs <= t) { last = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (last < 0) return emptyList()
        val out = ArrayList<Cue>(2)
        var i = last
        var scanned = 0
        while (i >= 0 && scanned < 12) {
            if (cues[i].endMs > t) out.add(0, cues[i])
            i--
            scanned++
        }
        return out
    }
}
