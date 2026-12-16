package dev.vidgrab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.engine.Parse
import dev.vidgrab.app.sonara.VideoActivity
import dev.vidgrab.app.sonara.player.PlayerHub
import kotlinx.coroutines.delay

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/**
 * The picture on the video page: a thumbnail with a play button that starts the video right here, with its own
 * controls, a button for full screen and one for a small floating window.
 */
@Composable
fun InlinePlayer(e: Entry, st: StreamState?, vm: AppVm, modifier: Modifier = Modifier, autoStart: Boolean = false) {
    val ctx = LocalContext.current
    var started by remember(e.url) { mutableStateOf(false) }
    var error by remember(e.url) { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var buf by remember { mutableLongStateOf(0L) }
    var controls by remember { mutableStateOf(true) }
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val spec = st?.spec

    fun begin() {
        val s = spec ?: return
        StreamHeaders.headers = s.headers
        PlayerHub.init(ctx.applicationContext)
        val uri = if (s.audioUrl == null) android.net.Uri.parse(s.url)
        else android.net.Uri.parse("vgmerge://stream?v=" + android.net.Uri.encode(s.url) + "&a=" + android.net.Uri.encode(s.audioUrl))
        val item = MediaItem.Builder()
            .setMediaId(PlayerHub.videoMediaId((1L shl 50) or (e.url.hashCode().toLong() and 0xffffffffL)))
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(e.title).setArtist(e.uploader).build())
            .build()
        error = null
        PlayerHub.playVideos(listOf(item), 0)
        started = true
    }

    // A new video, or a new address after a refusal: stop the old one, and start the new one if the person had pressed play.
    LaunchedEffect(e.url) {
        if (PlayerHub.isReady() && PlayerHub.ui.value.isVideo) PlayerHub.endVideo()
    }
    LaunchedEffect(spec, autoStart) {
        if (spec != null && ((st?.retried == true && started) || autoStart)) begin()
    }
    DisposableEffect(Unit) {
        onDispose { if (PlayerHub.isReady() && PlayerHub.ui.value.isVideo) PlayerHub.endVideo() }
    }
    DisposableEffect(started) {
        if (!started) return@DisposableEffect onDispose { }
        val p = PlayerHub.player
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) dur = p.duration.coerceAtLeast(0)
            }
            override fun onPlayerError(err: PlaybackException) {
                val refused = err.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                if (refused && st?.retried != true) {
                    // The site refused this address: ask for another one, and play that when it comes.
                    vm.retryPreview(e)
                    error = "Trying another way…"
                } else error = "Can't play this one here. Download works."
            }
        }
        p.addListener(l)
        playing = p.isPlaying
        onDispose { p.removeListener(l) }
    }
    LaunchedEffect(started, playing) {
        while (started) {
            if (!dragging) { pos = PlayerHub.player.currentPosition; dur = PlayerHub.player.duration.coerceAtLeast(0); buf = PlayerHub.player.bufferedPosition }
            delay(400)
        }
    }
    LaunchedEffect(controls, playing, started) {
        if (controls && playing) { delay(3000); controls = false }
    }

    Box(modifier.background(Color.Black)) {
        if (!started) {
            if (e.thumbnail != null) AsyncImage(e.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(enabled = spec != null) { begin() },
                contentAlignment = Alignment.Center,
            ) {
                if (spec != null) Box(Modifier.size(68.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(46.dp), tint = Color.White)
                } else if (st == null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
                    Text("Getting the video ready…", color = Color.White, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                } else Text(st.error ?: "No preview", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            }
        } else {
            val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            var view by remember { mutableStateOf<PlayerView?>(null) }
            // Coming back from full screen or a popup window: take the picture back, and keep playing.
            DisposableEffect(owner, view) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
                    if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME) view?.let { it.player = null; it.player = PlayerHub.player }
                }
                owner.lifecycle.addObserver(obs)
                onDispose { owner.lifecycle.removeObserver(obs) }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    (android.view.LayoutInflater.from(c).inflate(dev.vidgrab.app.R.layout.player_texture, null) as PlayerView).apply {
                        player = PlayerHub.player
                        resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                        view = this
                    }
                },
                onRelease = { it.player = null; view = null },
            )
            Box(Modifier.fillMaxSize().clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { controls = !controls })
            if (buffering && error == null) CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White)
            error?.let {
                Text(it, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(24.dp))
            }
            if (controls && error == null) {
                IconButton(
                    onClick = { if (playing) PlayerHub.player.pause() else PlayerHub.player.play() },
                    Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
                ) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(40.dp), tint = Color.White) }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))) {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmt(if (dragging) (drag * dur).toLong() else pos) + " / " + fmt(dur), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { VideoActivity.popup(ctx) }) { Icon(Icons.Rounded.PictureInPictureAlt, "Popup window", tint = Color.White) }
                        IconButton(onClick = { VideoActivity.resume(ctx) }) { Icon(Icons.Rounded.Fullscreen, "Full screen", tint = Color.White) }
                    }
                    YtSeekBar(
                        progress = if (dragging) drag else if (dur > 0) pos.toFloat() / dur else 0f,
                        buffered = if (dur > 0) buf.toFloat() / dur else 0f,
                        modifier = Modifier.padding(horizontal = 6.dp),
                        onSeekStart = { dragging = true },
                        onSeek = { drag = it },
                        onSeekEnd = { f -> PlayerHub.player.seekTo((f * dur).toLong()); pos = (f * dur).toLong(); dragging = false },
                    )
                }
            }
        }
    }
}
