package dev.vidgrab.app.ui

import androidx.annotation.OptIn
import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Kind
import dev.vidgrab.app.data.Task
import kotlinx.coroutines.delay

/** What to play: one address (a web address or a file on the phone), or a picture and sound that play together. */
data class PlaySpec(
    val url: String,
    val audioUrl: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val title: String = "",
    val audioOnly: Boolean = false,
    val art: String? = null,
)

private val speeds = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = s / 60 % 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/**
 * The player, built the way the Sonara player is: tap to show or hide the controls, double-tap either side to jump
 * ten seconds, the flat MX-style progress bar, and a speed button.
 */
@OptIn(UnstableApi::class)
@Composable
fun MediaSurface(spec: PlaySpec, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null, onFail: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val player = remember(spec) {
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setDefaultRequestProperties(spec.headers)
        val factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, DataSource.Factory { ChunkedDataSource(http.createDataSource()) }))
        ExoPlayer.Builder(ctx).setMediaSourceFactory(factory).build().also { p ->
            if (spec.audioUrl != null) {
                p.setMediaSource(
                    MergingMediaSource(
                        factory.createMediaSource(MediaItem.fromUri(Uri.parse(spec.url))),
                        factory.createMediaSource(MediaItem.fromUri(Uri.parse(spec.audioUrl))),
                    ),
                )
            } else p.setMediaItem(MediaItem.fromUri(Uri.parse(spec.url)))
            p.playWhenReady = true
            p.prepare()
        }
    }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var ended by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var aspect by remember { mutableFloatStateOf(16f / 9f) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var speed by remember { mutableFloatStateOf(1f) }
    var controls by remember { mutableStateOf(true) }
    var width by remember { mutableLongStateOf(1L) }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                ended = state == Player.STATE_ENDED
            }
            override fun onVideoSizeChanged(v: VideoSize) {
                if (v.width > 0 && v.height > 0) aspect = v.width * v.pixelWidthHeightRatio / v.height
            }
            override fun onPlayerError(e: PlaybackException) {
                val code = (e.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                error = "Can't play this (${code ?: e.errorCodeName})"
                onFail?.invoke()
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    LaunchedEffect(player) {
        while (true) {
            pos = player.currentPosition
            dur = player.duration.let { if (it == C.TIME_UNSET) 0L else it }
            delay(250)
        }
    }
    val show = controls || spec.audioOnly || ended || error != null
    LaunchedEffect(controls, playing) {
        if (controls && playing) { delay(3500); controls = false }
    }

    fun jump(ms: Long) {
        val end = if (dur > 0) dur else Long.MAX_VALUE
        player.seekTo((player.currentPosition + ms).coerceIn(0L, end))
    }

    Box(
        modifier.background(Color.Black).onSizeChanged { width = it.width.toLong().coerceAtLeast(1) }.pointerInput(player) {
            detectTapGestures(
                onTap = { controls = !controls },
                onDoubleTap = { o -> jump(if (o.x < width / 2f) -10_000L else 10_000L) },
            )
        },
    ) {
        if (spec.audioOnly) {
            if (spec.art != null) AsyncImage(spec.art, null, Modifier.fillMaxSize().padding(bottom = 90.dp), contentScale = ContentScale.Fit)
        } else {
            Box(Modifier.align(Alignment.Center).aspectRatio(aspect)) {
                AndroidView(factory = { c -> SurfaceView(c).also { v -> player.setVideoSurfaceView(v) } }, modifier = Modifier.matchParentSize())
            }
        }
        if (buffering && error == null) CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White, strokeWidth = 3.dp)
        error?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(24.dp)) }
        if (show) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (spec.audioOnly) 0f else 0.35f))) {
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(spec.title, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
                }
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { jump(-10_000L) }, Modifier.size(52.dp)) { Icon(Icons.Rounded.Replay10, "Back 10 seconds", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    IconButton(
                        onClick = { if (ended) player.seekTo(0); if (playing) player.pause() else player.play() },
                        Modifier.padding(horizontal = 16.dp).size(64.dp),
                    ) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(48.dp)) }
                    IconButton(onClick = { jump(10_000L) }, Modifier.size(52.dp)) { Icon(Icons.Rounded.Forward10, "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(32.dp)) }
                }
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val frac = drag ?: if (dur > 0) pos.toFloat() / dur else 0f
                    Text(clock(if (drag != null) (drag!! * dur).toLong() else pos), color = Color.White, style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                    FlatSeekBar(
                        fraction = frac, onChange = { drag = it },
                        onDone = { drag?.let { f -> if (dur > 0) player.seekTo((f * dur).toLong()) }; drag = null },
                        color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(clock(dur), color = Color.White, style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                    TextButton(onClick = {
                        speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                        player.setPlaybackSpeed(speed)
                    }) { Text("${speed}x".replace(".0x", "x"), color = Color.White) }
                }
            }
        }
    }
}

/** A finished download, played inside the app over everything else. */
@Composable
fun FilePlayer(t: Task, onClose: () -> Unit) {
    val spec = remember(t.id) {
        PlaySpec(t.outUri.orEmpty(), title = t.title, audioOnly = t.choice.kind == Kind.Audio, art = t.thumbnail)
    }
    Column(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {}.windowInsetsPadding(WindowInsets.systemBars)) {
        MediaSurface(spec, Modifier.fillMaxWidth().weight(1f), onClose = onClose)
    }
}

/** YouTube's own player for a preview: it starts at once, with no waiting for the link to be read. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YoutubeEmbed(videoId: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val web = remember(videoId) {
        WebView(ctx).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                // Stay on the player: a tap on a link inside it must not take the preview somewhere else.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = !request.url.toString().contains("/embed/")
            }
            loadUrl(
                "https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&rel=0&fs=0&modestbranding=1",
                mapOf("Referer" to "https://www.youtube.com/"),
            )
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, web) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) web.onPause()
            if (e == Lifecycle.Event.ON_RESUME) web.onResume()
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o); web.destroy() }
    }
    AndroidView(factory = { web }, modifier = modifier.background(Color.Black))
}
