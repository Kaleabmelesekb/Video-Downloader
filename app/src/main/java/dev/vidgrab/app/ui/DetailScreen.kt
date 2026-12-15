package dev.vidgrab.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.Saved
import dev.vidgrab.app.engine.Parse
import dev.vidgrab.app.sonara.player.PlayerHub

/** One video opened from the Home page: the player on top, then who made it, the buttons, and big cards for what to watch next. */
@Composable
fun DetailScreen(vm: AppVm) {
    val e = vm.detail ?: return
    val st = vm.streams[e.url]
    val rel = vm.related[e.url] ?: FeedState(loading = true)
    val ctx = LocalContext.current
    val saved by Saved.items.collectAsStateWithLifecycle()
    val isSaved = saved.any { it.url == e.url }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            val spec = st?.spec
            val yt = Parse.youtubeId(e.url)
            if (yt != null && st?.error != null) {
                // The video itself could not be read for a preview: YouTube's own player, which some videos block.
                YoutubeEmbed(yt, Modifier.fillMaxSize())
            } else {
                if (e.thumbnail != null) AsyncImage(e.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(enabled = spec != null) {
                        spec?.let { dev.vidgrab.app.sonara.VideoActivity.startStream(ctx, it.url, it.audioUrl, e.title, it.headers) }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (spec != null) Icon(Icons.Rounded.PlayArrow, "Play preview", Modifier.size(64.dp), tint = Color.White)
                    else if (st == null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
                        Text("Getting the preview ready…", color = Color.White, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                    } else Text(st.error ?: "No preview", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
                }
            }
            IconButton(onClick = { vm.closeDetail() }, Modifier.align(Alignment.TopStart)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.Top) {
                        Avatar(e, 44)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(e.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            val sub = listOf(e.uploader, e.published, compactCount(e.views).let { if (it.isEmpty()) "" else "$it views" }).filter { it.isNotBlank() }.joinToString(" · ")
                            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Action(if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (isSaved) "Saved" else "Save", isSaved) { Saved.toggle(e) }
                        Action(Icons.Rounded.ContentCopy, "Copy link") {
                            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", e.url))
                            vm.message = "Link copied"
                        }
                        Action(Icons.Rounded.Audiotrack, "Play audio") {
                            val s = st?.spec
                            if (s == null) vm.message = "Still getting this one ready…"
                            else {
                                StreamHeaders.headers = s.headers
                                PlayerHub.init(ctx.applicationContext)
                                val item = androidx.media3.common.MediaItem.Builder()
                                    .setMediaId((e.url.hashCode().toLong() and 0x7fffffffL).toString())
                                    .setUri(s.audioUrl ?: s.url)
                                    .setMediaMetadata(
                                        androidx.media3.common.MediaMetadata.Builder().setTitle(e.title).setArtist(e.uploader)
                                            .setArtworkUri(e.thumbnail?.let { android.net.Uri.parse(it) }).build(),
                                    ).build()
                                PlayerHub.playAudio(listOf(item), 0)
                                vm.audioOpen = true
                            }
                        }
                        Action(Icons.Rounded.Share, "Share") {
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.url), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        Action(Icons.Outlined.FileDownload, "Download", true) { vm.analyze(e.url, e) }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Up next", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (rel.loading) CircularProgressIndicator(Modifier.padding(start = 10.dp).size(14.dp), strokeWidth = 2.dp)
                    }
                    if (rel.error != null && rel.items.isEmpty()) Text(rel.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(rel.items, key = { it.url }) { r ->
                EntryCard(r, onOpen = { vm.openDetail(r) }, onDownload = { vm.analyze(r.url, r) }, onMp3 = { vm.analyze(r.url, r, audio = true) })
            }
        }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, accent: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, Modifier.size(26.dp), tint = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        Text(label, fontSize = 11.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}
