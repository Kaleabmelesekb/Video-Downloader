package dev.vidgrab.app.data

enum class Kind { Video, Audio }

enum class Status { Queued, Running, Paused, Done, Failed, Canceled }

/** One entry of a playlist, before it is downloaded. */
data class Entry(
    val title: String, val url: String, val thumbnail: String?, val durationSec: Int,
    val uploader: String = "", val views: Long = 0,
    /** The channel's round picture and when the video went up ("1mo ago"), when the search gave them. */
    val avatar: String? = null, val published: String = "",
)

/** One comment under a video. */
data class Comment(
    val author: String, val text: String, val time: String, val likes: String, val avatar: String?,
    val id: String = "", val replyToken: String? = null, val replyCount: String = "",
)

/** What a link turned out to be: one video or sound, or a playlist of them. */
data class MediaInfo(
    val url: String,
    val title: String,
    val thumbnail: String?,
    val durationSec: Int,
    val uploader: String,
    val site: String,
    /** Picture heights this link offers, tallest first. Empty when it is sound only or unknown. */
    val heights: List<Int>,
    /** A rough size in bytes for each height, with the sound included. 0 when the site does not say. */
    val sizeByHeight: Map<Int, Long>,
    val audioSize: Long,
    val entries: List<Entry>,
    /** False while this is only a guess made from the link, before the engine has looked at it. */
    val exact: Boolean = true,
) {
    val isPlaylist: Boolean get() = entries.isNotEmpty()
}

/**
 * What the person picked: a video at a height (0 = the best there is), or sound in a format.
 * [audioFormat] is mp3, m4a, opus, or best (the original sound, untouched). [audioKbps] 0 means the best quality.
 */
data class Choice(val kind: Kind, val height: Int = 0, val audioFormat: String = "mp3", val audioKbps: Int = 0) {
    val label: String
        get() = when (kind) {
            Kind.Video -> if (height == 0) "Best video" else "${height}p video"
            Kind.Audio -> when (audioFormat) {
                "mp3" -> if (audioKbps == 0) "MP3" else "MP3 ${audioKbps} kbps"
                "m4a" -> "M4A"
                "opus" -> "Opus"
                else -> "Original sound"
            }
        }
}

data class Task(
    val id: String,
    val url: String,
    val title: String,
    val thumbnail: String?,
    val site: String,
    val choice: Choice,
    val status: Status = Status.Queued,
    val progress: Float = 0f,
    val speed: String = "",
    val etaSec: Long = -1,
    val totalText: String = "",
    val phase: String = "",
    val outUri: String? = null,
    val outName: String? = null,
    val bytes: Long = 0,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val durationSec: Int = 0,
    /** What the picture quality badge says, such as "1080P HD". */
    val quality: String = "",
    /** Kept out of the normal lists, shown only in the Private tab after the PIN. */
    val hidden: Boolean = false,
    /** The video has subtitles inside it (the "CC" badge). */
    val cc: Boolean = false,
) {
    val active: Boolean get() = status == Status.Queued || status == Status.Running || status == Status.Paused
}
