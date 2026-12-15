@file:OptIn(androidx.media3.common.util.UnstableApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.vidgrab.app.sonara.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color as AColor
import android.media.AudioManager
import android.os.BatteryManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.animation.core.tween
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import dev.vidgrab.app.sonara.VideoActivity
import dev.vidgrab.app.sonara.data.Subtitles
import dev.vidgrab.app.sonara.player.CastHub
import dev.vidgrab.app.sonara.player.PlayerHub
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Everything shown on top of the picture that is not a control: seek time, side bars, skip bubbles. */
private sealed interface Hud {
    data class Message(val text: String) : Hud
    data class Seek(val to: Long, val diffSec: Long) : Hud
    data class Bar(val icon: ImageVector, val fraction: Float, val label: String, val left: Boolean) : Hud
    data class Skip(val seconds: Int, val forward: Boolean) : Hud
}

/** The look of subtitles, shared by the player's own and by loaded files. */
class SubtitleStyle(size: Float, color: Int, background: Int, bottom: Float, font: Int = 0) {
    var font by mutableIntStateOf(font)
    var size by mutableFloatStateOf(size)
    var color by mutableIntStateOf(color)
    var background by mutableIntStateOf(background)
    var bottom by mutableFloatStateOf(bottom)

    fun save() {
        val s = PlayerHub.store
        s.putFloat("sub_size", size)
        s.putInt("sub_color", color)
        s.putInt("sub_bg", background)
        s.putFloat("sub_bottom", bottom)
        s.putInt("sub_font", font)
    }

    companion object {
        val Colors = listOf(0xFFFFFFFF.toInt(), 0xFFFFE066.toInt(), 0xFF7FE7FF.toInt(), 0xFF9CFF9C.toInt())
        val BackgroundNames = listOf("Outline", "Box", "None")
        fun load(): SubtitleStyle {
            val s = PlayerHub.store
            return SubtitleStyle(s.getFloat("sub_size", 1f), s.getInt("sub_color", Colors[0]), s.getInt("sub_bg", 0), s.getFloat("sub_bottom", 0.08f), s.getInt("sub_font", 0))
        }
    }
}

@Composable
fun VideoPlayerScreen(activity: VideoActivity) {
    val player = activity.player
    val ui by PlayerHub.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val config = LocalConfiguration.current
    val compact = config.screenWidthDp < 520
    val vp = remember { VideoPrefs() }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var controls by remember { mutableStateOf(vp.showAtStart.v) }
    var actionsOpen by remember { mutableStateOf(false) }
    var touch by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
    val shotScope = androidx.compose.runtime.rememberCoroutineScope()
    var locked by remember { mutableStateOf(false) }
    var aspectAll by remember { mutableStateOf(PlayerHub.store.getBool("vp_aspect_apply", false)) }
    var aspectMode by remember { mutableStateOf(if (aspectAll) PlayerHub.store.getString("vp_aspect_all", "fit").ifBlank { "fit" } else "fit") }
    var resize by remember {
        mutableIntStateOf(
            when (aspectMode) {
                "fit" -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                "crop" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            },
        )
    }
    var abPanel by remember { mutableStateOf(false) }
    var enhance by remember { mutableStateOf(PlayerHub.store.getBool("vp_enhance", false)) }
    val sparks = remember { androidx.compose.runtime.mutableStateListOf<SparkPoint>() }
    var backAt by remember { mutableLongStateOf(0L) }
    val topItems = remember {
        listOf("audio" to "Audio track", "subs" to "Subtitles", "cast" to "Cast", "decoder" to "Hardware acceleration", "enhance" to "Smart Enhance", "pip" to "Popup window", "aspect" to "Zoom / aspect ratio")
    }
    var topKeys by remember {
        mutableStateOf(
            PlayerHub.store.getString("vp_top", "?").let { if (it == "?") setOf("audio", "subs", "cast", "decoder") else it.split(',').filter { k -> k.isNotBlank() }.toSet() },
        )
    }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var panel by remember { mutableStateOf<String?>(null) }
    var mirror by remember { mutableStateOf(false) }
    var flip by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(PlayerHub.player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)) }
    var decoder by remember { mutableIntStateOf(PlayerHub.decoderMode) }
    var shortcuts by remember { mutableStateOf(PlayerHub.store.getBool("vp_shortcuts", true)) }
    val viewRef = remember { arrayOfNulls<PlayerView>(1) }
    val allKeys = remember { listOf("night", "customise", "shuffle", "mute", "sleep", "ab", "effect", "eq", "speed", "shot", "bg", "rotate", "loop", "mirror", "flip", "pip", "bookmark", "skip", "jump") }
    var enabledKeys by remember {
        mutableStateOf(PlayerHub.store.getString("vp_actions", "").split(',').filter { it.isNotBlank() }.toSet().ifEmpty { setOf("sleep", "speed", "eq", "shot", "bg", "rotate") })
    }
    var scrub by remember { mutableStateOf<Float?>(null) }
    var boosted by remember { mutableStateOf(false) }
    var speedBefore by remember { mutableFloatStateOf(1f) }
    var abA by remember { mutableStateOf<Long?>(null) }
    var abB by remember { mutableStateOf<Long?>(null) }
    var night by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf("") }
    var battery by remember { mutableIntStateOf(-1) }
    val subStyle = remember { SubtitleStyle.load() }
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val seekStep = remember { PlayerHub.store.loadSettings().seekStepSec.coerceIn(3, 60) * 1000L }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(player) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var n = 0
            while (true) {
                position = player.currentPosition
                duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                val a = abA
                val b = abB
                if (a != null && b != null && position >= b) player.seekTo(a)
                if (++n % (if (abB != null) 60 else 20) == 0) activity.saveProgress()
                delay(if (abB != null) 80L else 250L)
            }
        }
    }
    LaunchedEffect(Unit) {
        val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
        while (true) {
            clock = fmt.format(Date())
            battery = try {
                (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            } catch (_: Throwable) {
                -1
            }
            delay(20_000)
        }
    }
    // The controls stay up while you are choosing: any tap or scroll on them restarts the wait, and an opened list stays.
    LaunchedEffect(controls, ui.isPlaying, panel, scrub, touch, actionsOpen, rowState.isScrollInProgress) {
        if (vp.hideEnabled.v && controls && ui.isPlaying && panel == null && scrub == null && !actionsOpen && !rowState.isScrollInProgress) {
            delay((vp.hideSecs.v * 1000).toLong())
            controls = false
        }
    }
    LaunchedEffect(vp.orientation.v) {
        when (vp.orientation.v) {
            1 -> activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            2 -> activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            3 -> activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }
    LaunchedEffect(hud) {
        if (hud != null) {
            delay(if (hud is Hud.Skip) 650L else 900L)
            hud = null
        }
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onTrackSelectionParametersChanged(parameters: androidx.media3.common.TrackSelectionParameters) {
                muted = parameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }

    fun open(name: String) {
        panel = name
        controls = false
    }

    fun toggleAb() {
        when {
            abA == null -> { abA = player.currentPosition; hud = Hud.Message("A set at ${fmtTime(abA!!)}") }
            abB == null -> {
                val t = player.currentPosition
                if (t > abA!! + 500) { abB = t; hud = Hud.Message("Repeating A–B") } else hud = Hud.Message("B must be after A")
            }
            else -> { abA = null; abB = null; hud = Hud.Message("A–B repeat off") }
        }
    }

    fun pickAspect(id: String) {
        zoom = 1f; panX = 0f; panY = 0f
        aspectMode = id
        resize = when (id) {
            "fit" -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            "crop" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        }
        if (aspectAll) PlayerHub.store.putString("vp_aspect_all", id)
        hud = Hud.Message(AspectModes.firstOrNull { it.first == id }?.second ?: id)
    }

    fun cycleAspect() = pickAspect(
        when (aspectMode) {
            "fit" -> "crop"
            "crop" -> "stretch"
            else -> "fit"
        },
    )

    val actions = listOf(
        QuickAction("night", "Night Mode", Icons.Rounded.NightsStay, night) { night = !night },
        QuickAction("customise", "Customise Items", Icons.Rounded.Edit) { open("customise") },
        QuickAction("shuffle", "Shuffle", Icons.Rounded.Shuffle, ui.shuffle) {
            PlayerHub.setShuffle(!player.shuffleModeEnabled, save = false)
            hud = Hud.Message(if (player.shuffleModeEnabled) "Shuffle on" else "Shuffle off")
        },
        QuickAction("mute", "Mute", if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, muted) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !muted).build()
        },
        QuickAction("sleep", "Sleep Timer", Icons.Rounded.Timer, ui.sleepRemainingMs > 0 || ui.sleepEndOfTrack) { open("sleep") },
        QuickAction("ab", "A - B Repeat", Icons.Rounded.SwapHoriz, abPanel) {
            abPanel = !abPanel
            if (!abPanel) { abA = null; abB = null } else { panel = null; controls = false }
        },
        QuickAction("effect", "Audio Effect", Icons.Rounded.GraphicEq) { open("fx") },
        QuickAction("eq", "Equalizer", Icons.Rounded.Tune) { open("eq") },
        QuickAction("speed", "Speed", Icons.Rounded.Speed, abs(ui.speed - 1f) > 0.01f, speedLabel(ui.speed).uppercase()) { open("speed") },
        QuickAction("shot", "Screenshot", Icons.Rounded.CameraAlt) {
            // Clear the controls so the picture is what you see, then take the frame and flash to confirm.
            controls = false
            actionsOpen = false
            shotScope.launch {
                delay(180)
                activity.screenshot(viewRef[0])
                flash = true
                delay(70)
                flash = false
            }
        },
        QuickAction("bg", "Background Play", Icons.Rounded.Headphones, activity.backgroundPlay) {
            activity.backgroundPlay = !activity.backgroundPlay
            hud = Hud.Message(if (activity.backgroundPlay) "Sound keeps playing when you leave" else "Background play off")
        },
        QuickAction("rotate", "Screen Rotation", Icons.Rounded.ScreenRotation) { activity.toggleRotation() },
        QuickAction("loop", "Loop", if (ui.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, ui.repeat != Player.REPEAT_MODE_OFF) {
            player.repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
            hud = Hud.Message(when (player.repeatMode) { Player.REPEAT_MODE_ONE -> "Loop this video"; Player.REPEAT_MODE_ALL -> "Loop all"; else -> "Loop off" })
        },
        QuickAction("mirror", "Mirror Mode", Icons.Rounded.Flip, mirror) { mirror = !mirror },
        QuickAction("flip", "Vertical Flip", Icons.Rounded.Flip, flip) { flip = !flip },
        QuickAction("pip", "Popup Window", Icons.Rounded.PictureInPictureAlt) { activity.enterPip() },
        QuickAction("bookmark", "Bookmark", Icons.Rounded.Bookmark) { open("bookmarks") },
        QuickAction("skip", "Skip 85 s", Icons.Rounded.FastForward) {
            player.seekTo((player.currentPosition + 85_000L).coerceAtMost(if (duration > 0) duration else Long.MAX_VALUE))
            hud = Hud.Message("+85 s")
        },
        QuickAction("jump", "Jump to time", Icons.Rounded.Schedule) { open("jump") },
    )
    val tools = listOf(
        QuickAction("settings", "Settings", Icons.Rounded.Settings) { panel = "vsettings" },
        QuickAction("trim", "Cut a clip", Icons.Rounded.ContentCut) { panel = "trim" },
        QuickAction("delete", "Delete", Icons.Rounded.Delete) { panel = null; activity.deleteCurrent() },
        QuickAction("rename", "Rename", Icons.Rounded.DriveFileRenameOutline) { panel = "rename" },
        QuickAction("lock", "Lock", Icons.Rounded.Lock) { panel = null; locked = true; controls = false; hud = Hud.Message("Locked") },
        QuickAction("info", "Information", Icons.Rounded.Info) { panel = "info" },
        QuickAction("share", "Share", Icons.Rounded.Share) { panel = null; activity.shareCurrent() },
    )
    val quick = listOf(
        QuickAction("pip", "Popup Window", Icons.Rounded.PictureInPictureAlt) { panel = null; activity.enterPip() },
        QuickAction("aspect", "Aspect Ratio", Icons.Rounded.AspectRatio) { panel = "aspect" },
        QuickAction("bookmark", "Bookmark", Icons.Rounded.Bookmark) { panel = "bookmarks" },
        QuickAction("queue", "Up Next", Icons.Rounded.PlaylistPlay) { panel = "queue" },
        QuickAction("info", "Information", Icons.Rounded.Info) { panel = "info" },
        QuickAction("share", "Share", Icons.Rounded.Share) { panel = null; activity.shareCurrent() },
        QuickAction("more", "More", Icons.Rounded.ChevronRight) { panel = "more" },
    )

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // The picture. Pinch-zoom and pan are applied to this layer only, so the controls stay put.
        // A normal video surface cannot be flipped by the view system, so mirror, flip and Smart Enhance use a texture surface.
        val useTexture = enhance || mirror || flip
        androidx.compose.runtime.key(useTexture) {
        AndroidView(
            factory = { c ->
                (if (useTexture) android.view.LayoutInflater.from(c).inflate(dev.vidgrab.app.sonara.R.layout.player_texture, null) as PlayerView else PlayerView(c)).apply {
                    useController = false
                    this.player = PlayerHub.player
                    setKeepContentOnPlayerReset(true)
                    setShutterBackgroundColor(AColor.BLACK)
                    viewRef[0] = this
                }
            },
            update = { v ->
                v.resizeMode = resize
                (v.videoSurfaceView as? android.view.TextureView)?.let { tv ->
                    if (enhance) tv.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, enhancePaint) else tv.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
                }
                v.subtitleView?.apply {
                    val fg = subStyle.color
                    val face = SubFonts.typeface(subStyle.font)
                    when (subStyle.background) {
                        1 -> setStyle(CaptionStyleCompat(fg, 0x99000000.toInt(), AColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, AColor.BLACK, face))
                        2 -> setStyle(CaptionStyleCompat(fg, AColor.TRANSPARENT, AColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, AColor.BLACK, face))
                        else -> setStyle(CaptionStyleCompat(fg, AColor.TRANSPARENT, AColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, AColor.BLACK, face))
                    }
                    setFractionalTextSize(0.0533f * subStyle.size)
                    setBottomPaddingFraction(subStyle.bottom)
                }
            },
            onRelease = { it.player = null; viewRef[0] = null },
            modifier = (if (aspectRatioOf(aspectMode) != null) Modifier.align(Alignment.Center).aspectRatio(aspectRatioOf(aspectMode)!!) else Modifier.fillMaxSize())
                .graphicsLayer {
                    scaleX = zoom * (if (mirror) -1f else 1f)
                    scaleY = zoom * (if (flip) -1f else 1f)
                    translationX = panX
                    translationY = panY
                },
        )
        }

        // Loaded subtitle files are drawn here, which is what makes delay and the same style for every file possible.
        val ext = activity.externalSubs.getOrNull(activity.activeExternal)
        if (ext != null) {
            val lines = Subtitles.activeAt(ext.cues, position, activity.subtitleDelayMs)
            if (lines.isNotEmpty()) {
                Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.BottomCenter) {
                    val boxed = subStyle.background == 1
                    Text(
                        lines.joinToString("\n") { it.text },
                        textAlign = TextAlign.Center,
                        color = Color(subStyle.color),
                        style = TextStyle(
                            fontSize = (20 * subStyle.size).sp, lineHeight = (26 * subStyle.size).sp, fontWeight = FontWeight.SemiBold,
                            fontFamily = SubFonts.family(subStyle.font),
                            shadow = if (subStyle.background == 0) Shadow(Color.Black, blurRadius = 8f) else null,
                        ),
                        modifier = Modifier
                            .padding(bottom = (config.screenHeightDp * subStyle.bottom).dp)
                            .then(if (boxed) Modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 2.dp) else Modifier),
                    )
                }
            }
        }

        if (night) Box(Modifier.fillMaxSize().background(Color(0xFFFF9A3C).copy(alpha = 0.16f)))

        // Gestures: taps, then one handler for swipes and pinches.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(locked, seekStep) {
                    detectTapGestures(
                        onTap = { tapAt ->
                            fun toggle() { if (player.isPlaying) player.pause() else player.play() }
                            if (locked) {
                                when (vp.lockMode.v) {
                                    0 -> controls = !controls
                                    2 -> sparks.add(SparkPoint(System.nanoTime(), tapAt))
                                }
                            } else when (vp.touchAction.v) {
                                0 -> controls = !controls
                                1 -> toggle()
                                2 -> { controls = !controls; toggle() }
                                else -> if (!controls) controls = true else toggle()
                            }
                        },
                        onDoubleTap = { o ->
                            if (locked) return@detectTapGestures
                            val w = size.width
                            val step = seekStep
                            when {
                                o.x < w / 3f && vp.gDoubleSeek.v -> {
                                    player.seekTo((player.currentPosition - step).coerceAtLeast(0L))
                                    val prev = hud
                                    val total = if (prev is Hud.Skip && !prev.forward) prev.seconds + (step / 1000).toInt() else (step / 1000).toInt()
                                    hud = Hud.Skip(total, false)
                                }
                                o.x > w * 2f / 3f && vp.gDoubleSeek.v -> {
                                    player.seekTo(player.currentPosition + step)
                                    val prev = hud
                                    val total = if (prev is Hud.Skip && prev.forward) prev.seconds + (step / 1000).toInt() else (step / 1000).toInt()
                                    hud = Hud.Skip(total, true)
                                }
                                else -> if (vp.gDoublePlay.v) { if (player.isPlaying) player.pause() else player.play() }
                            }
                        },
                        onLongPress = {
                            if (locked || !vp.gLong.v) return@detectTapGestures
                            speedBefore = player.playbackParameters.speed
                            boosted = true
                            player.setPlaybackSpeed(2f)
                            hud = Hud.Message("2× speed")
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (boosted) {
                                boosted = false
                                player.setPlaybackSpeed(speedBefore)
                            }
                        },
                    )
                }
                .pointerInput(locked) {
                    if (locked) return@pointerInput
                    awaitEachGesture {
                        val first = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat()
                        val heightPx = size.height.toFloat()
                        val edge = 28.dp.toPx()
                        // A swipe that starts at the very edge belongs to the system's back and home gestures.
                        val fromEdge = first.position.x < edge || first.position.x > width - edge ||
                            first.position.y < edge || first.position.y > heightPx - edge
                        var axis = if (fromEdge) -1 else 0 // -1 ignore, 0 undecided, 1 seek, 2 brightness or volume, 3 pinch
                        var dx = 0f
                        var dy = 0f
                        var startDist = 0f
                        var startZoom = zoom
                        var lastCentroidX = 0f
                        var lastCentroidY = 0f
                        val seekFrom = player.currentPosition
                        var seekTo = seekFrom
                        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        // Volume goes from 0 to 200%: the stream covers the first half, the loudness boost the second.
                        var level = am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol + activity.boost
                        var bright = activity.brightness()
                        val slop = viewConfiguration.touchSlop
                        val startX = first.position.x
                        // Subtitles on screen can be dragged up and down, and pinched bigger or smaller, right where they are.
                        val subsOn = player.currentTracks.isTypeSelected(androidx.media3.common.C.TRACK_TYPE_TEXT) ||
                            activity.externalSubs.getOrNull(activity.activeExternal) != null
                        val subBase = heightPx * (1f - subStyle.bottom)
                        fun inSubZone(y: Float) = subsOn && y in (subBase - heightPx * 0.22f)..(subBase + heightPx * 0.06f)
                        var startSubSize = subStyle.size
                        while (true) {
                            val event = awaitPointerEvent()
                            val ch = event.changes
                            if (ch.none { it.pressed }) break
                            if (ch.count { it.pressed } >= 2 && (axis == 5 || (axis != 3 && inSubZone(ch[0].position.y) && inSubZone(ch[1].position.y)))) {
                                val dist = hypot(ch[0].position.x - ch[1].position.x, ch[0].position.y - ch[1].position.y)
                                if (axis != 5) {
                                    axis = 5
                                    startDist = dist.coerceAtLeast(1f)
                                    startSubSize = subStyle.size
                                } else {
                                    subStyle.size = ((startSubSize * dist / startDist).coerceIn(0.6f, 2.6f) * 20).roundToInt() / 20f
                                    hud = Hud.Message("Subtitles ${(subStyle.size * 100).roundToInt()}%")
                                }
                                ch.forEach { it.consume() }
                                continue
                            }
                            if (vp.gZoom.v && ch.count { it.pressed } >= 2) {
                                val p0 = ch[0].position
                                val p1 = ch[1].position
                                val dist = hypot(p0.x - p1.x, p0.y - p1.y)
                                val cx = (p0.x + p1.x) / 2
                                val cy = (p0.y + p1.y) / 2
                                if (axis != 3) {
                                    axis = 3
                                    startDist = dist.coerceAtLeast(1f)
                                    startZoom = zoom
                                    lastCentroidX = cx
                                    lastCentroidY = cy
                                } else {
                                    zoom = (startZoom * dist / startDist).coerceIn(1f, 6f)
                                    val maxX = (zoom - 1f) * width / 2f
                                    val maxY = (zoom - 1f) * heightPx / 2f
                                    panX = (panX + cx - lastCentroidX).coerceIn(-maxX, maxX)
                                    panY = (panY + cy - lastCentroidY).coerceIn(-maxY, maxY)
                                    lastCentroidX = cx
                                    lastCentroidY = cy
                                    hud = Hud.Message("${(zoom * 100).roundToInt()}%")
                                }
                                ch.forEach { it.consume() }
                                continue
                            }
                            if (axis == 3 || axis == 5 || axis == -1) continue
                            val c = ch.first()
                            val d = c.positionChange()
                            dx += d.x
                            dy += d.y
                            if (axis == 0 && hypot(dx, dy) > slop * 2) {
                                axis = if (abs(dx) > abs(dy)) 1 else if (inSubZone(first.position.y)) 4 else 2
                                if (axis == 1 && !vp.gSeek.v) axis = -1
                                if (axis == 2 && !(if (startX < width / 2f) vp.gBright.v else vp.gVolume.v)) axis = -1
                            }
                            when (axis) {
                                1 -> {
                                    val span = (vp.seekSpeed.v * 1000f * (width / ctx.resources.displayMetrics.xdpi)).toLong().coerceAtLeast(5_000L)
                                    seekTo = (seekFrom + (dx / width * span).toLong()).coerceIn(0L, maxOf(0L, player.duration))
                                    if (vp.showWhileSeeking.v) hud = Hud.Seek(seekTo, (seekTo - seekFrom) / 1000)
                                    c.consume()
                                }
                                4 -> {
                                    subStyle.bottom = (subStyle.bottom - d.y / heightPx).coerceIn(0f, 0.4f)
                                    hud = Hud.Message("Subtitles ${(subStyle.bottom * 100).roundToInt()}% from the bottom")
                                    c.consume()
                                }
                                2 -> {
                                    val delta = -d.y / heightPx * 1.4f
                                    if (startX < width / 2f) {
                                        bright = (bright + delta).coerceIn(0.01f, 1f)
                                        activity.setBrightness(bright)
                                        hud = Hud.Bar(Icons.Rounded.Brightness6, bright, "${(bright * 100).roundToInt()}%", true)
                                    } else {
                                        level = (level + delta * 2f).coerceIn(0f, 2f)
                                        am.setStreamVolume(AudioManager.STREAM_MUSIC, (minOf(level, 1f) * maxVol).roundToInt(), 0)
                                        activity.boost = (level - 1f).coerceAtLeast(0f)
                                        hud = Hud.Bar(
                                            if (level <= 0.001f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                            level / 2f, "${(level * 100).roundToInt()}%", false,
                                        )
                                    }
                                    c.consume()
                                }
                            }
                        }
                        if (axis == 1) player.seekTo(seekTo)
                        if (axis == 4 || axis == 5) subStyle.save()
                    }
                },
        )

        if (ui.buffering && activity.errorText == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)

        activity.errorText?.let { msg ->
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(msg, color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { activity.retry() }) { Text("Try again") }
                    if (player.hasNextMediaItem()) Button(onClick = { player.seekToNextMediaItem() }) { Text("Next video") }
                }
            }
        }

        HudLayer(hud)

        // Locked: only a lock button, shown on tap.
        sparks.forEach { sp -> androidx.compose.runtime.key(sp.id) { Spark(sp.at) { sparks.remove(sp) } } }
        androidx.activity.compose.BackHandler(enabled = locked && vp.lockMode.v != 0) {
            val now = System.currentTimeMillis()
            if (now - backAt < 2000) { locked = false; hud = Hud.Message("Unlocked") } else { backAt = now; hud = Hud.Message("Press back again to unlock") }
        }
        AnimatedVisibility(locked && controls && vp.lockMode.v == 0 && !activity.pipActive, Modifier.align(Alignment.CenterStart), enter = fadeIn(), exit = fadeOut()) {
            IconButton(
                onClick = { locked = false; hud = Hud.Message("Unlocked") },
                modifier = Modifier.padding(start = 28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
            ) { Icon(Icons.Rounded.Lock, "Unlock", tint = Color.White) }
        }

        AnimatedVisibility(controls && !locked && !activity.pipActive, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                // top: title and the big buttons, then a row of round shortcuts
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
                        .padding(top = 4.dp, bottom = 14.dp),
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { activity.finish() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
                        Text(
                            ui.title, color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                        )
                        if (vp.clockInBar.v) {
                            Text(
                                clock + if (battery >= 0) "  $battery%" else "",
                                color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp),
                            )
                        }
                        if ("enhance" in topKeys) IconButton(onClick = {
                            enhance = !enhance
                            PlayerHub.store.putBool("vp_enhance", enhance)
                            hud = Hud.Message(if (enhance) "Smart Enhance enabled" else "Smart Enhance disabled")
                        }) { Icon(Icons.Rounded.AutoAwesome, "Smart Enhance", tint = if (enhance) MaterialTheme.colorScheme.primary else Color.White) }
                        if ("pip" in topKeys) IconButton(onClick = { activity.enterPip() }) { Icon(Icons.Rounded.PictureInPictureAlt, "Popup window", tint = Color.White) }
                        if ("aspect" in topKeys) IconButton(onClick = { open("aspect") }) { Icon(Icons.Rounded.AspectRatio, "Aspect ratio", tint = Color.White) }
                        if ("audio" in topKeys) IconButton(onClick = { open("audio") }) { Icon(Icons.Rounded.MusicNote, "Audio track", tint = Color.White) }
                        if ("subs" in topKeys) IconButton(onClick = { open("subs") }) {
                            Icon(Icons.Rounded.ClosedCaption, "Subtitles", tint = if (activity.activeExternal >= 0) MaterialTheme.colorScheme.primary else Color.White)
                        }
                        if ("cast" in topKeys && CastHub.state.collectAsStateWithLifecycle().value.available) {
                            IconButton(onClick = { open("cast") }) { Icon(Icons.Rounded.Cast, "Cast", tint = Color.White) }
                        }
                        if ("decoder" in topKeys) Text(
                            when (decoder) { 0 -> "HW"; 1 -> "HW+"; else -> "SW" },
                            color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { open("decoder") }.padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                        IconButton(onClick = { open("more") }) { Icon(Icons.Rounded.MoreVert, "More", tint = Color.White) }
                    }
                    if (shortcuts) {
                        val tick: (QuickAction) -> QuickAction = { a -> QuickAction(a.key, a.label, a.icon, a.active, a.text) { touch++; a.onClick() } }
                        if (actionsOpen) {
                            // "More" opens the whole list, wrapped, so nothing is off to the side.
                            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                            androidx.compose.foundation.layout.FlowRow(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                actions.forEach { a -> CircleAction(tick(a), Modifier.width(74.dp)) }
                                CircleAction(QuickAction("less", "Less", Icons.Rounded.ExpandLess) { actionsOpen = false }, Modifier.width(74.dp))
                            }
                        } else {
                            LazyRow(
                                state = rowState,
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 6.dp),
                            ) {
                                items(actions.filter { it.key in enabledKeys && it.key != "customise" }, key = { it.key }) { a ->
                                    CircleAction(tick(a), Modifier.width(74.dp))
                                }
                                item { CircleAction(QuickAction("more", "More", Icons.Rounded.ExpandMore) { touch++; actionsOpen = true }, Modifier.width(74.dp)) }
                            }
                        }
                    }
                }

                // bottom: seek bar, then lock, transport and the two small buttons
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    val dur = duration.coerceAtLeast(1L)
                    val shown = scrub ?: (position.toFloat() / dur).coerceIn(0f, 1f)
                    val barRow: @Composable () -> Unit = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(fmtTime(if (scrub != null) (scrub!! * dur).toLong() else position), color = Color.White, fontSize = 14.sp)
                            val barMod = Modifier.weight(1f).padding(horizontal = 10.dp)
                            val done: () -> Unit = {
                                scrub?.let { player.seekTo((it * dur).toLong()) }
                                scrub = null
                            }
                            if (vp.barStyle.v == 0) {
                                ThinSeekBar(
                                    color = Color(vp.barColor.v), trackColor = Color.White.copy(alpha = 0.35f),
                                    fraction = shown, onChange = { scrub = it }, onDone = done, modifier = barMod,
                                )
                            } else {
                                FlatSeekBar(color = Color(vp.barColor.v), fraction = shown, onChange = { scrub = it }, onDone = done, modifier = barMod)
                            }
                            Text(
                                if (vp.showRemaining.v) "-" + fmtTime((duration - position).coerceAtLeast(0L)) else fmtTime(duration),
                                color = Color.White, fontSize = 14.sp,
                                modifier = Modifier.clickable { vp.showRemaining.v = !vp.showRemaining.v },
                            )
                        }
                    }
                    if (!vp.barBelow.v) barRow()
                    Box(Modifier.fillMaxWidth()) {
                        IconButton(onClick = { locked = true; controls = false; hud = Hud.Message("Locked") }, modifier = Modifier.align(Alignment.CenterStart)) {
                            Icon(Icons.Rounded.LockOpen, "Lock", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (vp.moveButtons.v) IconButton(onClick = { player.seekTo((player.currentPosition - vp.moveInterval.v * 1000L).coerceAtLeast(0L)) }) {
                                Icon(Icons.Rounded.FastRewind, "Back", tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                            if (vp.prevNext.v) IconButton(onClick = { player.seekToPreviousMediaItem() }, enabled = player.hasPreviousMediaItem()) {
                                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(38.dp))
                            }
                            Box(
                                Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (player.isPlaying) player.pause() else {
                                            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
                                            player.play()
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.isPlaying) "Pause" else "Play",
                                    tint = Color.White, modifier = Modifier.size(58.dp),
                                )
                            }
                            if (vp.prevNext.v) IconButton(onClick = { player.seekToNextMediaItem() }, enabled = player.hasNextMediaItem()) {
                                Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(38.dp))
                            }
                            if (vp.moveButtons.v) IconButton(onClick = { player.seekTo(player.currentPosition + vp.moveInterval.v * 1000L) }) {
                                Icon(Icons.Rounded.FastForward, "Forward", tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                        }
                        Row(Modifier.align(Alignment.CenterEnd)) {
                            if ("aspect" !in topKeys) IconButton(onClick = { open("aspect") }) { Icon(Icons.Rounded.AspectRatio, "Aspect ratio", tint = Color.White, modifier = Modifier.size(28.dp)) }
                            IconButton(onClick = { open("queue") }) { Icon(Icons.Rounded.PlaylistPlay, "Up next", tint = Color.White, modifier = Modifier.size(30.dp)) }
                        }
                    }
                    if (vp.barBelow.v) barRow()
                }
            }
        }

        AnimatedVisibility(flash, enter = fadeIn(tween(30)), exit = fadeOut(tween(260))) {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
        }

        CastOverlay(ui.title)

        if (abPanel) {
            AbOverlay(
                abA, abB,
                onA = { abA = player.currentPosition; if (abB != null && abB!! <= abA!!) abB = null; hud = Hud.Message("A set at ${fmtTime(abA!!)}") },
                onB = {
                    val t = player.currentPosition
                    val a = abA
                    if (a == null) hud = Hud.Message("Set A first") else if (t > a + 500) { abB = t; hud = Hud.Message("Repeating A–B") } else hud = Hud.Message("B must be after A")
                },
                onClose = { abPanel = false; abA = null; abB = null },
            )
        }
        ShotToolbar(activity.lastShot, onShare = { activity.shareShot() }, onDelete = { activity.deleteShot() }, onGone = { activity.lastShot = null })

        // Panels slide over the picture; dialogs sit on top of that.
        when (panel) {
            "subsearch" -> SubSearchDialog(activity, ui.title, onClose = { panel = null })
            "cast" -> CastDialog(onClose = { panel = null })
            "audio" -> AudioPanel(activity) { panel = null }
            "subs" -> SubtitlePanel(activity, onClose = { panel = null }, onStyle = { panel = "style" }, onSearch = { panel = "subsearch" })
            "style" -> SubtitleStylePanel(subStyle, onBack = { panel = "subs" })
            "speed" -> SpeedPanel(ui.speed) { panel = null }
            "queue" -> QueuePanel { panel = null }
            "eq" -> AudioFxPanel(1) { panel = null }
            "fx" -> AudioFxPanel(0) { panel = null }
            "vsettings" -> PlayerSettingsPanel(vp, subStyle, onSubtitleText = { panel = "style" }) { panel = null }
            "aspect" -> AspectPanel(
                aspectMode, aspectAll, onPick = { pickAspect(it) },
                onApplyAll = { aspectAll = it; PlayerHub.store.putBool("vp_aspect_apply", it); if (it) PlayerHub.store.putString("vp_aspect_all", aspectMode) },
            ) { panel = null }
            "bookmarks" -> BookmarksPanel(activity, position, onSeek = { player.seekTo(it) }, onClose = { panel = null })
            "quick" -> QuickPanel(quick, shortcuts, onShortcuts = { shortcuts = it; PlayerHub.store.putBool("vp_shortcuts", it) }) { panel = null }
            "customise" -> CustomisePanel(
                actions, enabledKeys,
                topItems = topItems, topEnabled = topKeys,
                onTopToggle = { k ->
                    topKeys = if (k in topKeys) topKeys - k else topKeys + k
                    PlayerHub.store.putString("vp_top", topKeys.joinToString(","))
                },
                onToggle = { k ->
                    enabledKeys = if (k in enabledKeys) enabledKeys - k else enabledKeys + k
                    PlayerHub.store.putString("vp_actions", enabledKeys.joinToString(","))
                },
                onClose = { panel = null },
            )
            "more" -> MorePanel(tools) { panel = null }
            "info" -> VideoInfoDialog(activity, duration) { panel = null }
            "sleep" -> SleepKeypadDialog { panel = null }
            "trim" -> TrimDialog(position, duration) { panel = null }
            "jump" -> JumpDialog(duration, onJump = { panel = null; player.seekTo(it) }, onClose = { panel = null })
            "decoder" -> DecoderDialog(onClose = { panel = null }, onChanged = { decoder = it })
            "rename" -> RenameDialog(
                current = ui.title,
                onDone = { name -> panel = null; activity.renameCurrent(name) },
                onClose = { panel = null },
            )
        }
    }
}

