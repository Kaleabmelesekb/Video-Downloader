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
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.ThumbUp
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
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
import dev.vidgrab.app.data.Likes
import dev.vidgrab.app.data.Saved
import dev.vidgrab.app.data.Subs
import dev.vidgrab.app.engine.Engine
import dev.vidgrab.app.sonara.VideoActivity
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
        Box(Modifier.fillMaxWidth()) {
            val yt = Parse.youtubeId(e.url)
            if (yt != null && st?.error != null) {
                // The video itself could not be read for a preview: YouTube's own player, which some videos block.
                YoutubeEmbed(yt, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            } else {
                InlinePlayer(e, st, vm, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            }
            IconButton(onClick = { vm.closeDetail() }, Modifier.align(Alignment.TopStart)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
            }
        }
        LaunchedEffect(e.url) { vm.loadComments(e) }
        val likedSet by Likes.urls.collectAsStateWithLifecycle()
        val liked = e.url in likedSet
        val subs by Subs.items.collectAsStateWithLifecycle()
        val following = subs.any { it.name.equals(e.uploader, true) }
        val likeCount = remember(st?.spec, e.url) { Engine.rawJson(e.url)?.let { Parse.likeCount(it) } ?: 0L }
        val cs = vm.comments[e.url]
        var allComments by remember(e.url) { mutableStateOf(false) }
        val openReplies = remember(e.url) { mutableStateListOf<String>() }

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
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { vm.like(e) }.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, "Like", Modifier.size(20.dp), tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            val n = compactCount(likeCount + if (liked) 1 else 0)
                            if (n.isNotEmpty()) Text(n, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                        }
                        if (e.uploader.isNotBlank()) Text(
                            if (following) "Following" else "Follow",
                            Modifier.clip(RoundedCornerShape(20.dp)).background(if (following) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primary)
                                .clickable { vm.follow(e) }.padding(horizontal = 16.dp, vertical = 9.dp),
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                            color = if (following) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Action(if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (isSaved) "Saved" else "Save", isSaved) { Saved.toggle(e) }
                        Action(Icons.Rounded.PictureInPictureAlt, "Popup") {
                            val s = st?.spec
                            if (PlayerHub.isReady() && PlayerHub.ui.value.isVideo) VideoActivity.popup(ctx)
                            else if (s != null) VideoActivity.startStream(ctx, s.url, s.audioUrl, e.title, s.headers, popup = true)
                            else vm.message = "Still getting this one ready…"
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
                        Action(Icons.Rounded.ContentCopy, "Copy link") {
                            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", e.url))
                            vm.message = "Link copied"
                        }
                        Action(Icons.Rounded.Share, "Share") {
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.url), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        Action(Icons.Outlined.FileDownload, "Download", true) { vm.analyze(e.url, e) }
                    }
                }
            }
            if (Parse.youtubeId(e.url) != null) item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable { allComments = !allComments }.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Comments", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (cs?.loading == true) CircularProgressIndicator(Modifier.padding(start = 10.dp).size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.weight(1f))
                        if (cs?.items?.isNotEmpty() == true) Icon(if (allComments) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
                    }
                    val list = cs?.items.orEmpty()
                    if (list.isEmpty() && cs?.loading != true) Text(cs?.error ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    (if (allComments) list else list.take(1)).forEach { c ->
                        CommentRow(c, 30, if (allComments) 12 else 2)
                        if (allComments && c.replyToken != null) {
                            val open = openReplies.contains(c.replyToken)
                            Text(
                                (if (open) "Hide replies" else if (c.replyCount.isNotBlank()) "${c.replyCount} replies" else "Replies"),
                                Modifier.padding(start = 40.dp, top = 4.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                    if (open) openReplies.remove(c.replyToken) else { openReplies.add(c.replyToken); vm.loadReplies(c) }
                                }.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                            )
                            if (open) {
                                val rs = vm.replies[c.replyToken]
                                if (rs?.loading == true) CircularProgressIndicator(Modifier.padding(start = 48.dp, top = 6.dp).size(16.dp), strokeWidth = 2.dp)
                                rs?.error?.let { Text(it, Modifier.padding(start = 48.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                rs?.items.orEmpty().forEach { r -> Box(Modifier.padding(start = 36.dp)) { CommentRow(r, 24, 12) } }
                            }
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Up next", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (rel.loading) CircularProgressIndicator(Modifier.padding(start = 10.dp).size(14.dp), strokeWidth = 2.dp)
                }
                if (rel.error != null && rel.items.isEmpty()) Text(rel.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
private fun CommentRow(c: dev.vidgrab.app.data.Comment, avatar: Int, lines: Int) {
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(avatar.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)) {
            if (c.avatar != null) AsyncImage(c.avatar, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(listOf(c.author, c.time).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.text, style = MaterialTheme.typography.bodyMedium, maxLines = lines, overflow = TextOverflow.Ellipsis)
            if (c.likes.isNotBlank()) Text("♥ ${c.likes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
