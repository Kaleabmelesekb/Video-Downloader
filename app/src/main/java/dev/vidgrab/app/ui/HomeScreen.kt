package dev.vidgrab.app.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.vidgrab.app.data.Prefs

private class Site(val name: String, val url: String, val color: Color, val letter: String)

private val sites = listOf(
    Site("YouTube", "https://m.youtube.com", Color(0xFFE62117), "Y"),
    Site("Facebook", "https://m.facebook.com", Color(0xFF1877F2), "f"),
    Site("Instagram", "https://www.instagram.com", Color(0xFFD62976), "I"),
    Site("TikTok", "https://www.tiktok.com", Color(0xFF111111), "T"),
    Site("X", "https://x.com", Color(0xFF222222), "X"),
    Site("Vimeo", "https://vimeo.com", Color(0xFF1AB7EA), "V"),
    Site("Dailymotion", "https://www.dailymotion.com", Color(0xFF0066DC), "D"),
    Site("SoundCloud", "https://m.soundcloud.com", Color(0xFFFF5500), "S"),
    Site("Twitch", "https://m.twitch.tv", Color(0xFF9146FF), "T"),
    Site("Reddit", "https://www.reddit.com", Color(0xFFFF4500), "R"),
    Site("Pinterest", "https://www.pinterest.com", Color(0xFFE60023), "P"),
    Site("Bandcamp", "https://bandcamp.com", Color(0xFF1DA0C3), "B"),
)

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
        if (Links.looksLikeUrl(t)) vm.analyze(t) else vm.openInBrowser(Links.searchUrl(t))
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(92.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text("Vidgrab", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("Download videos and music from almost any site.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                    placeholder = { Text("Paste a link, or search") },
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go(text) }),
                )
            }
        }
        val c = clip
        if (c != null && c != dismissedClip) item(span = { GridItemSpan(maxLineSpan) }) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Link on your clipboard", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(Links.host(c), style = MaterialTheme.typography.bodyLarge, maxLines = 1, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { dismissedClip = c }) { Text("Hide") }
                    TextButton(onClick = { dismissedClip = c; vm.analyze(c) }) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.size(4.dp)); Text("Download") }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Popular sites", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
        }
        items(sites) { s ->
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable { vm.openInBrowser(s.url) }.padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(s.color), contentAlignment = Alignment.Center) {
                    Text(s.letter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
                Text(s.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("How to download", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "1. Open a site above and find a video, or paste its link here.\n" +
                            "2. Tap the orange Download button.\n" +
                            "3. Pick video quality or an audio format.\n" +
                            "You can also use Share → Vidgrab in any app.\n\n" +
                            "Download only what you have the right to keep. Copy-protected (DRM) videos can't be downloaded.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
