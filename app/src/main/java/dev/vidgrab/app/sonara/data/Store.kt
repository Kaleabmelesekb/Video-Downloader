package dev.vidgrab.app.sonara.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Everything the app remembers: favourites, playlists, play counts, lyrics, settings. */
class Store(context: Context) {
    private val p = context.getSharedPreferences("sonara", Context.MODE_PRIVATE)
    private val lyr = context.getSharedPreferences("sonara_lyrics", Context.MODE_PRIVATE)
    private val vid = context.getSharedPreferences("sonara_video", Context.MODE_PRIVATE)

    fun getInt(k: String, d: Int) = p.getInt(k, d)
    fun putInt(k: String, v: Int) = p.edit().putInt(k, v).apply()
    fun getLong(k: String, d: Long) = p.getLong(k, d)
    fun putLong(k: String, v: Long) = p.edit().putLong(k, v).apply()
    fun getFloat(k: String, d: Float) = p.getFloat(k, d)
    fun putFloat(k: String, v: Float) = p.edit().putFloat(k, v).apply()
    fun getBool(k: String, d: Boolean) = p.getBoolean(k, d)
    fun putBool(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    fun getString(k: String, d: String = "") = p.getString(k, d) ?: d
    fun putString(k: String, v: String) = p.edit().putString(k, v).apply()

    fun getLongList(k: String): List<Long> =
        getString(k).split(",").mapNotNull { it.trim().toLongOrNull() }

    fun putLongList(k: String, v: List<Long>) = putString(k, v.joinToString(","))

    fun getIntList(k: String): List<Int> =
        getString(k).split(",").mapNotNull { it.trim().toIntOrNull() }

    fun putIntList(k: String, v: List<Int>) = putString(k, v.joinToString(","))

    // -- settings --------------------------------------------------------------------------------------------

    fun loadSettings(): Settings {
        // The first beat-bounce amount was 60. The new starting point is 25, applied once to what is already saved.
        if (!getBool("mig_bounce_25", false)) {
            putInt("s_bounce", Settings().bounce)
            putBool("mig_bounce_25", true)
        }
        val d = Settings()
        return Settings(
            themeMode = getInt("s_theme", d.themeMode),
            accent = getInt("s_accent", d.accent),
            albumColors = getBool("s_album_colors", d.albumColors),
            minDurationSec = getInt("s_min_dur", d.minDurationSec),
            keepScreenOn = getBool("s_keep_on", d.keepScreenOn),
            showVisualizer = getBool("s_viz", d.showVisualizer),
            bounce = getInt("s_bounce", d.bounce),
            gridAlbums = getBool("s_grid", d.gridAlbums),
            songSort = getInt("s_sort", d.songSort),
            skipSilence = getBool("s_skip", d.skipSilence),
            smoothPause = getBool("s_smooth", d.smoothPause),
            resumeLong = getBool("s_resume_long", d.resumeLong),
            autoPip = getBool("s_auto_pip", d.autoPip),
            crossfadeSec = getInt("s_xfade", d.crossfadeSec),
            dynamicColor = getBool("s_dynamic", d.dynamicColor),
            bgVideo = getBool("s_bg_video", d.bgVideo),
            seekStepSec = getInt("s_seek_step", d.seekStepSec),
        )
    }

    fun saveSettings(s: Settings) {
        p.edit()
            .putInt("s_theme", s.themeMode)
            .putInt("s_accent", s.accent)
            .putBoolean("s_album_colors", s.albumColors)
            .putInt("s_min_dur", s.minDurationSec)
            .putBoolean("s_keep_on", s.keepScreenOn)
            .putBoolean("s_viz", s.showVisualizer)
            .putInt("s_bounce", s.bounce)
            .putBoolean("s_grid", s.gridAlbums)
            .putInt("s_sort", s.songSort)
            .putBoolean("s_skip", s.skipSilence)
            .putBoolean("s_smooth", s.smoothPause)
            .putBoolean("s_resume_long", s.resumeLong)
            .putBoolean("s_auto_pip", s.autoPip)
            .putInt("s_xfade", s.crossfadeSec)
            .putBoolean("s_dynamic", s.dynamicColor)
            .putBoolean("s_bg_video", s.bgVideo)
            .putInt("s_seek_step", s.seekStepSec)
            .apply()
    }

    // -- favourites ------------------------------------------------------------------------------------------

    fun loadFavorites(): Set<Long> = getLongList("favorites").toSet()
    fun saveFavorites(ids: Set<Long>) = putLongList("favorites", ids.toList())

    // -- playlists -------------------------------------------------------------------------------------------

    fun loadPlaylists(): List<Playlist> {
        val raw = p.getString("playlists", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val ids = o.getJSONArray("songs")
                Playlist(o.getLong("id"), o.getString("name"), (0 until ids.length()).map { ids.getLong(it) })
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun savePlaylists(list: List<Playlist>) {
        val arr = JSONArray()
        for (pl in list) {
            val ids = JSONArray()
            pl.songIds.forEach { ids.put(it) }
            arr.put(JSONObject().put("id", pl.id).put("name", pl.name).put("songs", ids))
        }
        p.edit().putString("playlists", arr.toString()).apply()
    }

    // -- play counts and history -----------------------------------------------------------------------------

    fun loadCounts(): Map<Long, Int> {
        val raw = p.getString("counts", "{}") ?: "{}"
        return try {
            val o = JSONObject(raw)
            o.keys().asSequence().mapNotNull { k -> k.toLongOrNull()?.let { it to o.getInt(k) } }.toMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveCounts(counts: Map<Long, Int>) {
        val o = JSONObject()
        counts.forEach { (k, v) -> o.put(k.toString(), v) }
        p.edit().putString("counts", o.toString()).apply()
    }

    fun loadRecents(): List<Long> = getLongList("recents")
    fun saveRecents(ids: List<Long>) = putLongList("recents", ids)

    fun loadSearches(): List<String> = getString("searches").split("\n").filter { it.isNotBlank() }
    fun saveSearches(list: List<String>) = putString("searches", list.joinToString("\n"))

    // -- lyrics ----------------------------------------------------------------------------------------------

    fun lyrics(songId: Long): String? = lyr.getString(songId.toString(), null)

    fun setLyrics(songId: Long, text: String?) {
        val e = lyr.edit()
        if (text.isNullOrBlank()) e.remove(songId.toString()) else e.putString(songId.toString(), text)
        e.apply()
    }

    // -- video resume points ---------------------------------------------------------------------------------

    /** Where a video was left, or 0 if it was never started or was finished. */
    fun videoPosition(id: Long): Long = vid.getLong(id.toString(), 0L)

    fun setVideoPosition(id: Long, positionMs: Long) {
        val e = vid.edit()
        if (positionMs <= 0L) e.remove(id.toString()) else e.putLong(id.toString(), positionMs)
        e.apply()
    }

    fun allVideoPositions(): Map<Long, Long> =
        vid.all.mapNotNull { (k, v) -> k.toLongOrNull()?.let { id -> (v as? Long)?.let { id to it } } }.toMap()

    /** Videos that were played to the end, so the list can show them as watched. */
    fun watchedVideos(): Set<Long> = getLongList("watched").toSet()

    fun markWatched(id: Long) {
        val n = watchedVideos() + id
        putLongList("watched", n.toList())
    }

    fun setWatched(ids: Collection<Long>, watched: Boolean) {
        val n = if (watched) watchedVideos() + ids else watchedVideos() - ids.toSet()
        putLongList("watched", n.toList())
    }
}
