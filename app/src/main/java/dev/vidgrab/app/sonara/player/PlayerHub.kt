package dev.vidgrab.app.sonara.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import dev.vidgrab.app.sonara.data.Settings
import dev.vidgrab.app.sonara.data.Song
import dev.vidgrab.app.sonara.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

/** What the screens need to know about playback, as one immutable snapshot. */
data class PlayerUi(
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val currentId: Long = -1L,
    val currentIndex: Int = -1,
    val queueSize: Int = 0,
    val queueVersion: Int = 0,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumId: Long = -1L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val sleepRemainingMs: Long = 0L,
    val sleepEndOfTrack: Boolean = false,
    val audioSession: Int = 0,
    val source: String = "",
) {
    val hasTrack: Boolean get() = currentIndex >= 0

    /** Videos play through the same player as music, with ids that cannot clash with songs. */
    val isVideo: Boolean get() = currentId <= -2
}

data class Stats(
    val counts: Map<Long, Int> = emptyMap(),
    val recents: List<Long> = emptyList(),
)

/** One queue entry as the queue sheet shows it. */
data class QueueEntry(
    val index: Int,
    val id: Long,
    val title: String,
    val artist: String,
    val albumId: Long,
    val durationMs: Long,
)

/**
 * The one player. The screens and the media-session service share it, so playback goes on while the app is closed
 * and the notification, the lock screen and the headset buttons all talk to the same queue.
 */
object PlayerHub {
    /** Media id of a video in the player, kept below -1 so it can never be mistaken for a song. */
    fun videoMediaId(videoId: Long): String = (-videoId - 2).toString()

    fun videoIdOf(mediaId: String): Long? = mediaId.toLongOrNull()?.takeIf { it <= -2L }?.let { -it - 2 }

    /** Tracks at least this long get their own resume point. */
    const val LONG_TRACK_MS = 15 * 60_000L

    private var inited = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var appContext: Context
        private set
    lateinit var player: ExoPlayer
        private set
    lateinit var store: Store
        private set
    lateinit var effects: Effects
        private set
    val visualizer = VisualizerHub()

    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui

    private val _stats = MutableStateFlow(Stats())
    val stats: StateFlow<Stats> = _stats

