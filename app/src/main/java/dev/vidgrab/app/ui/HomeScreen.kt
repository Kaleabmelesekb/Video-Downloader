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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.Feed
import dev.vidgrab.app.data.History
import dev.vidgrab.app.data.Prefs

private class Site(val name: String, val url: String, val color: Color)

private val sites = listOf(
    Site("YouTube", "https://m.youtube.com", Color(0xFFE62117)),
    Site("Facebook", "https://m.facebook.com", Color(0xFF1877F2)),
    Site("Instagram", "https://www.instagram.com", Color(0xFFC13584)),
    Site("TikTok", "https://www.tiktok.com", Color(0xFF111111)),
    Site("X", "https://x.com", Color(0xFF222222)),
    Site("Vimeo", "https://vimeo.com", Color(0xFF1AB7EA)),
    Site("Dailymotion", "https://www.dailymotion.com", Color(0xFF0066DC)),
    Site("SoundCloud", "https://soundcloud.com", Color(0xFFFF5500)),
    Site("Twitch", "https://www.twitch.tv", Color(0xFF9146FF)),
    Site("Reddit", "https://www.reddit.com", Color(0xFFFF4500)),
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
    var text by remember { mutableStateOf("") }
    var clip by remember { mutableStateOf<String?>(null) }
    var dismissedClip by remember { mutableStateOf<String?>(null) }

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

    fun go(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        if (Links.looksLikeUrl(t)) vm.analyze(t) else vm.search(t)
    }

    LaunchedEffect(vm.feedKey) { vm.loadFeed(vm.feedKey) }

    val searching = vm.searchQuery != null
    val feed = if (searching) vm.searchState else (vm.feeds[vm.feedKey] ?: FeedState(loading = true))
    val hasHistory = History.events().isNotEmpty()

    LazyVerticalGrid(
        columns = GridCells.Adaptive(168.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                    placeholder = { Text("Search, or paste a link") },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val pasted = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
                            if (pasted.isNotBlank()) { text = Links.extract(pasted) ?: pasted; go(text) }
                        }) { Icon(Icons.Rounded.ContentPaste, "Paste") }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go(text) }),
                )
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
        // Shortcuts to the big sites, which open in the built-in browser.
        item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                items(sites) { s ->
                    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { vm.openInBrowser(s.url) }.widthIn(min = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(48.dp).clip(CircleShape).background(s.color), contentAlignment = Alignment.Center) {
                            Text(s.name.first().toString(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        }
                        Text(s.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        if (searching) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Results for “${vm.searchQuery}”", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { vm.openInBrowser(Links.searchUrl(vm.searchQuery.orEmpty())) }) { Text("On the web") }
                    IconButton(onClick = { vm.clearSearch() }) { Icon(Icons.Rounded.Close, "Close search") }
                }
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(selected = vm.feedKey == "foryou", onClick = { vm.feedKey = "foryou" }, label = { Text("For you") }) }
                        items(Feed.categories) { cat ->
                            FilterChip(selected = vm.feedKey == cat.key, onClick = { vm.feedKey = cat.key }, label = { Text(cat.label) })
                        }
                    }
                    IconButton(onClick = { vm.loadFeed(vm.feedKey, force = true) }) { Icon(Icons.Rounded.Refresh, "Refresh") }
                }
            }
            if (vm.feedKey == "foryou") item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (hasHistory) "Picked from what you searched and downloaded" else "Popular right now. This learns what you like as you use it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
            items(feed.items, key = { it.url }) { e -> VideoCard(e, onClick = { vm.openDetail(e) }, onDownload = { vm.analyze(e.url, e) }) }
            if (feed.loading) item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
            }
        }
    }
}

@Composable
private fun VideoCard(e: Entry, onClick: () -> Unit, onDownload: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            if (e.thumbnail != null) AsyncImage(e.thumbnail, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            val d = formatDuration(e.durationSec)
            if (d.isNotEmpty()) Text(
                d, fontSize = 11.sp, color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                val sub = listOf(e.uploader, formatViews(e.views)).filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDownload, Modifier.size(32.dp)) { Icon(Icons.Rounded.Download, "Download", Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary) }
        }
    }
}
