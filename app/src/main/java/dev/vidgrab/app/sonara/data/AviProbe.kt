package dev.vidgrab.app.sonara.data

import java.io.InputStream

/** What an AVI file says it contains, read from its header, so a failure can name the codec instead of just failing. */
object AviProbe {
    class Stream(val video: Boolean, val code: String, val name: String)

    private fun le32(b: ByteArray, o: Int) = (b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8) or
        ((b[o + 2].toInt() and 255) shl 16) or ((b[o + 3].toInt() and 255) shl 24)

    private fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8)

    private fun tag(b: ByteArray, o: Int) = String(b, o, 4, Charsets.ISO_8859_1)

    private val videoNames = mapOf(
        "DIV3" to "DivX 3 (MS-MPEG4 v3)", "DIV4" to "DivX 3 (MS-MPEG4 v3)", "DIV5" to "DivX 5", "DIVX" to "DivX",
        "DX50" to "DivX 5", "XVID" to "Xvid", "FMP4" to "MPEG-4", "MP4V" to "MPEG-4", "MP42" to "MS-MPEG4 v2",
        "MP43" to "MS-MPEG4 v3", "MPG4" to "MS-MPEG4 v1", "WMV1" to "Windows Media Video 7", "WMV2" to "Windows Media Video 8",
        "WMV3" to "Windows Media Video 9", "WVC1" to "VC-1", "H264" to "H.264", "AVC1" to "H.264", "MJPG" to "Motion JPEG",
        "MPEG" to "MPEG-1/2", "MP2V" to "MPEG-2", "CVID" to "Cinepak", "IV50" to "Indeo 5", "IV41" to "Indeo 4", "SVQ3" to "Sorenson 3",
        "HFYU" to "HuffYUV", "DVSD" to "DV", "I420" to "raw YUV",
    )

    private val audioNames = mapOf(
        0x01 to "PCM", 0x02 to "ADPCM", 0x50 to "MP2", 0x55 to "MP3", 0x161 to "Windows Media Audio 2", 0x162 to "Windows Media Audio Pro",
        0x163 to "Windows Media Audio Lossless", 0x2000 to "AC3", 0x2001 to "DTS", 0xff to "AAC", 0x566f to "Vorbis", 0x1 to "PCM",
        0x11 to "IMA ADPCM", 0x31 to "GSM", 0x2 to "ADPCM",
    )

    /** Reads the streams of an AVI from the start of [input], or returns an empty list if it is not an AVI. */
    fun read(input: InputStream): List<Stream> {
        val head = ByteArray(96 * 1024)
        var n = 0
        while (n < head.size) {
            val r = input.read(head, n, head.size - n)
            if (r <= 0) break
            n += r
        }
        if (n < 32 || tag(head, 0) != "RIFF" || tag(head, 8) != "AVI ") return emptyList()
        val out = ArrayList<Stream>()
        var kindVideo: Boolean? = null
        var p = 12
        // walk the chunks, going inside the LISTs that hold the stream headers
        while (p + 8 <= n) {
            val id = tag(head, p)
            val size = le32(head, p + 4)
            if (size < 0) break
            if (id == "LIST") {
                val type = if (p + 12 <= n) tag(head, p + 8) else ""
                if (type == "movi") break
                p += 12
                continue
            }
            val body = p + 8
            if (id == "strh" && body + 8 <= n) {
                kindVideo = when (tag(head, body)) {
                    "vids" -> true
                    "auds" -> false
                    else -> null
                }
            } else if (id == "strf" && kindVideo != null) {
                if (kindVideo == true && body + 20 <= n) {
                    val code = tag(head, body + 16).trim { it.code == 0 || it <= ' ' }
                    val c = if (code.isEmpty()) "unknown" else code
                    out.add(Stream(true, c, videoNames[c.uppercase()] ?: c))
                } else if (kindVideo == false && body + 2 <= n) {
                    val t = le16(head, body)
                    out.add(Stream(false, "0x" + Integer.toHexString(t), audioNames[t] ?: "format 0x" + Integer.toHexString(t)))
                }
                kindVideo = null
            }
            p = body + size + (size and 1)
        }
        return out
    }
}
