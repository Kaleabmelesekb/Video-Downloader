package dev.vidgrab.app.sonara.data

import android.content.ContentUris
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val track: Int,
    val year: Int,
    val dateAdded: Long,
    val size: Long,
    val folder: String,
    val fileName: String,
    val mime: String,
    val albumArtist: String = "",
    val genre: String = "",
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val artUri: Uri get() = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

    fun toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putLong("albumId", albumId)
            putLong("dur", durationMs)
        }
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(artUri)
                    .setExtras(extras)
                    .build()
            )
            .build()
    }
}

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val year: Int,
    val songs: List<Song>,
)

data class Artist(
    val name: String,
    val albums: List<Album>,
    val songs: List<Song>,
)

data class Genre(
    val name: String,
    val songs: List<Song>,
)

data class Folder(
    val path: String,
    val name: String,
    val songs: List<Song>,
)

data class Video(
    val id: Long,
    val title: String,
    val durationMs: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val dateAdded: Long,
    val folder: String,
    val mime: String,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    val resolution: String get() = if (width > 0 && height > 0) "${width}×$height" else ""
}

data class VideoFolder(val path: String, val name: String, val videos: List<Video>)

data class Playlist(
    val id: Long,
    val name: String,
    val songIds: List<Long>,
)

/** What the user chose to look and feel like. */
data class Settings(
    /** 0 follow the system, 1 dark, 2 light, 3 AMOLED black. */
    val themeMode: Int = 1,
    val accent: Int = 0xFFE5484D.toInt(),
    val albumColors: Boolean = true,
    val minDurationSec: Int = 30,
    val keepScreenOn: Boolean = false,
    val showVisualizer: Boolean = false,
    /** How hard the cover on Now Playing bounces to the bass, 0 (off) to 100. */
    val bounce: Int = 25,
    val gridAlbums: Boolean = true,
    val songSort: Int = 0,
    /** Jump over silent gaps while playing. */
    val skipSilence: Boolean = false,
    /** Fade the sound in and out on play and pause instead of cutting it. */
    val smoothPause: Boolean = true,
    /** Long tracks (audiobooks, podcasts, mixes) pick up where you left them. */
    val resumeLong: Boolean = true,
    /** Videos shrink to a floating window when you leave the app. */
    val autoPip: Boolean = true,
    /** Seconds over which one song fades into the next. 0 is off. */
    val crossfadeSec: Int = 0,
    /** Use the colours of the wallpaper on Android 12 and later. */
    val dynamicColor: Boolean = false,
    /** Keep a video's sound playing when the app is left or the screen turns off. */
    val bgVideo: Boolean = false,
    /** How far a double tap or a skip button jumps in a video, in seconds. */
    val seekStepSec: Int = 10,
)

/** The order of the entries is saved by number, so new ones go at the end. */
enum class SongSort(val label: String) {
    Title("Title"), Artist("Artist"), Album("Album"), Recent("Date added"), Longest("Duration"), MostPlayed("Most played"), Year("Year")
}

enum class AlbumSort(val label: String) { Title("Title"), Artist("Album artist"), Year("Year"), Recent("Date added"), Count("Song count") }

enum class ArtistSort(val label: String) { Name("Name"), Albums("Album count"), Count("Song count") }

const val UNKNOWN_ARTIST = "Unknown artist"
const val UNKNOWN_ALBUM = "Unknown album"