private fun speedLabel(s: Float) = "${"%.2f".format(s).trimEnd('0').trimEnd('.')}x"

@Composable
private fun androidx.compose.foundation.layout.BoxScope.HudLayer(hud: Hud?) {
    when (hud) {
        is Hud.Message -> HudPill(hud.text, Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
        is Hud.Seek -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                fmtTime(hud.to), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold,
                style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 12f)),
            )
            Text(
                "${if (hud.diffSec >= 0) "+" else "−"}${abs(hud.diffSec)} s", color = Color.White.copy(alpha = 0.9f), fontSize = 18.sp,
                style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 12f)),
            )
        }
        is Hud.Bar -> {
            Column(
                Modifier
                    .align(if (hud.left) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 36.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(vertical = 14.dp, horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(hud.label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.height(120.dp).width(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f))) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(hud.fraction.coerceIn(0.02f, 1f))
                            .background(Color.White),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Icon(hud.icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        is Hud.Skip -> {
            Row(
                Modifier
                    .align(if (hud.forward) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 48.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!hud.forward) Icon(Icons.Rounded.FastRewind, null, tint = Color.White)
                Text("${hud.seconds} s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 8.dp))
                if (hud.forward) Icon(Icons.Rounded.FastForward, null, tint = Color.White)
            }
        }
        null -> Unit
    }
}

@Composable
private fun HudPill(text: String, modifier: Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) { Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
}

@Suppress("unused")
private fun isLandscape(c: Configuration) = c.orientation == Configuration.ORIENTATION_LANDSCAPE

/** A little more colour and contrast, the closest a plain video surface gets to MX's Smart Enhance. */
private val enhancePaint: android.graphics.Paint by lazy {
    val sat = android.graphics.ColorMatrix().apply { setSaturation(1.22f) }
    val c = 1.1f
    val t = (1f - c) * 128f
    sat.postConcat(android.graphics.ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f)))
    android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(sat) }
}
