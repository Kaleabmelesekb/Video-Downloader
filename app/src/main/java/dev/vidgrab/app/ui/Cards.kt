package dev.vidgrab.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.aspectRatio
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.Saved

/** 3800000 -> "3.8M" (no word after it: it sits on top of the picture). */
fun compactCount(n: Long): String = when {
    n >= 1_000_000_000 -> "%.1fB".format(n / 1e9)
    n >= 1_000_000 -> "%.1fM".format(n / 1e6)
    n >= 1_000 -> "%.0fK".format(n / 1e3)
    n > 0 -> "$n"
    else -> ""
}

/** The channel's round picture, or its first letter on a colour when the search gave none. */
@Composable
fun Avatar(e: Entry, size: Int = 40) {
    val letter = e.uploader.trim().firstOrNull()?.uppercase() ?: "•"
    Box(Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        if (e.avatar != null) AsyncImage(e.avatar, null, Modifier.size(size.dp), contentScale = ContentScale.Crop)
        else Text(letter, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** A video as a big card, like VidMate's feed: the picture with + and play on it, then channel, title and the buttons. */
@Composable
fun EntryCard(e: Entry, onOpen: () -> Unit, onDownload: () -> Unit, onMp3: () -> Unit) {
    val ctx = LocalContext.current
    val saved by Saved.items.collectAsStateWithLifecycle()
    val isSaved = saved.any { it.url == e.url }
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onOpen)) {
            if (e.thumbnail != null) AsyncImage(e.thumbnail, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.align(Alignment.Center).size(52.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(34.dp), tint = Color.White) }
            Box(
                Modifier.align(Alignment.TopStart).clip(RoundedCornerShape(topStart = 20.dp, bottomEnd = 16.dp)).background(Color.Black.copy(alpha = 0.55f))
                    .clickable { Saved.toggle(e) }.padding(horizontal = 12.dp, vertical = 8.dp),
            ) { Icon(if (isSaved) Icons.Rounded.Check else Icons.Rounded.Add, if (isSaved) "Saved" else "Save", Modifier.size(20.dp), tint = Color.White) }
            val views = compactCount(e.views)
            if (views.isNotEmpty()) Text(views, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp))
            val d = formatDuration(e.durationSec)
            if (d.isNotEmpty()) Text(
                d, color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
            Avatar(e)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val sub = listOf(e.uploader, e.published).filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            }
            IconButton(onClick = onDownload, Modifier.size(36.dp)) { Icon(Icons.Outlined.FileDownload, "Download", Modifier.size(26.dp)) }
            Box {
                IconButton(onClick = { menu = true }, Modifier.size(36.dp)) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Download as MP3") }, onClick = { menu = false; onMp3() })
                    DropdownMenuItem(text = { Text(if (isSaved) "Remove from playlist" else "Add to playlist") }, onClick = { menu = false; Saved.toggle(e) })
                    DropdownMenuItem(text = { Text("Share link") }, onClick = {
                        menu = false
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.url), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    })
                }
            }
        }
    }
}
