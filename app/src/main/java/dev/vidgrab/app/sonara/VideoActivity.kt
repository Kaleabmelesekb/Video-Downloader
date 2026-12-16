@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.vidgrab.app.sonara

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.vidgrab.app.sonara.data.Cue
import dev.vidgrab.app.sonara.data.Subtitles
import dev.vidgrab.app.sonara.data.Video
import dev.vidgrab.app.sonara.player.PlayerHub
import dev.vidgrab.app.sonara.ui.VideoPlayerScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** A subtitle file the person loaded, parsed and ready to draw. */
class ExternalSub(val name: String, val uri: Uri?, val cues: List<Cue>)

/**
 * The video player screen. The picture is drawn here, but the playback itself lives in [PlayerHub], the same player
 * that plays music. That is what gives videos background sound, notification controls, the equalizer and the sleep
 * timer for free, and keeps a video and a song from ever playing over each other.
 */
class VideoActivity : ComponentActivity() {
    val player: ExoPlayer get() = PlayerHub.player

    /** True while the video floats in its small picture-in-picture window. */
    var pipActive by mutableStateOf(false)

        private set

    /** The last screenshot, shown for a few seconds with share and delete. */
    class Shot(val uri: Uri, val bmp: Bitmap)

    var lastShot by mutableStateOf<Shot?>(null)

    fun shareShot() {
        val s = lastShot ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, s.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Share screenshot"))
    }

    fun deleteShot() {
        val s = lastShot ?: return
        try { contentResolver.delete(s.uri, null, null) } catch (_: Throwable) { }
        lastShot = null
        toast("Screenshot deleted")
    }

    /** Something went wrong with the current video. Shown on the picture, cleared on the next one. */
    var errorText by mutableStateOf<String?>(null)
        private set

    val externalSubs = mutableStateListOf<ExternalSub>()
    var activeExternal by mutableStateOf(-1)
    var subtitleDelayMs by mutableLongStateOf(0L)

    /** Keep the sound going when the app is left. Starts from the setting, can be changed for this session. */
    var backgroundPlay by mutableStateOf(false)

