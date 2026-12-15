package dev.vidgrab.app.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Entry

/** One video opened from the Home page: a preview you can watch, the download buttons, and videos like it. */
@Composable
fun DetailScreen(vm: AppVm) {
    val e = vm.detail ?: return
    val st = vm.streams[e.url]
    val rel = vm.related[e.url] ?: FeedState(loading = true)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            val spec = st?.spec
            val yt = dev.vidgrab.app.engine.Parse.youtubeId(e.url)
            val ctx = androidx.compose.ui.platform.LocalContext.current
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
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column {
                    Text(e.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val meta = listOf(e.uploader, formatViews(e.views), formatDuration(e.durationSec)).filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { vm.analyze(e.url, e) }, Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                            Text("  Download")
                        }
                        FilledTonalButton(onClick = { vm.analyze(e.url, e, audio = true) }) { Text("MP3") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Up next", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (rel.loading) CircularProgressIndicator(Modifier.padding(start = 10.dp).size(14.dp), strokeWidth = 2.dp)
                    }
                    if (rel.error != null && rel.items.isEmpty()) Text(rel.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(rel.items, key = { it.url }) { r -> RelatedRow(r, onClick = { vm.openDetail(r) }, onDownload = { vm.analyze(r.url, r) }) }
        }
    }
}

@Composable
private fun RelatedRow(e: Entry, onClick: () -> Unit, onDownload: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(140.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            if (e.thumbnail != null) AsyncImage(e.thumbnail, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            val d = formatDuration(e.durationSec)
            if (d.isNotEmpty()) Text(
                d, fontSize = 11.sp, color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            val sub = listOf(e.uploader, formatViews(e.views)).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onDownload) { Icon(Icons.Rounded.Download, "Download", tint = MaterialTheme.colorScheme.primary) }
    }
}
