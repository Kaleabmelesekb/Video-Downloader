package dev.vidgrab.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.Kind
import dev.vidgrab.app.data.Prefs
import dev.vidgrab.app.data.Saver
import dev.vidgrab.app.data.Status
import dev.vidgrab.app.data.Task
import dev.vidgrab.app.sonara.VideoActivity
import dev.vidgrab.app.sonara.player.PlayerHub
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val tabNames = listOf("Downloads", "Videos", "Music", "Private")
private val sortNames = listOf("Newest first", "Oldest first", "Largest first")

@Composable
fun DownloadsScreen(vm: AppVm) {
    val all by Downloads.tasks.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var sort by remember { mutableIntStateOf(0) }
    var topMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var unlocked by remember { mutableStateOf(false) }
    // Anything not finished stays in the first tab, with its progress.
    val active = if (tab == 0) all.filter { it.status != Status.Done && !it.hidden } else emptyList()
    val gate = tab == 3 && !unlocked
    val done = all.filter {
        it.status == Status.Done && when (tab) {
            0 -> !it.hidden
            1 -> !it.hidden && it.choice.kind == Kind.Video
            2 -> !it.hidden && it.choice.kind == Kind.Audio
            else -> it.hidden && unlocked
        }
    }.let { l ->
        when (sort) {
            1 -> l.sortedBy { it.createdAt }
            2 -> l.sortedByDescending { it.bytes }
            else -> l.sortedByDescending { it.createdAt }
        }
    }
    var confirmDelete by remember { mutableStateOf<Task?>(null) }
    val ctx = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("My Files", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            IconButton(onClick = { Downloads.clearFinished(); vm.message = "List cleared. The files are kept." }) { Icon(Icons.Rounded.DeleteSweep, "Clear the list") }
            Box {
                IconButton(onClick = { topMenu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                    DropdownMenuItem(text = { Text("Pause all") }, onClick = { topMenu = false; all.filter { it.status == Status.Running || it.status == Status.Queued }.forEach { Downloads.pause(it.id) } })
                    DropdownMenuItem(text = { Text("Resume all") }, onClick = { topMenu = false; all.filter { it.status == Status.Paused }.forEach { Downloads.resume(it.id) } })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            tabNames.forEachIndexed { i, name ->
                Column(Modifier.weight(1f).clickable { tab = i }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        name, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal,
                        color = if (tab == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(Modifier.fillMaxWidth(0.4f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (tab == i) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent))
                }
            }
        }
        if (!gate) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Downloaded ${done.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            Box {
                Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable { sortMenu = true }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (sort == 0) "All Files" else sortNames[sort], style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.Rounded.ArrowDropDown, null)
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    sortNames.forEachIndexed { i, n -> DropdownMenuItem(text = { Text(n) }, onClick = { sortMenu = false; sort = i }) }
                }
            }
        }
        if (gate) {
            PrivateGate(onUnlocked = { unlocked = true })
        } else if (active.isEmpty() && done.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    when (tab) { 0 -> "Nothing here yet.\nFind something on the Home tab."; 1 -> "Downloaded videos appear here."; 2 -> "Downloaded music appears here."; else -> "Files you hide from the other tabs appear here.\nUse a file's ⋮ menu and choose Hide." },
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (active.isNotEmpty()) {
                    item { Text("Downloading · ${active.size}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                    items(active, key = { it.id }) { t -> ActiveRow(t, onRemove = { confirmDelete = t }) }
                }
                items(done, key = { it.id }) { t ->
                    DoneRow(t, onOpen = { play(ctx, t, vm, done) }, onOpenWith = { open(ctx, t, vm) }, onShare = { share(ctx, t) }, onDelete = { confirmDelete = t }, onHide = { Downloads.setHidden(t.id, tab != 3) }, hiddenTab = tab == 3)
                }
            }
        }
    }
    confirmDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(if (t.status == Status.Done) "Delete this file?" else "Remove this download?") },
            text = { Text(if (t.status == Status.Done) "You can also keep the file and only remove it from this list." else "The part already downloaded is thrown away.") },
            confirmButton = {
                TextButton(onClick = { Downloads.remove(t.id, deleteFile = true); confirmDelete = null }) {
                    Text(if (t.status == Status.Done) "Delete file" else "Remove")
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

private fun play(ctx: Context, t: Task, vm: AppVm, shown: List<Task>) {
    val uri = t.outUri ?: return
    if (!Saver.exists(ctx, uri)) { vm.message = "That file is gone"; return }
    if (t.choice.kind == Kind.Audio) {
        // Every finished song in the list joins the queue, starting from the one tapped.
        val songs = shown.filter { it.choice.kind == Kind.Audio && it.outUri != null }
        val items = songs.map { a ->
            androidx.media3.common.MediaItem.Builder()
                .setMediaId((a.id.hashCode().toLong() and 0x7fffffffL).toString())
                .setUri(Uri.parse(a.outUri))
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder().setTitle(a.title)
                        .setArtworkUri(a.thumbnail?.let { Uri.parse(it) }).build(),
                ).build()
        }
        PlayerHub.init(ctx.applicationContext)
        PlayerHub.playAudio(items, songs.indexOfFirst { it.id == t.id }.coerceAtLeast(0))
        vm.audioOpen = true
    } else {
        VideoActivity.startFile(ctx, Uri.parse(uri), t.title)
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

private fun leftText(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600
    val m = sec / 60 % 60
    val s = sec % 60
    return when {
        h > 0 -> "${h}h${m}m left"
        m > 0 -> "${m}m${s}s left"
        else -> "${s}s left"
    }
}

@Composable
private fun Thumb(t: Task, modifier: Modifier, badges: Boolean = false) {
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (t.thumbnail != null) AsyncImage(t.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(if (t.choice.kind == Kind.Audio) Icons.Rounded.Audiotrack else Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (badges) {
            Row(Modifier.align(Alignment.BottomStart).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (t.quality.isNotEmpty()) Text(
                    t.quality, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Black,
                    modifier = Modifier.background(Color(0xFFFFC928), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                )
                if (t.cc) Text(
                    "CC", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            val d = formatDuration(t.durationSec)
            if (d.isNotEmpty()) Text(
                d, fontSize = 11.sp, color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

/** A download that is waiting, running, paused or has failed: picture, title, bar, then speed and time left. */
@Composable
private fun ActiveRow(t: Task, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Thumb(t, Modifier.width(112.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            when (t.status) {
                Status.Running, Status.Paused -> {
                    LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)))
                    Spacer(Modifier.height(4.dp))
                    if (t.status == Status.Running && t.phase.isNotEmpty()) {
                        Text(t.phase, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Row {
                            Text(
                                (if (t.status == Status.Paused) "Paused · " else "") + "${(t.progress * 100).toInt()}%" + (if (t.totalText.isNotEmpty()) " of ${t.totalText}" else ""),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (t.status == Status.Running) Row {
                            Text(t.speed, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            Text(leftText(t.etaSec), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Status.Queued -> Text(t.phase.ifEmpty { "Waiting…" } + " · " + t.choice.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Status.Failed -> Text(t.error ?: "Failed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Status.Canceled -> Text("Cancelled", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Status.Done -> Unit
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                when (t.status) {
                    Status.Running -> DropdownMenuItem(text = { Text("Pause") }, onClick = { menu = false; Downloads.pause(t.id) })
                    Status.Paused, Status.Failed, Status.Canceled ->
                        DropdownMenuItem(text = { Text(if (t.status == Status.Paused) "Resume" else "Try again") }, onClick = { menu = false; Downloads.resume(t.id) })
                    else -> Unit
                }
                if (t.status == Status.Running || t.status == Status.Queued) DropdownMenuItem(text = { Text("Cancel") }, onClick = { menu = false; Downloads.cancel(t.id) })
                DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; onRemove() })
            }
        }
    }
}

/** A finished file: picture, title, then size, kind and date. */
@Composable
private fun DoneRow(t: Task, onOpen: () -> Unit, onOpenWith: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit, onHide: () -> Unit, hiddenTab: Boolean) {
    var menu by remember { mutableStateOf(false) }
    val kind = (t.outName?.substringAfterLast('.', "") ?: "").uppercase().ifEmpty { t.choice.label }
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(t.createdAt))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
        Thumb(t, Modifier.width(150.dp), badges = true)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text(
                listOf(formatSize(t.bytes), kind, date).filter { it.isNotBlank() }.joinToString("  |  "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }, Modifier.size(40.dp)) { Icon(Icons.Rounded.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; onOpen() })
                DropdownMenuItem(text = { Text("Open with…") }, onClick = { menu = false; onOpenWith() })
                DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; onShare() })
                DropdownMenuItem(text = { Text(if (hiddenTab) "Unhide" else "Hide (Private)") }, onClick = { menu = false; onHide() })
                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

private fun sha(text: String): String =
    java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/** Asks for a 4-digit PIN: sets one the first time, then checks it each time the Private tab is opened. */
@Composable
private fun PrivateGate(onUnlocked: () -> Unit) {
    val hasPin = Prefs.privatePin.v.isNotEmpty()
    var first by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.Lock, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            when { !hasPin && first.isEmpty() -> "Choose a 4-digit PIN"; !hasPin -> "Type it again to confirm"; else -> "Enter your PIN" },
            Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        )
        androidx.compose.material3.OutlinedTextField(
            value = pin,
            onValueChange = { v ->
                pin = v.filter { it.isDigit() }.take(4)
                if (pin.length == 4) {
                    when {
                        hasPin -> if (sha(pin) == Prefs.privatePin.v) onUnlocked() else { note = "Wrong PIN"; pin = "" }
                        first.isEmpty() -> { first = pin; pin = ""; note = "" }
                        first == pin -> { Prefs.privatePin.v = sha(pin); onUnlocked() }
                        else -> { first = ""; pin = ""; note = "The two PINs were different. Start again." }
                    }
                }
            },
            singleLine = true, modifier = Modifier.padding(top = 16.dp).width(160.dp),
            textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center, letterSpacing = 8.sp),
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
        )
        if (note.isNotEmpty()) Text(note, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        Text(
            "Hidden files are kept out of the other tabs. They are still in your Movies and Music folders, so a gallery app can show them.",
            Modifier.padding(top = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}
