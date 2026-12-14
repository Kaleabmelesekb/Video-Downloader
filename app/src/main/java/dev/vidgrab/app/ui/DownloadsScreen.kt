package dev.vidgrab.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.Kind
import dev.vidgrab.app.data.Saver
import dev.vidgrab.app.data.Status
import dev.vidgrab.app.data.Task

@Composable
fun DownloadsScreen(vm: AppVm) {
    val all by Downloads.tasks.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    val active = all.filter { it.active || it.status == Status.Failed || it.status == Status.Canceled }
    val done = all.filter { it.status == Status.Done }
    val list = if (tab == 0) active else done
    var confirmDelete by remember { mutableStateOf<Task?>(null) }
    val ctx = LocalContext.current

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Downloads", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("In progress (${active.size})") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Finished (${done.size})") })
            Spacer(Modifier.weight(1f))
            if (tab == 1 && done.isNotEmpty()) TextButton(onClick = { Downloads.clearFinished() }) { Text("Clear list") }
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (tab == 0) "Nothing downloading.\nPaste a link on the Home tab." else "Finished downloads appear here.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp)) {
                items(list, key = { it.id }) { t ->
                    TaskRow(t, onOpen = { open(ctx, t, vm) }, onShare = { share(ctx, t) }, onDelete = { confirmDelete = t })
                }
            }
        }
    }
    confirmDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove this download?") },
            text = { Text(if (t.status == Status.Done) "You can also delete the file from your phone." else "The part already downloaded is thrown away.") },
            confirmButton = {
                TextButton(onClick = { Downloads.remove(t.id, deleteFile = true); confirmDelete = null }) {
                    Text(if (t.status == Status.Done) "Delete file too" else "Remove")
                }
            },
            dismissButton = {
                Row {
                    if (t.status == Status.Done) TextButton(onClick = { Downloads.remove(t.id, deleteFile = false); confirmDelete = null }) { Text("List only") }
                    TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
                }
            },
        )
    }
}

private fun open(ctx: Context, t: Task, vm: AppVm) {
    val uri = t.outUri ?: return
    if (!Saver.exists(ctx, uri)) { vm.message = "That file is gone"; return }
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), Saver.mimeOf(t.outName ?: "")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Throwable) {
        vm.message = "No app can play this file"
    }
}

private fun share(ctx: Context, t: Task) {
    val uri = t.outUri ?: return
    try {
        val send = Intent(Intent.ACTION_SEND).setType(Saver.mimeOf(t.outName ?: "")).putExtra(Intent.EXTRA_STREAM, Uri.parse(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Throwable) {
    }
}

@Composable
private fun TaskRow(t: Task, onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (t.status == Status.Done) Modifier.clickable(onClick = onOpen) else Modifier).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (t.thumbnail != null) AsyncImage(t.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(if (t.choice.kind == Kind.Audio) Icons.Rounded.Audiotrack else Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            when (t.status) {
                Status.Running -> {
                    LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)))
                    Spacer(Modifier.height(4.dp))
                    val parts = buildList {
                        if (t.phase.isNotEmpty()) add(t.phase) else {
                            add("${(t.progress * 100).toInt()}%")
                            if (t.totalText.isNotEmpty()) add(t.totalText)
                            if (t.speed.isNotEmpty()) add(t.speed)
                            if (t.etaSec > 0) add("${formatDuration(t.etaSec.toInt())} left")
                        }
                    }
                    Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Status.Queued -> Text(t.phase.ifEmpty { "Waiting…" } + " · " + t.choice.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Status.Paused -> {
                    LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)))
                    Text("Paused · ${(t.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Status.Failed -> Text(t.error ?: "Failed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Status.Canceled -> Text("Cancelled", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Status.Done -> Text(
                    listOf(t.choice.label, formatSize(t.bytes), t.site).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            when (t.status) {
                Status.Running -> {
                    IconButton(onClick = { Downloads.pause(t.id) }, Modifier.size(36.dp)) { Icon(Icons.Rounded.Pause, "Pause") }
                    IconButton(onClick = { Downloads.cancel(t.id) }, Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, "Cancel") }
                }
                Status.Queued -> IconButton(onClick = { Downloads.cancel(t.id) }, Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, "Cancel") }
                Status.Paused -> {
                    IconButton(onClick = { Downloads.resume(t.id) }, Modifier.size(36.dp)) { Icon(Icons.Rounded.PlayArrow, "Resume") }
                    IconButton(onClick = onDelete, Modifier.size(36.dp)) { Icon(Icons.Rounded.Delete, "Remove") }
                }
                Status.Failed, Status.Canceled -> {
                    IconButton(onClick = { Downloads.resume(t.id) }, Modifier.size(36.dp)) { Icon(Icons.Rounded.Refresh, "Try again") }
                    IconButton(onClick = onDelete, Modifier.size(36.dp)) { Icon(Icons.Rounded.Delete, "Remove") }
                }
                Status.Done -> {
                    IconButton(onClick = onShare, Modifier.size(36.dp)) { Icon(Icons.Rounded.Share, "Share") }
                    IconButton(onClick = onDelete, Modifier.size(36.dp)) { Icon(Icons.Rounded.Delete, "Delete") }
                }
            }
        }
    }
}
