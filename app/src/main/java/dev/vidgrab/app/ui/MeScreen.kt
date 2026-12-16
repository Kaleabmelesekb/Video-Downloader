package dev.vidgrab.app.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.History
import dev.vidgrab.app.data.Prefs
import dev.vidgrab.app.data.Saved
import dev.vidgrab.app.data.Status
import dev.vidgrab.app.data.Subs
import java.io.File

/** The "Me" page: theme, shortcuts to what you kept, tidy-up tools and the settings. */
@Composable
fun MeScreen(vm: AppVm) {
    when (vm.meSub) {
        "settings" -> SubPage("Settings", vm) { SettingsScreen(vm) }
        "history" -> SubPage("History", vm) { EntryList(History.opened(), "Videos you open show up here.", vm) }
        "playlist" -> SubPage("Playlist", vm) {
            val saved by Saved.items.collectAsStateWithLifecycle()
            EntryList(saved, "Tap the + on a video to keep it here.", vm)
        }
        "about" -> SubPage("Help", vm) { AboutPage() }
        "subs" -> SubPage("Subscription", vm) { SubsPage(vm) }
        "whatsapp" -> SubPage("WhatsApp status", vm) { WhatsAppScreen(vm) }
        else -> MeHome(vm)
    }
}

@Composable
private fun SubPage(title: String, vm: AppVm, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.meSub = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun EntryList(items: List<dev.vidgrab.app.data.Entry>, empty: String, vm: AppVm) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        items(items, key = { it.url }) { e ->
            EntryCard(
                e,
                onOpen = { vm.meSub = null; vm.tab = 0; vm.openDetail(e) },
                onDownload = { vm.analyze(e.url, e) },
                onMp3 = { vm.analyze(e.url, e, audio = true) },
            )
        }
    }
}

@Composable
private fun SubsPage(vm: AppVm) {
    val subs by Subs.items.collectAsStateWithLifecycle()
    LaunchedEffect(subs.size) { vm.loadSubFeed() }
    if (subs.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Press Follow on a video's page to see that channel's newest videos here.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        return
    }
    val feed = vm.subFeed
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item {
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(subs, key = { it.name }) { sub ->
                    Row(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { vm.meSub = null; vm.tab = 0; vm.search(sub.name) }.padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(dev.vidgrab.app.data.Entry("", "", null, 0, uploader = sub.name, avatar = sub.avatar), 32)
                        Text(sub.name, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
        if (feed.loading) item { androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp)) }
        if (feed.error != null && feed.items.isEmpty()) item { Text(feed.error, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(feed.items, key = { it.url }) { e ->
            EntryCard(e, onOpen = { vm.meSub = null; vm.tab = 0; vm.openDetail(e) }, onDownload = { vm.analyze(e.url, e) }, onMp3 = { vm.analyze(e.url, e, audio = true) })
        }
    }
}

@Composable
private fun AboutPage() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(
            "Vidgrab saves videos and music from the web for offline use. It does not remove copy protection (DRM). " +
                "Only download what you own, what is free to share, or what the site's rules allow you to keep.\n\n" +
                "Downloads are saved in Movies/Vidgrab and Music/Vidgrab. Built on yt-dlp and ffmpeg.\n\n" +
                "Paste a link on the Home page, or search by name. If a site stops working, open Settings and update the engine.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private class Tile(val icon: ImageVector, val label: String, val onClick: () -> Unit)

@Composable
private fun MeHome(vm: AppVm) {
    val ctx = LocalContext.current
    val theme = Prefs.theme.v
    var freed by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val top = listOf(
        Tile(Icons.Rounded.Folder, "My Files") { vm.tab = 2 },
        Tile(Icons.Rounded.History, "History") { vm.meSub = "history" },
        Tile(Icons.Rounded.Subscriptions, "Subscription") { vm.meSub = "subs" },
        Tile(Icons.Rounded.Bookmark, "Playlist") { vm.meSub = "playlist" },
    )
    val grid = listOf(
        Tile(Icons.Rounded.Share, "Share") {
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Vidgrab: save videos and music to watch offline."), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
        Tile(Icons.Rounded.Language, "Browser") { vm.tab = 1 },
        Tile(Icons.Rounded.Chat, "WhatsApp") { vm.meSub = "whatsapp" },
        Tile(Icons.Rounded.SystemUpdate, "Update") { vm.meSub = "settings" },
        Tile(Icons.Rounded.Settings, "Settings") { vm.meSub = "settings" },
        Tile(Icons.Rounded.CleaningServices, "Junk clean") { freed = junkClean(ctx) },
        Tile(Icons.Rounded.DeleteSweep, "Clear history") { confirmClear = true },
        Tile(Icons.Rounded.Info, "Help") { vm.meSub = "about" },
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 110.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Text("V", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Vidgrab", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Save videos and music", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // System, then light, then dark: one tap moves to the next.
            IconButton(onClick = { Prefs.theme.v = (theme + 1) % 3 }) {
                Icon(
                    when (theme) { 1 -> Icons.Rounded.LightMode; 2 -> Icons.Rounded.DarkMode; else -> Icons.Rounded.BrightnessAuto },
                    when (theme) { 1 -> "Light theme"; 2 -> "Dark theme"; else -> "Theme follows the phone" },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        TileGrid(top, 4)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 10.dp)) {
            grid.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    row.forEach { t -> Box(Modifier.weight(1f)) { TileView(t) } }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        freed?.let {
            Text(it, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear history?") },
        text = { Text("Videos you opened and searches are forgotten. Home suggestions start over.") },
        confirmButton = { TextButton(onClick = { History.clear(); confirmClear = false; vm.message = "History cleared" }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun TileGrid(tiles: List<Tile>, n: Int) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 14.dp),
    ) { tiles.forEach { t -> Box(Modifier.weight(1f)) { TileView(t) } } }
}

@Composable
private fun TileView(t: Tile) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = t.onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(t.icon, t.label, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Text(t.label, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
    }
}

/**
 * Throws away what can be fetched again: the saved Home pages, picture cache, and the working folders of downloads that
 * are finished or cancelled. Files already saved in Movies and Music, and downloads still running, are not touched.
 */
private fun junkClean(ctx: Context): String {
    var total = 0L
    fun size(f: File): Long = if (f.isFile) f.length() else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    try {
        File(ctx.cacheDir, "feed").listFiles()?.forEach { total += size(it); it.deleteRecursively() }
        try {
            Coil.imageLoader(ctx).diskCache?.let { total += it.size; it.clear() }
            Coil.imageLoader(ctx).memoryCache?.clear()
        } catch (_: Throwable) {
        }
        val keep = Downloads.tasks.value.filter { it.status == Status.Running || it.status == Status.Paused || it.status == Status.Queued || it.status == Status.Failed }.map { it.id }.toSet()
        File(ctx.filesDir, "dl").listFiles()?.forEach { d ->
            if (d.name !in keep) { total += size(d); d.deleteRecursively() }
        }
    } catch (_: Throwable) {
    }
    return if (total < 1024) "Nothing to clean." else "Cleaned ${formatSize(total)}."
}