    private var autoPip = true
    private var enhancer: LoudnessEnhancer? = null
    private var finishedForGood = false
    /** Opened from the player on a video page: going back must leave the video playing there. */
    private val fromPage by lazy { intent.getBooleanExtra(EXTRA_INLINE, false) }
    private var probedFor: String? = null

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {
            }
            currentSubKey()?.let { PlayerHub.store.putString(it, uri.toString()) }
            loadSubtitle(uri, select = true)
        }
    }

    // -- start -----------------------------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlayerHub.init(applicationContext)

        val resuming = intent.getBooleanExtra(EXTRA_RESUME, false) && PlayerHub.ui.value.isVideo
        if (!resuming) {
            val (items, start) = buildQueue(intent)
            if (items.isEmpty()) {
                finish()
                return
            }
            PlayerHub.playVideos(items, start)
        }

        val settings = PlayerHub.store.loadSettings()
        autoPip = settings.autoPip
        backgroundPlay = settings.bgVideo
        player.skipSilenceEnabled = settings.skipSilence
        player.addListener(listener)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()

        attachEnhancer(player.audioSessionId)
        restoreSubtitleFor(currentSubKey())
        registerPipReceiver()

        setContent {
            dev.vidgrab.app.ui.VidgrabTheme {
                VideoPlayerScreen(this)
            }
        }
        if (intent.getBooleanExtra(EXTRA_POPUP, false)) window.decorView.postDelayed({ enterPip() }, 400)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Another video was opened while this screen was up: start it.
        if (!intent.getBooleanExtra(EXTRA_RESUME, false)) {
            val (items, start) = buildQueue(intent)
            if (items.isNotEmpty()) {
                externalSubs.clear()
                activeExternal = -1
                PlayerHub.playVideos(items, start)
            }
        }
    }

    // -- the queue -------------------------------------------------------------------------------------------

    private fun buildQueue(i: Intent): Pair<List<MediaItem>, Int> {
        val ids = i.getLongArrayExtra(EXTRA_IDS)
        val titles = i.getStringArrayExtra(EXTRA_TITLES)
        if (ids != null && titles != null && ids.size == titles.size && ids.isNotEmpty()) {
            val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val items = ids.indices.map { n ->
                MediaItem.Builder()
                    .setMediaId(PlayerHub.videoMediaId(ids[n]))
                    .setUri(ContentUris.withAppendedId(base, ids[n]))
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(titles[n]).build())
                    .build()
            }
            return items to i.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, items.lastIndex)
        }
        val uri = i.data ?: return emptyList<MediaItem>() to 0
        var name = i.getStringExtra(EXTRA_TITLE) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
        if (uri.scheme == "content" && i.getStringExtra(EXTRA_TITLE) == null) {
            try {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0)?.let { name = it }
                }
            } catch (_: Throwable) {
            }
        }
        // Opened from a file manager or a link: a number that cannot clash with MediaStore ids keeps its resume point.
        val key = (1L shl 50) or (uri.toString().hashCode().toLong() and 0xffffffffL)
        val item = MediaItem.Builder()
            .setMediaId(PlayerHub.videoMediaId(key))
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(name.substringBeforeLast('.')).build())
            .build()
        return listOf(item) to 0
    }

    /** Where this video's subtitle is remembered: by library id, or by address for a file opened from elsewhere or a stream. */
    private fun subKeyOf(item: MediaItem?): String? {
        item ?: return null
        PlayerHub.videoIdOf(item.mediaId)?.let { return "sub_$it" }
        val uri = item.localConfiguration?.uri?.toString() ?: return null
        return "sub_u" + Integer.toHexString(uri.hashCode())
    }

    private fun currentSubKey(): String? = subKeyOf(player.currentMediaItem)

    fun currentVideoId(): Long? = player.currentMediaItem?.mediaId?.let { PlayerHub.videoIdOf(it) }

    // -- resume points and errors ----------------------------------------------------------------------------

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            errorText = null
            if (player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).build()
            }
            // A different video starts with none of the last one's subtitles, whatever kind of video it is.
            externalSubs.clear()
            activeExternal = -1
            subtitleDelayMs = 0L
            val id = mediaItem?.mediaId?.let { PlayerHub.videoIdOf(it) }
            if (id != null) {
                val saved = PlayerHub.store.videoPosition(id)
                if (saved > 5_000L && player.currentPosition < 2_000L) player.seekTo(saved)
            }
            restoreSubtitleFor(subKeyOf(mediaItem))
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED) {
                val id = currentVideoId() ?: return
                PlayerHub.store.setVideoPosition(id, 0L)
                PlayerHub.store.markWatched(id)
            }
            if (state == Player.STATE_READY) errorText = null
        }

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            if (player.playbackState != Player.STATE_READY) return
            val item = player.currentMediaItem ?: return
            val uri = item.localConfiguration?.uri ?: return
            if (uri.scheme != "content" && uri.scheme != "file") return
            if (probedFor == item.mediaId) return
            val hasPicture = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSupported(true) }
            val hasSound = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSupported(true) }
            if (hasPicture && hasSound) return
            probedFor = item.mediaId
            // Something in the file is not playing: look in its header for what it is, and say so.
            lifecycleScope.launch {
                val streams = withContext(Dispatchers.IO) {
                    try {
                        contentResolver.openInputStream(uri)?.use { dev.vidgrab.app.sonara.data.AviProbe.read(it) } ?: emptyList()
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
                val video = streams.firstOrNull { it.video }
                val audio = streams.firstOrNull { !it.video }
                val parts = buildList {
                    if (!hasPicture && video != null) add("picture: ${video.name} (${video.code})")
                    if (!hasSound && audio != null) add("sound: ${audio.name} (${audio.code})")
                }
                if (parts.isNotEmpty()) {
                    Toast.makeText(this@VideoActivity, "This phone can't play this file's " + parts.joinToString(" and "), Toast.LENGTH_LONG).show()
                } else if (!hasPicture && streams.isNotEmpty()) {
                    Toast.makeText(this@VideoActivity, "No usable picture in this file", Toast.LENGTH_LONG).show()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val detail = "\n(${error.errorCodeName}" + (error.cause?.message?.let { ": ${it.take(160)}" } ?: "") + ")"
            errorText = when (error.errorCode) {
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED -> "This video's format is not supported on this phone.$detail"
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "The file is gone."
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Can't reach the stream. Check your connection."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> "Sonara can't read this file's container.$detail"
                else -> "This video can't be played.$detail"
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            attachEnhancer(audioSessionId)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePipParams()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            followVideoShape(videoSize)
            updatePipParams()
        }
    }

    fun retry() {
        errorText = null
        player.prepare()
        player.play()
    }

    fun saveProgress() {
        val id = currentVideoId() ?: return
        val dur = player.duration
        val pos = player.currentPosition
        when {
            dur == C.TIME_UNSET || dur <= 0 -> Unit
            pos > dur - 10_000L -> {
                PlayerHub.store.setVideoPosition(id, 0L)
                PlayerHub.store.markWatched(id)
            }
            pos > 5_000L -> PlayerHub.store.setVideoPosition(id, pos)
        }
    }

    // -- the window ------------------------------------------------------------------------------------------

    private fun hideBars() {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    fun brightness(): Float = window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f

    fun setBrightness(v: Float) {
        window.attributes = window.attributes.also { it.screenBrightness = v.coerceIn(0.01f, 1f) }
    }

    fun toggleRotation() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private var orientationFollowed = -1L

    /** A wide video turns the phone sideways once, the way MX does. After that the rotate button is in charge. */
    fun followVideoShape(size: VideoSize) {
        if (size.width <= 0 || size.height <= 0) return
        val key = size.width * 100_000L + size.height
        if (key == orientationFollowed) return
        orientationFollowed = key
        requestedOrientation = if (size.width >= size.height) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    // -- volume above 100% -----------------------------------------------------------------------------------

    private fun attachEnhancer(session: Int) {
        enhancer?.release()
        enhancer = null
        if (session == 0 || session == C.AUDIO_SESSION_ID_UNSET) return
        try {
            enhancer = LoudnessEnhancer(session).also { it.enabled = false }
        } catch (_: Throwable) {
        }
        boost = boost
    }

    /** 0 to 1: how far into the extra half of the volume (100% to 200%) the person has gone. */
    var boost: Float = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            try {
                enhancer?.let {
                    it.setTargetGain((field * 1000).roundToInt())
                    it.enabled = field > 0f
                }
            } catch (_: Throwable) {
            }
        }

    // -- picture in picture ----------------------------------------------------------------------------------

    private fun pipParams(): PictureInPictureParams {
        val s = player.videoSize
        val ratio = if (s.width > 0 && s.height > 0) (s.width.toFloat() / s.height).coerceIn(0.43f, 2.3f) else 16f / 9f
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 1000).roundToInt(), 1000))
        if (Build.VERSION.SDK_INT >= 26) {
            val playing = player.isPlaying
            val action = RemoteAction(
                Icon.createWithResource(this, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                if (playing) "Pause" else "Play", if (playing) "Pause" else "Play",
                PendingIntent.getBroadcast(this, 1, Intent(ACTION_PIP_TOGGLE).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE),
            )
            b.setActions(listOf(action))
        }
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(autoPip && player.isPlaying)
        return b.build()
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT < 26) return
        try {
            setPictureInPictureParams(pipParams())
        } catch (_: Throwable) {
        }
    }

    fun enterPip() {
        if (Build.VERSION.SDK_INT < 26) return
        try {
            enterPictureInPictureMode(pipParams())
        } catch (_: Throwable) {
        }
    }

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_PIP_TOGGLE) {
                if (player.isPlaying) player.pause() else player.play()
            }
        }
    }

    private fun registerPipReceiver() {
        ContextCompat.registerReceiver(this, pipReceiver, IntentFilter(ACTION_PIP_TOGGLE), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (autoPip && player.isPlaying && Build.VERSION.SDK_INT < 31) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipActive = isInPictureInPictureMode
    }

    // -- subtitles you bring yourself ------------------------------------------------------------------------

    fun pickSubtitle() = subtitlePicker.launch(arrayOf("*/*"))

    private fun restoreSubtitleFor(key: String?) {
        key ?: return
        val saved = PlayerHub.store.getString(key, "")
        if (saved.isNotBlank()) {
            try {
                loadSubtitle(Uri.parse(saved), select = true, quiet = true)
            } catch (_: Throwable) {
            }
        }
    }

    private fun loadSubtitle(uri: Uri, select: Boolean, quiet: Boolean = false) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val name = queryName(uri)
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
                    ExternalSub(name, uri, Subtitles.parse(name, bytes))
                } catch (_: Throwable) {
                    null
                }
            }
            if (result == null || result.cues.isEmpty()) {
                if (!quiet) Toast.makeText(this@VideoActivity, "Could not read that subtitle file", Toast.LENGTH_SHORT).show()
                return@launch
            }
            externalSubs.removeAll { it.uri == uri }
            externalSubs.add(result)
            if (select) selectExternal(externalSubs.lastIndex)
        }
    }

    private fun queryName(uri: Uri): String {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Subtitles"
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { name = it }
            }
        } catch (_: Throwable) {
        }
        return name
    }

    /** Keeps a subtitle downloaded from the internet next to the app, remembers it for this video and shows it. */
    fun applyDownloadedSubtitle(name: String, bytes: ByteArray): Boolean {
        val cues = Subtitles.parse(name, bytes)
        if (cues.isEmpty()) return false
        val dir = java.io.File(filesDir, "subs").apply { mkdirs() }
        val file = java.io.File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        file.writeBytes(bytes)
        val uri = Uri.fromFile(file)
        currentSubKey()?.let { PlayerHub.store.putString(it, uri.toString()) }
        externalSubs.removeAll { it.name == name }
        externalSubs.add(ExternalSub(name, uri, cues))
        selectExternal(externalSubs.lastIndex)
        return true
    }

    /** Copies a subtitle track out of the video file so its timing can be shifted. [nth] counts the video's own subtitle tracks. */
    fun unlockEmbedded(nth: Int, label: String) {
        val uri = player.currentMediaItem?.localConfiguration?.uri ?: return
        toast("Reading subtitles…")
        lifecycleScope.launch {
            val cues = withContext(Dispatchers.IO) { dev.vidgrab.app.sonara.data.EmbeddedSubs.extract(applicationContext, uri, nth) }
            if (cues.isEmpty()) {
                toast("Could not read that track. Bitmap subtitles can't be shifted.")
                return@launch
            }
            val name = "$label (adjustable)"
            externalSubs.removeAll { it.name == name }
            externalSubs.add(ExternalSub(name, null, cues))
            selectExternal(externalSubs.lastIndex)
        }
    }

    /** Show one of the loaded subtitle files, or -1 to go back to the video's own tracks. */
    fun selectExternal(index: Int) {
        activeExternal = index
        // The player's own subtitles step aside while a file is showing.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, index >= 0).build()
    }


    // -- screenshot, delete, rename --------------------------------------------------------------------------

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    /** Saves the frame on screen to Pictures/Sonara. */
    fun screenshot(view: PlayerView?) {
        val tv = view?.videoSurfaceView as? android.view.TextureView
        if (tv != null) {
            val b = tv.bitmap
            if (b != null) saveScreenshot(b) else toast("Could not capture this frame")
            return
        }
        val sv = view?.videoSurfaceView as? SurfaceView
        if (sv == null || sv.width <= 0 || sv.height <= 0) {
            toast("Nothing to capture yet")
            return
        }
        if (Build.VERSION.SDK_INT < 29) {
            toast("Screenshots need Android 10 or newer")
            return
        }
        val bmp = Bitmap.createBitmap(sv.width, sv.height, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(sv, bmp, { result ->
                if (result == PixelCopy.SUCCESS) saveScreenshot(bmp) else toast("Could not capture this frame")
            }, Handler(Looper.getMainLooper()))
        } catch (_: Throwable) {
            toast("Could not capture this frame")
        }
    }

    private fun saveScreenshot(bmp: Bitmap) {
        lifecycleScope.launch {
            var savedUri: Uri? = null
            val ok = withContext(Dispatchers.IO) {
                try {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "Sonara_${System.currentTimeMillis()}.jpg")
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Sonara")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
                    savedUri = uri
                    contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(uri, values, null, null)
                    true
                } catch (_: Throwable) {
                    false
                }
            }
            if (ok) savedUri?.let { lastShot = Shot(it, bmp) }
            toast(if (ok) "Saved to Pictures/Sonara" else "Could not save the screenshot")
        }
    }

    private fun libraryUri(): Uri? {
        val id = currentVideoId() ?: return null
        if (id >= (1L shl 50)) {
            toast("Only videos from your library can be changed")
            return null
        }
        return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    }

    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == RESULT_OK) afterRemoved()
    }

    private fun afterRemoved() {
        player.removeMediaItem(player.currentMediaItemIndex)
        if (player.mediaItemCount == 0) finish()
    }

    fun deleteCurrent() {
        val uri = libraryUri() ?: return
        if (Build.VERSION.SDK_INT >= 30) {
            val pi = MediaStore.createDeleteRequest(contentResolver, listOf(uri))
            deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        } else {
            try {
                if (contentResolver.delete(uri, null, null) > 0) afterRemoved() else toast("Could not delete this video")
            } catch (_: Throwable) {
                toast("Could not delete this video")
            }
        }
    }

    private var pendingName: String? = null

    private val renameLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == RESULT_OK) pendingName?.let { applyRename(it) }
        pendingName = null
    }

    fun renameCurrent(name: String) {
        val uri = libraryUri() ?: return
        pendingName = name
        if (Build.VERSION.SDK_INT >= 30) {
            val pi = MediaStore.createWriteRequest(contentResolver, listOf(uri))
            renameLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        } else {
            applyRename(name)
            pendingName = null
        }
    }

    private fun applyRename(name: String) {
        val uri = libraryUri() ?: return
        val current = queryName(uri)
        val ext = current.substringAfterLast('.', "")
        val fileName = if (name.contains('.') || ext.isEmpty()) name else "$name.$ext"
        try {
            val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, fileName) }
            if (contentResolver.update(uri, values, null, null) <= 0) {
                toast("Could not rename this video")
                return
            }
        } catch (_: Throwable) {
            toast("Could not rename this video")
            return
        }
        // Show the new name without losing the place.
        val item = player.currentMediaItem ?: return
        val index = player.currentMediaItemIndex
        val pos = player.currentPosition
        val playing = player.isPlaying
        player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setTitle(name.substringBeforeLast('.')).build()).build())
        player.seekTo(index, pos)
        if (playing) player.play()
        toast("Renamed")
    }

    // -- sharing ---------------------------------------------------------------------------------------------

    fun shareCurrent() {
        val uri = player.currentMediaItem?.localConfiguration?.uri ?: return
        val send = Intent(Intent.ACTION_SEND)
            .setType("video/*")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, "Share video"))
    }

    // -- lifecycle -------------------------------------------------------------------------------------------

    override fun onStart() {
        super.onStart()
        // The picture was switched off while the screen was away; switch it back on.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).build()
    }

    override fun onStop() {
        super.onStop()
        saveProgress()
        if (isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            // The floating window was closed.
            finishedForGood = true
            player.pause()
            finishAndRemoveTask()
            return
        }
        if (isInPictureInPictureMode) return
        if (fromPage && isFinishing) return
        if (backgroundPlay && player.isPlaying) {
            // Sound only: no point decoding pictures nobody sees.
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        } else {
            player.pause()
        }
    }

    override fun onDestroy() {
        player.removeListener(listener)
        try {
            unregisterReceiver(pipReceiver)
        } catch (_: Throwable) {
        }
        enhancer?.release()
        enhancer = null
        if (isFinishing) {
            saveProgress()
            if (finishedForGood || !(fromPage || (backgroundPlay && player.isPlaying))) PlayerHub.endVideo()
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_IDS = "ids"
        private const val EXTRA_TITLES = "titles"
        private const val EXTRA_INDEX = "index"
        private const val EXTRA_RESUME = "resume"
        private const val EXTRA_POPUP = "popup"
        private const val EXTRA_INLINE = "inline"
        private const val EXTRA_TITLE = "title"
        private const val ACTION_PIP_TOGGLE = "dev.vidgrab.app.sonara.PIP_TOGGLE"

        /** Opens [videos] with [index] first. Long lists are trimmed around the chosen one to stay inside the Intent size limit. */
        fun start(context: Context, videos: List<Video>, index: Int) {
            if (videos.isEmpty()) return
            val from = (index - 150).coerceAtLeast(0)
            val window = videos.subList(from, minOf(videos.size, from + 300))
            val i = Intent(context, VideoActivity::class.java)
                .putExtra(EXTRA_IDS, window.map { it.id }.toLongArray())
                .putExtra(EXTRA_TITLES, window.map { it.title }.toTypedArray())
                .putExtra(EXTRA_INDEX, index - from)
            if (context !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }

        /** Plays a link: a file, or an HLS or DASH stream. */
        fun startUrl(context: Context, url: String) {
            val i = Intent(context, VideoActivity::class.java).setData(Uri.parse(url.trim()))
            if (context !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }

        /** Plays a file on the phone (a finished download) under its own title. */
        fun startFile(context: Context, uri: Uri, title: String) {
            val i = Intent(context, VideoActivity::class.java).setData(uri).putExtra(EXTRA_TITLE, title)
            if (context !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }

        /** Previews a link before it is downloaded: one address, or a picture and a sound played together. */
        fun startStream(context: Context, url: String, audioUrl: String?, title: String, headers: Map<String, String>, popup: Boolean = false) {
            dev.vidgrab.app.ui.StreamHeaders.headers = headers
            val uri = if (audioUrl == null) Uri.parse(url)
            else Uri.parse("vgmerge://stream?v=" + Uri.encode(url) + "&a=" + Uri.encode(audioUrl))
            val i = Intent(context, VideoActivity::class.java).setData(uri).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_POPUP, popup)
            if (context !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }

        /** Moves the video that is playing into a small floating window (picture in picture). */
        fun popup(context: Context) {
            val i = Intent(context, VideoActivity::class.java).putExtra(EXTRA_RESUME, true).putExtra(EXTRA_POPUP, true).putExtra(EXTRA_INLINE, true)
            if (context !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }

        /** Comes back to a video that is already playing, for example from the mini player. */
        fun resume(context: Context) {
            val i = Intent(context, VideoActivity::class.java).putExtra(EXTRA_RESUME, true).putExtra(EXTRA_INLINE, true)
            if (context !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }
    }
}