    private var queueVersion = 0
    private var source = ""
    private var countedFor = -1L
    private var sleepJob: Job? = null
    private var sleepEndOfTrack = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            queueVersion++
            refresh()
            saveQueue(resetPosition = false)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            countedFor = -1L
            if (softwareFallback || ffmpegOff) {
                softwareFallback = false
                ffmpegOff = false
                applyRendererMode()
            }
            watchedItem = null
            mediaItem?.mediaId?.toLongOrNull()?.takeIf { it >= 0 }?.let { remember(it) }
            resumeLongTrack(mediaItem)
            if (sleepEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                player.pause()
                cancelSleep()
            }
            saveQueue(resetPosition = true)
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED && sleepEndOfTrack) cancelSleep()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            effects.attach(audioSessionId)
            refresh()
        }

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            checkSoftwareLoad(tracks)
            reportUnsupported(tracks)
            applyRendererMode()
            watchSoftware()
        }

        override fun onRenderedFirstFrame() {
            frameSeen = true
        }

        override fun onPlayerError(error: PlaybackException) {
            // The phone's decoder said yes and then could not do it (10-bit HEVC on some chips): retry in software.
            val decoderTrouble = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
            // The bundled software decoder itself failed: hand the video back to the phone's decoder.
            val pe = error as? ExoPlaybackException
            val swFailed = pe != null && pe.type == ExoPlaybackException.TYPE_RENDERER && pe.rendererIndex in 0 until player.rendererCount &&
                player.getRendererType(pe.rendererIndex) == C.TRACK_TYPE_VIDEO && player.getRenderer(pe.rendererIndex) !is MediaCodecVideoRenderer
            if (swFailed && !ffmpegOff) {
                giveUpSoftware("Software decoder could not play this video, using the phone's decoder.")
                player.prepare()
                player.play()
                return
            }
            if (decoderTrouble && decoderMode != 0 && !softwareFallback && _ui.value.isVideo) {
                softwareFallback = true
                applyRendererMode()
                player.prepare()
                player.play()
                return
            }
            // A file that vanished or cannot be decoded: move on rather than stall.
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
        }
    }

    /** Video decoding: 0 = hardware only, 1 = hardware first with software as backup, 2 = software first. */
    @Volatile
    var decoderMode: Int = 1
        private set

    /** When on, audio skips the phone's own decoders and goes through the bundled FFmpeg ones. */
    @Volatile
    var softwareAudio: Boolean = false
        private set

    @androidx.annotation.OptIn(UnstableApi::class)
    private val codecSelector = MediaCodecSelector { mime, secure, tunneling ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
        when {
            MimeTypes.isAudio(mime) -> if (softwareAudio) emptyList() else all
            MimeTypes.isVideo(mime) -> when {
                decoderMode == 0 -> all.filter { it.hardwareAccelerated }
                // Software first: the phone's renderer says "not supported" for these formats, so the track selector
                // gives them to the FFmpeg renderer from the very first frame, with no switching mid-playback.
                softwareFirst() && mime in ffmpegVideo -> emptyList()
                decoderMode == 2 && !ffmpegOff -> all.sortedBy { if (it.hardwareAccelerated) 1 else 0 }
                else -> all
            }
            else -> all
        }
    }

    /** True while the FFmpeg decoder is supposed to take the video formats it knows. */
    private fun softwareFirst() = (decoderMode == 2 || softwareFallback) && !ffmpegOff

    /** Set when the software decoder could not show this video (too heavy, failed, or no picture), until the next one. */
    @Volatile
    private var ffmpegOff = false

    @Volatile
    private var frameSeen = false
    private var watchedItem: String? = null
    private var watchJob: Job? = null

    private fun notice(msg: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(appContext, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun giveUpSoftware(msg: String) {
        ffmpegOff = true
        notice(msg)
        applyRendererMode()
    }

    /** Software decoding of very large pictures cannot keep up and starves the sound, so those stay on the phone's decoder. */
    private var reportedFor: String? = null

    /** Says which part of a file this phone cannot play (for example the video codec of an old AVI), instead of failing quietly. */
    private fun reportUnsupported(tracks: androidx.media3.common.Tracks) {
        val item = player.currentMediaItem?.mediaId ?: return
        if (reportedFor == item) return
        val bad = tracks.groups.filter { !it.isSupported(true) && (it.type == C.TRACK_TYPE_VIDEO || it.type == C.TRACK_TYPE_AUDIO) }
        if (bad.isEmpty()) return
        reportedFor = item
        val names = bad.joinToString(", ") { g ->
            val f = g.getTrackFormat(0)
            (if (g.type == C.TRACK_TYPE_VIDEO) "video " else "audio ") + (f.sampleMimeType ?: f.codecs ?: "unknown")
        }
        notice("Can't play: $names")
    }

    private fun checkSoftwareLoad(tracks: androidx.media3.common.Tracks) {
        if (decoderMode != 2 || softwareFallback || ffmpegOff) return
        val big = tracks.groups.any { g ->
            g.type == C.TRACK_TYPE_VIDEO && g.isSelected && (0 until g.length).any {
                val f = g.getTrackFormat(it)
                g.isTrackSelected(it) && f.width.toLong() * f.height > 2560L * 1440L
            }
        }
        if (big) {
            giveUpSoftware("This video is too large for software decoding, using the phone's decoder.")
            rebuildCodecs()
        }
    }

    /** If the software decoder is chosen but nothing has been drawn after four seconds of playing, switch back. */
    private fun watchSoftware() {
        if (!softwareFirst() || !_ui.value.isVideo) return
        val item = player.currentMediaItem?.mediaId ?: return
        if (watchedItem == item && watchJob?.isActive == true) return
        if (watchedItem != item) frameSeen = false
        watchedItem = item
        watchJob?.cancel()
        watchJob = scope.launch {
            var played = 0
            while (played < 40) {
                delay(100)
                if (frameSeen || !softwareFirst()) return@launch
                if (player.currentMediaItem?.mediaId != item) return@launch
                if (player.isPlaying) played++
            }
            giveUpSoftware("Software decoder showed no picture, using the phone's decoder.")
            rebuildCodecs()
        }
    }

    /** Turns the kick detector on or off. It only listens while the beat bounce is on screen. */
    fun beatTapOn(on: Boolean) {
        BeatTap.enabled = on
    }

    fun setDecoderMode(mode: Int) {
        decoderMode = mode.coerceIn(0, 2)
        softwareFallback = false
        ffmpegOff = false
        watchedItem = null
        frameSeen = false
        store.putInt("decoder", decoderMode)
        applyRendererMode()
        rebuildCodecs()
    }

    /** Set after the phone's decoder failed on a video, so the software one takes over until the next video. */
    @Volatile
    private var softwareFallback = false

    /** Video formats the bundled FFmpeg decoder can play. */
    private val ffmpegVideo = setOf(
        MimeTypes.VIDEO_H264, MimeTypes.VIDEO_H265, MimeTypes.VIDEO_VP8, MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_AV1,
    )

    /**
     * Decides which video decoder family plays. The phone's decoder and the FFmpeg one are both in the player, and
     * switching one off steers the video to the other: hardware only leaves just the phone's; hardware with backup
     * leaves both (the phone's first); software first leaves only FFmpeg for the formats it knows.
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    private fun applyRendererMode() {
        val selector = player.trackSelector as? DefaultTrackSelector ?: return
        // The phone's renderer is never switched off. Only the FFmpeg one is, in hardware-only mode or once it has
        // failed; which of the two gets a format is decided by what the codec selector offers.
        val params = selector.buildUponParameters()
        for (i in 0 until player.rendererCount) {
            if (player.getRendererType(i) != C.TRACK_TYPE_VIDEO) continue
            if (player.getRenderer(i) is MediaCodecVideoRenderer) continue
            params.setRendererDisabled(i, decoderMode == 0 || ffmpegOff)
        }
        selector.parameters = params.build()
    }

    fun setSoftwareAudio(on: Boolean) {
        softwareAudio = on
        store.putBool("sw_audio", on)
        rebuildCodecs()
    }

    /** The player only asks for a decoder when a stream starts, so a quick off and on makes it ask again. */
    private var rebuilding = false

    private fun rebuildCodecs() {
        // A second change while one is running needs nothing: the decoder reads the latest mode when it is created.
        if (rebuilding) return
        rebuilding = true
        val before = player.trackSelectionParameters
        val videoWasOff = before.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)
        val audioWasOff = before.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)
        player.trackSelectionParameters = before.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
        scope.launch {
            delay(120)
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, videoWasOff)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, audioWasOff).build()
            rebuilding = false
        }
    }

    @Synchronized
    @androidx.annotation.OptIn(UnstableApi::class)
    fun isReady(): Boolean = inited

    fun init(context: Context) {
        if (inited) return
        inited = true
        appContext = context.applicationContext
        store = Store(appContext)
        effects = Effects(store)
        Studio.init(store)
        // The FFmpeg extension is tried after the phone's own decoders, so it only steps in for sound the phone
        // cannot play (AC3, E-AC3, DTS, TrueHD, and so on), the most common reason a video plays without audio.
        decoderMode = store.getInt("decoder", 1)
        softwareAudio = store.getBool("sw_audio", false)
        val renderers = SonaraRenderersFactory(appContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setMediaCodecSelector(codecSelector)
            .setEnableDecoderFallback(true)
        // Seeking in files with no index (plain MP3, AAC, MPEG-TS, DVD-style streams) and a few quirks of broadcast
        // recordings. The extractor still recognises a file by its content, so a wrong or missing extension is fine.
        val extractors = androidx.media3.extractor.DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setMp3ExtractorFlags(androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
            .setTsExtractorFlags(
                androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS or
                    androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
            )
        player = ExoPlayer.Builder(appContext, renderers)
            .setMediaSourceFactory(
                dev.vidgrab.app.ui.MergeAwareFactory(androidx.media3.datasource.DefaultDataSource.Factory(appContext, androidx.media3.datasource.DataSource.Factory { dev.vidgrab.app.ui.ChunkedDataSource(androidx.media3.datasource.DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).createDataSource()) }), extractors),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.shuffleModeEnabled = store.getBool("shuffle", false)
        player.repeatMode = store.getInt("repeat", Player.REPEAT_MODE_OFF)
        player.playbackParameters = PlaybackParameters(store.getFloat("speed", 1f), store.getFloat("pitch", 1f))
        player.skipSilenceEnabled = store.loadSettings().skipSilence
        crossfadeMs = store.loadSettings().crossfadeSec * 1000L
        player.addListener(listener)
        _stats.value = Stats(store.loadCounts(), store.loadRecents())
        effects.attach(player.audioSessionId)
        applyRendererMode()
        refresh()
        scope.launch { ticker() }
        scope.launch { crossfadeLoop() }
    }

    /** Once a second: counts a play after half a song (or 30 seconds), and keeps the resume point fresh. */
    private suspend fun ticker() {
        var n = 0
        while (true) {
            delay(1000)
            if (!player.isPlaying) continue
            val id = player.currentMediaItem?.mediaId?.toLongOrNull() ?: continue
            val dur = if (player.duration == C.TIME_UNSET) 0L else player.duration
            val threshold = if (dur > 0) minOf(30_000L, dur / 2) else 30_000L
            if (id >= 0 && id != countedFor && player.currentPosition >= threshold) {
                countedFor = id
                val counts = _stats.value.counts.toMutableMap()
                counts[id] = (counts[id] ?: 0) + 1
                store.saveCounts(counts)
                _stats.value = _stats.value.copy(counts = counts)
            }
            if (++n % 5 == 0 && id >= 0) {
                store.putLong("q_pos", player.currentPosition)
                if (dur >= LONG_TRACK_MS) {
                    val pos = player.currentPosition
                    // Within the last stretch counts as finished, so it starts over next time.
                    store.putLong("lp_$id", if (pos > dur - 15_000L) 0L else pos)
                }
            }
        }
    }

    private fun remember(id: Long) {
        val list = (listOf(id) + _stats.value.recents.filter { it != id }).take(80)
        store.saveRecents(list)
        _stats.value = _stats.value.copy(recents = list)
    }

    private var widgetKey = ""

    private fun refresh() {
        val p = player
        val item = p.currentMediaItem
        val md = item?.mediaMetadata
        val dur = if (p.duration == C.TIME_UNSET) md?.extras?.getLong("dur") ?: 0L else p.duration
        _ui.value = _ui.value.copy(
            isPlaying = p.isPlaying,
            buffering = p.playbackState == Player.STATE_BUFFERING,
            currentId = item?.mediaId?.toLongOrNull() ?: -1L,
            currentIndex = if (item == null) -1 else p.currentMediaItemIndex,
            queueSize = p.mediaItemCount,
            queueVersion = queueVersion,
            title = md?.title?.toString().orEmpty(),
            artist = md?.artist?.toString().orEmpty(),
            album = md?.albumTitle?.toString().orEmpty(),
            albumId = md?.extras?.getLong("albumId", -1L) ?: -1L,
            durationMs = dur,
            shuffle = p.shuffleModeEnabled,
            repeat = p.repeatMode,
            speed = p.playbackParameters.speed,
            pitch = p.playbackParameters.pitch,
            audioSession = p.audioSessionId,
            source = source,
        )

    }

    private fun ensureService() {
        try {
            appContext.startService(Intent(appContext, PlaybackService::class.java))
        } catch (_: Throwable) {
        }
    }

    // -- starting playback -----------------------------------------------------------------------------------

    /** Puts back everything a video may have changed: speed, shuffle, repeat, tracks and volume. */
    private fun beginMusic() {
        player.shuffleModeEnabled = store.getBool("shuffle", false)
        player.repeatMode = store.getInt("repeat", Player.REPEAT_MODE_OFF)
        player.playbackParameters = PlaybackParameters(store.getFloat("speed", 1f), store.getFloat("pitch", 1f))
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .build()
        player.volume = 1f
    }

    /** Plays [items] as a video queue. The music queue is dropped from the player but stays saved for next time. */
    fun playVideos(items: List<MediaItem>, startIndex: Int) {
        if (items.isEmpty()) return
        source = "Video"
        player.shuffleModeEnabled = false
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.playbackParameters = PlaybackParameters(1f, 1f)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .build()
        player.volume = 1f
        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
        player.prepare()
        player.play()
        ensureService()
        refresh()
    }

    /** Plays [items] as an audio queue of files that are not in a music library (the finished downloads). */
    fun playAudio(items: List<MediaItem>, startIndex: Int) {
        if (items.isEmpty()) return
        source = "Downloads"
        beginMusic()
        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
        player.prepare()
        player.play()
        ensureService()
        refresh()
    }

    /** The songs on the phone, so the saved music queue can be put back when a video ends. Set by the view model. */
    @Volatile
    var library: Map<Long, Song> = emptyMap()

    /** Stops a video that nobody is watching and gets the player ready for music again, with the old queue back. */
    fun endVideo() {
        if (!_ui.value.isVideo) return
        player.pause()
        player.clearMediaItems()
        beginMusic()
        restore(library)
        refresh()
    }

    /**
     * Makes a shuffle order that starts at the song playing now. The player's own order is random with the playing song
     * anywhere in it, so "next" could have nowhere to go and the music stopped after a few songs.
     * [nextUp] are queue positions that must come right after the playing song; with [keepHistory] the songs already
     * played in this order stay behind it, so "previous" still works.
     */
    private fun reshuffle(nextUp: List<Int> = emptyList(), keepHistory: Boolean = true) {
        if (!player.shuffleModeEnabled) return
        val tl = player.currentTimeline
        val n = tl.windowCount
        if (n == 0) return
        val cur = player.currentMediaItemIndex.coerceIn(0, n - 1)
        val used = BooleanArray(n)
        val order = ArrayList<Int>(n)
        if (keepHistory) {
            val before = ArrayList<Int>()
            var i = tl.getPreviousWindowIndex(cur, Player.REPEAT_MODE_OFF, true)
            while (i != C.INDEX_UNSET && i in 0 until n && !used[i] && i != cur) {
                used[i] = true
                before.add(i)
                i = tl.getPreviousWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            order.addAll(before.asReversed())
        }
        used[cur] = true
        order.add(cur)
        for (i in nextUp) if (i in 0 until n && !used[i]) { used[i] = true; order.add(i) }
        val rest = (0 until n).filter { !used[it] }.shuffled()
        order.addAll(rest)
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
    }

    /** Shuffle on or off for whatever is playing, with a sound order when it goes on. [save] keeps it for the next start. */
    fun setShuffle(on: Boolean, save: Boolean = true) {
        player.shuffleModeEnabled = on
        if (save) store.putBool("shuffle", on)
        if (on) reshuffle(keepHistory = false)
    }

    fun playSongs(songs: List<Song>, startIndex: Int, shuffle: Boolean = false, from: String = "") {
        if (songs.isEmpty()) return
        beginMusic()
        source = from
        player.shuffleModeEnabled = shuffle
        store.putBool("shuffle", shuffle)
        player.setMediaItems(songs.map { it.toMediaItem() }, startIndex.coerceIn(0, songs.lastIndex), 0L)
        reshuffle(keepHistory = false)
        player.prepare()
        player.play()
        ensureService()
        refresh()
    }

    fun shuffleAll(songs: List<Song>, from: String = "") {
        if (songs.isEmpty()) return
        playSongs(songs, Random.nextInt(songs.size), shuffle = true, from = from)
    }

    fun playExternal(uri: Uri, name: String) {
        val item = MediaItem.Builder()
            .setMediaId("-1")
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(name)
                    .setArtist("")
                    .setExtras(Bundle().apply { putLong("albumId", -1L) })
                    .build()
            )
            .build()
        beginMusic()
        source = "Opened file"
        player.setMediaItem(item)
        player.prepare()
        player.play()
        ensureService()
    }

    fun jumpTo(index: Int) {
        if (index !in 0 until player.mediaItemCount) return
        player.seekTo(index, 0L)
        reshuffle(keepHistory = false)
        player.play()
        ensureService()
    }

    fun playNext(song: Song) {
        if (player.mediaItemCount == 0 || _ui.value.isVideo) {
            playSongs(listOf(song), 0, from = "Queue")
            return
        }
        val at = player.currentMediaItemIndex + 1
        player.addMediaItem(at, song.toMediaItem())
        reshuffle(nextUp = listOf(at))
    }

    fun addToQueue(songs: List<Song>) {
        if (songs.isEmpty()) return
        if (player.mediaItemCount == 0 || _ui.value.isVideo) {
            playSongs(songs, 0, from = "Queue")
            return
        }
        player.addMediaItems(songs.map { it.toMediaItem() })
        reshuffle()
    }

    fun removeAt(index: Int) {
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
    }

    fun moveUpNext(index: Int) {
        val cur = player.currentMediaItemIndex
        if (index == cur || index !in 0 until player.mediaItemCount) return
        val target = if (index > cur) cur + 1 else cur
        player.moveMediaItem(index, target)
        reshuffle(nextUp = listOf(target))
    }

    fun clearQueue() {
        player.clearMediaItems()
        player.stop()
        store.putLongList("q_ids", emptyList())
    }

    fun queue(): List<QueueEntry> {
        val p = player
        return (0 until p.mediaItemCount).map { i ->
            val item = p.getMediaItemAt(i)
            val md = item.mediaMetadata
            QueueEntry(
                index = i,
                id = item.mediaId.toLongOrNull() ?: -1L,
                title = md.title?.toString().orEmpty(),
                artist = md.artist?.toString().orEmpty(),
                albumId = md.extras?.getLong("albumId", -1L) ?: -1L,
                durationMs = md.extras?.getLong("dur", 0L) ?: 0L,
            )
        }
    }

    // -- transport -------------------------------------------------------------------------------------------

    private var fadeJob: Job? = null

    fun toggle() {
        val smooth = store.loadSettings().smoothPause && !_ui.value.isVideo
        fadeJob?.cancel()
        if (player.isPlaying) {
            if (smooth) {
                fadeJob = scope.launch {
                    val v0 = 1f
                    for (i in 12 downTo 1) {
                        player.volume = v0 * i / 12f
                        delay(15)
                    }
                    player.pause()
                    player.volume = v0
                }
            } else {
                player.pause()
            }
        } else {
            player.volume = if (smooth) 0f else 1f
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0L)
            player.play()
            ensureService()
            if (smooth) {
                fadeJob = scope.launch {
                    for (i in 1..12) {
                        val x = i / 12f
                        player.volume = x * x
                        delay(15)
                    }
                    player.volume = 1f
                }
            }
        }
    }

    /** Applies the settings that the player itself has to know about. */
    fun applySettings(s: Settings) {
        player.skipSilenceEnabled = s.skipSilence
        crossfadeMs = s.crossfadeSec * 1000L
    }

    private var crossfadeMs = 0L
    private var xfadeActive = false
    private var fading = false

    /**
     * Fades the end of a song out and the start of the next one in, so songs flow into each other.
     * It dips rather than overlaps, which keeps the playback gapless and needs no second player.
     */
    private suspend fun crossfadeLoop() {
        while (true) {
            delay(80)
            val ms = crossfadeMs
            if (ms <= 0L || fading || fadeJob?.isActive == true) {
                if (xfadeActive && !fading && fadeJob?.isActive != true) { player.volume = 1f; xfadeActive = false }
                continue
            }
            if (!player.isPlaying) continue
            val id = player.currentMediaItem?.mediaId?.toLongOrNull() ?: -1L
            val dur = player.duration
            if (id < 0 || dur == C.TIME_UNSET || dur <= ms * 2) {
                if (xfadeActive) { player.volume = 1f; xfadeActive = false }
                continue
            }
            val pos = player.currentPosition
            val remaining = dur - pos
            val vol = when {
                remaining < ms && player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE -> remaining.toFloat() / ms
                pos < ms / 2 -> 0.15f + 0.85f * (pos.toFloat() / (ms / 2f))
                else -> 1f
            }.coerceIn(0f, 1f)
            if (vol < 1f) {
                player.volume = vol
                xfadeActive = true
            } else if (xfadeActive) {
                player.volume = 1f
                xfadeActive = false
            }
        }
    }

    /** Audiobooks, podcasts and long mixes: pick up where they were left, if the setting is on. */
    private fun resumeLongTrack(item: MediaItem?) {
        item ?: return
        val id = item.mediaId.toLongOrNull()?.takeIf { it >= 0 } ?: return
        val dur = item.mediaMetadata.extras?.getLong("dur", 0L) ?: 0L
        if (dur < LONG_TRACK_MS || !store.loadSettings().resumeLong) return
        val saved = store.getLong("lp_$id", 0L)
        if (saved > 10_000L && saved < dur - 15_000L) player.seekTo(saved)
    }

    fun next() {
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
        else if (player.repeatMode == Player.REPEAT_MODE_ALL && player.mediaItemCount > 0) player.seekTo(0, 0L)
    }

    fun previous() {
        player.seekToPrevious()
    }

    fun seekTo(ms: Long) {
        player.seekTo(ms.coerceAtLeast(0L))
    }

    fun seekBy(deltaMs: Long) {
        val dur = if (player.duration == C.TIME_UNSET) Long.MAX_VALUE else player.duration
        player.seekTo((player.currentPosition + deltaMs).coerceIn(0L, dur))
    }

    fun toggleShuffle() {
        setShuffle(!player.shuffleModeEnabled)
    }

    fun cycleRepeat() {
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        store.putInt("repeat", player.repeatMode)
    }

    fun setSpeedPitch(speed: Float, pitch: Float) {
        val s = speed.coerceIn(0.5f, 2f)
        val pt = pitch.coerceIn(0.5f, 2f)
        player.playbackParameters = PlaybackParameters(s, pt)
        store.putFloat("speed", s)
        store.putFloat("pitch", pt)
    }

    // -- sleep timer -----------------------------------------------------------------------------------------

    fun sleepAfter(minutes: Int, finishMedia: Boolean = false) {
        cancelSleep()
        val end = SystemClock.elapsedRealtime() + minutes * 60_000L
        sleepJob = scope.launch {
            while (true) {
                val left = end - SystemClock.elapsedRealtime()
                if (left <= 0) break
                _ui.value = _ui.value.copy(sleepRemainingMs = left)
                delay(1000)
            }
            if (finishMedia) {
                // "Play last media to the end": the timer ran out, so stop when the current one finishes.
                sleepEndOfTrack = true
                _ui.value = _ui.value.copy(sleepRemainingMs = 0L, sleepEndOfTrack = true)
                return@launch
            }
            fadeOutAndPause()
            _ui.value = _ui.value.copy(sleepRemainingMs = 0L)
        }
    }

    fun sleepAtEndOfTrack() {
        cancelSleep()
        sleepEndOfTrack = true
        _ui.value = _ui.value.copy(sleepEndOfTrack = true)
    }

    fun cancelSleep() {
        sleepJob?.cancel()
        sleepJob = null
        sleepEndOfTrack = false
        _ui.value = _ui.value.copy(sleepRemainingMs = 0L, sleepEndOfTrack = false)
    }

    private suspend fun fadeOutAndPause() {
        fading = true
        val v0 = 1f
        for (i in 20 downTo 1) {
            player.volume = v0 * i / 20f
            delay(150)
        }
        player.pause()
        player.volume = v0
        fading = false
    }

    // -- remembering the queue -------------------------------------------------------------------------------

    private fun saveQueue(resetPosition: Boolean) {
        val p = player
        // A video queue must not overwrite the music queue that is waiting to be restored.
        if ((0 until p.mediaItemCount).any { (p.getMediaItemAt(it).mediaId.toLongOrNull() ?: 0L) <= -2L }) return
        val ids = (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).mediaId.toLongOrNull()?.takeIf { id -> id >= 0 } }
        store.putLongList("q_ids", ids)
        store.putInt("q_idx", p.currentMediaItemIndex.coerceAtLeast(0))
        if (resetPosition) store.putLong("q_pos", 0L)
    }

    /** Puts the last queue back, paused at the place it was left. */
    fun restore(library: Map<Long, Song>) {
        if (player.mediaItemCount > 0) return
        val ids = store.getLongList("q_ids")
        val items = ids.mapNotNull { library[it]?.toMediaItem() }
        if (items.isEmpty()) return
        beginMusic()
        val idx = store.getInt("q_idx", 0).coerceIn(0, items.lastIndex)
        player.setMediaItems(items, idx, store.getLong("q_pos", 0L))
        reshuffle(keepHistory = false)
        player.prepare()
        player.pause()
    }
}
