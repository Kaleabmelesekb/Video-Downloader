package dev.vidgrab.app.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.Feed
import dev.vidgrab.app.data.Prefs

private class Site(val name: String, val url: String, val color: Color, val glyph: String, val page: String? = null)

private val sites = listOf(
    Site("YouTube", "https://m.youtube.com", Color(0xFFE62117), "▶"),
    Site("Facebook", "https://m.facebook.com", Color(0xFF1877F2), "f"),
    Site("Instagram", "https://www.instagram.com", Color(0xFFC13584), "◎"),
    Site("WhatsApp", "", Color(0xFF25D366), "✆", page = "whatsapp"),
    Site("TikTok", "https://www.tiktok.com", Color(0xFF111111), "♪"),
)

fun formatViews(n: Long): String = when {
    n >= 1_000_000_000 -> "%.1fB views".format(n / 1e9)
    n >= 1_000_000 -> "%.1fM views".format(n / 1e6)
    n >= 1_000 -> "%.0fK views".format(n / 1e3)
    n > 0 -> "$n views"
    else -> ""
}

@Composable
fun HomeScreen(vm: AppVm) {
    val ctx = LocalContext.current
    var clip by remember { mutableStateOf<String?>(null) }
    var dismissedClip by remember { mutableStateOf<String?>(null) }
    val tasks by Downloads.tasks.collectAsStateWithLifecycle()
    val active = tasks.count { it.active }

    // Look at the clipboard each time the person comes back to the app.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME && Prefs.watchClipboard.v) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clip = Links.extract(cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString())
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(vm.feedKey) { vm.loadFeed(vm.feedKey) }

    val searching = vm.searchQuery != null
    val feed = if (searching) vm.searchState else (vm.feeds[vm.feedKey] ?: FeedState(loading = true))

    LazyVerticalGrid(
        columns = GridCells.Adaptive(340.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        // The search pill: tapping it opens the search page.
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    Modifier.weight(1f).widthIn(max = 720.dp).clickable { vm.searchOpen = true },
                    shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 1.dp,
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Search or enter url", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                IconButton(onClick = { vm.tab = 2 }) {
                    if (active > 0) BadgedBox(badge = { Badge { Text("$active") } }) { Icon(Icons.Outlined.FileDownload, "Downloads", Modifier.size(28.dp)) }
                    else Icon(Icons.Outlined.FileDownload, "Downloads", Modifier.size(28.dp))
                }
            }
        }
        val c = clip
        if (c != null && c != dismissedClip) item(span = { GridItemSpan(maxLineSpan) }) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Link on your clipboard", style = MaterialTheme.typography.labelMedium)
                        Text(c, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(onClick = { dismissedClip = c; vm.analyze(c) }) { Text("Download") }
                    IconButton(onClick = { dismissedClip = c }) { Icon(Icons.Rounded.Close, "Dismiss") }
                }
            }
        }
        if (!searching) item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Chip("All", vm.feedKey == "foryou") { vm.feedKey = "foryou" } }
                items(Feed.categories) { cat -> Chip(cat.label, vm.feedKey == cat.key) { vm.feedKey = cat.key } }
            }
        }
        // Shortcuts to the big sites, which open in the built-in browser.
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                sites.forEach { s ->
                    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { if (s.page != null) { vm.meSub = s.page; vm.tab = 3 } else vm.openInBrowser(s.url) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(s.color), contentAlignment = Alignment.Center) {
                            Text(s.glyph, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                        }
                        Text(s.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { vm.tab = 1 }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Apps, null, Modifier.size(28.dp))
                    }
                    Text("Sites", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        if (searching) item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Results for “${vm.searchQuery}”", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { vm.openInBrowser(Links.searchUrl(vm.searchQuery.orEmpty())) }) { Text("On the web") }
                IconButton(onClick = { vm.clearSearch() }) { Icon(Icons.Rounded.Close, "Close search") }
            }
        }
        if (feed.items.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                    when {
                        feed.loading -> CircularProgressIndicator()
                        feed.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(feed.error, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { if (searching) vm.search(vm.searchQuery.orEmpty()) else vm.loadFeed(vm.feedKey, force = true) }) { Text("Try again") }
                        }
                        else -> Text("Nothing found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            items(feed.items, key = { it.url }) { e ->
                EntryCard(e, onOpen = { vm.openDetail(e) }, onDownload = { vm.analyze(e.url, e) }, onMp3 = { vm.analyze(e.url, e, audio = true) })
            }
            if (feed.loading) item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
            }
        }
    }
}

/** A pill in the row of groups: dark when it is the one showing. */
@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        Modifier.clip(RoundedCornerShape(22.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = if (selected) 0.dp else 1.dp,
    ) {
        Text(
            label, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.titleSmall,
            color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
        )
    }
}
