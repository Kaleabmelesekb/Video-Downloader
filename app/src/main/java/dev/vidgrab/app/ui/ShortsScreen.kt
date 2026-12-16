package dev.vidgrab.app.ui

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.Likes
import dev.vidgrab.app.data.Saved
import dev.vidgrab.app.data.Subs
import dev.vidgrab.app.sonara.player.PlayerHub

/** Short videos, one per screen: swipe up for the next. Plays on its own, loops, and has like, save, download and share. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortsScreen(vm: AppVm) {
    LaunchedEffect(Unit) { vm.loadShorts() }
    // Get the first few ready while the list is still being drawn.
    LaunchedEffect(vm.shorts.items.size) { vm.shorts.items.take(3).forEach { vm.prepareStream(it) } }
    DisposableEffect(Unit) {
        onDispose {
            if (PlayerHub.isReady() && PlayerHub.ui.value.isVideo) {
                PlayerHub.player.repeatMode = Player.REPEAT_MODE_OFF
                PlayerHub.endVideo()
            }
        }
    }
    val feed = vm.shorts
    if (feed.items.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            if (feed.loading) CircularProgressIndicator(color = Color.White)
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(feed.error ?: "No Shorts yet.", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
                Button(onClick = { vm.loadShorts(force = true) }) { Text("Try again") }
            }
        }
        return
    }
    val pager = rememberPagerState { feed.items.size }
    VerticalPager(pager, Modifier.fillMaxSize().background(Color.Black), beyondViewportPageCount = 0) { page ->
        ShortPage(vm, feed.items[page], active = pager.currentPage == page, ahead = feed.items.drop(page + 1).take(3))
    }
}

@Composable
private fun ShortPage(vm: AppVm, e: Entry, active: Boolean, ahead: List<Entry>) {
    val ctx = LocalContext.current
    val st = vm.streams[e.url]
    val spec = st?.spec
    var playing by remember(e.url) { mutableStateOf(false) }
    var shown by remember(e.url) { mutableStateOf(false) }
    var failed by remember(e.url) { mutableStateOf<String?>(null) }
    val liked by Likes.urls.collectAsStateWithLifecycle()
    val saved by Saved.items.collectAsStateWithLifecycle()
    val subs by Subs.items.collectAsStateWithLifecycle()

    LaunchedEffect(active) {
        if (active) {
            vm.prepareStream(e)
            ahead.forEach { vm.prepareStream(it) }
        }
    }
    LaunchedEffect(active, spec) {
        if (!active) return@LaunchedEffect
        // Silence the Short that was playing right away, before this one is ready.
        if (PlayerHub.isReady()) {
            PlayerHub.player.pause()
            if (spec == null) PlayerHub.player.clearMediaItems()
        }
        val s = spec ?: return@LaunchedEffect
        StreamHeaders.headers = s.headers
        PlayerHub.init(ctx.applicationContext)
        val uri = if (s.audioUrl == null) android.net.Uri.parse(s.url)
        else android.net.Uri.parse("vgmerge://stream?v=" + android.net.Uri.encode(s.url) + "&a=" + android.net.Uri.encode(s.audioUrl))
        val item = MediaItem.Builder()
            .setMediaId(PlayerHub.videoMediaId((1L shl 50) or (e.url.hashCode().toLong() and 0xffffffffL)))
            .setUri(uri).setMediaMetadata(MediaMetadata.Builder().setTitle(e.title).setArtist(e.uploader).build()).build()
        failed = null
        PlayerHub.playVideos(listOf(item), 0)
        PlayerHub.player.repeatMode = Player.REPEAT_MODE_ONE
    }
    DisposableEffect(active) {
        if (!active) return@DisposableEffect onDispose { }
        val p = PlayerHub.player
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onRenderedFirstFrame() { shown = true }
            override fun onPlayerError(err: PlaybackException) {
                if (err.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && st?.retried != true) vm.retryPreview(e)
                else failed = "Can't play this one. Swipe for the next."
            }
        }
        if (PlayerHub.isReady()) p.addListener(l)
        onDispose { if (PlayerHub.isReady()) p.removeListener(l) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (active && spec != null && PlayerHub.isReady()) AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                (android.view.LayoutInflater.from(c).inflate(dev.vidgrab.app.R.layout.player_texture, null) as PlayerView).apply {
                    player = PlayerHub.player
                    resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            onRelease = { it.player = null },
        )
        if (!(active && shown)) {
            if (e.thumbnail != null) AsyncImage(e.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            if (active && failed == null && st?.error == null) CircularProgressIndicator(Modifier.align(Alignment.Center).size(34.dp), color = Color.White)
        }
        (failed ?: st?.error)?.let { Text(it, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(32.dp)) }
        // Tap anywhere on the picture to pause or play.
        Box(
            Modifier.fillMaxSize().clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {
                if (active && PlayerHub.isReady()) { if (playing) PlayerHub.player.pause() else PlayerHub.player.play() }
            },
        )
        if (active && shown && !playing) Box(Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(44.dp), tint = Color.White)
        }
        // Buttons down the right edge.
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 120.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val isLiked = e.url in liked
            ShortButton(if (isLiked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, "Like", isLiked) { vm.like(e) }
            val isSaved = saved.any { it.url == e.url }
            ShortButton(if (isSaved) Icons.Rounded.Check else Icons.Rounded.Add, "Save", isSaved) { Saved.toggle(e) }
            ShortButton(Icons.Outlined.FileDownload, "Download") { vm.analyze(e.url, e) }
            ShortButton(Icons.Rounded.Share, "Share") {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.url), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(0.78f).padding(start = 14.dp, bottom = 120.dp)
                .background(Color.Black.copy(alpha = 0.0f)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(e, 36)
                Text(e.uploader, Modifier.padding(horizontal = 10.dp).weight(1f, fill = false), color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val following = subs.any { it.name.equals(e.uploader, true) }
                if (e.uploader.isNotBlank()) Text(
                    if (following) "Following" else "Follow", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = if (following) 0.2f else 0.35f)).clickable { vm.follow(e) }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Text(e.title, Modifier.padding(top = 8.dp), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ShortButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp)) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(26.dp), tint = if (on) MaterialTheme.colorScheme.primary else Color.White)
        }
        Text(label, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
    }
}
