package dev.vidgrab.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vidgrab.app.data.Prefs
import dev.vidgrab.app.engine.Engine
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(vm: AppVm) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by Engine.version.collectAsStateWithLifecycle()
    val ready by Engine.ready.collectAsStateWithLifecycle()
    val failure by Engine.failure.collectAsStateWithLifecycle()
    var updating by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).widthIn(max = 720.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))

        Section("Default video quality")
        Chips(listOf(0 to "Best", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p"), Prefs.defaultHeight.v) { Prefs.defaultHeight.v = it }

        Section("Default audio format")
        Chips(listOf("mp3" to "MP3", "m4a" to "M4A", "opus" to "Opus", "best" to "Original"), Prefs.defaultAudio.v) { Prefs.defaultAudio.v = it }

        Section("Downloads at the same time")
        Chips(listOf(1 to "1", 2 to "2", 3 to "3"), Prefs.maxParallel.v) { Prefs.maxParallel.v = it; dev.vidgrab.app.data.Downloads.pump() }

        Section("Options")
        Toggle("Wi-Fi only", "Wait for Wi-Fi instead of using mobile data.", Prefs.wifiOnly.v) { Prefs.wifiOnly.v = it; dev.vidgrab.app.data.Downloads.pump() }
        Toggle("Fast downloads", "Use many connections at once. Turn off if a site refuses to download.", Prefs.fastDownloads.v) { Prefs.fastDownloads.v = it }
        Toggle("Add English subtitles", "Put English subtitles inside videos that have them.", Prefs.embedSubs.v) { Prefs.embedSubs.v = it }
        Toggle("Look for links on the clipboard", "Offer to download a link you just copied.", Prefs.watchClipboard.v) { Prefs.watchClipboard.v = it }

        Section("Download engine")
        Text(
            when {
                failure != null -> "The engine could not start: $failure"
                !ready -> "Starting the engine…"
                else -> "yt-dlp ${version ?: ""}".trim()
            },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Sites change often. The engine updates itself once a day; if a site stops working, update it now.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )
        Button(enabled = ready && !updating, onClick = {
            updating = true
            scope.launch { vm.message = Engine.update(ctx); updating = false }
        }) { Text(if (updating) "Updating…" else "Update engine now") }

        Section("About")
        Text(
            "Vidgrab saves videos and music from the web for offline use. It does not remove copy protection (DRM). " +
                "Only download what you own, what is free to share, or what the site's rules allow you to keep.\n\n" +
                "Downloads are saved in Movies/Vidgrab and Music/Vidgrab. Built on yt-dlp and ffmpeg.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(items: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (v, name) -> FilterChip(selected = selected == v, onClick = { onPick(v) }, label = { Text(name) }) }
    }
}

@Composable
private fun Toggle(title: String, note: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = value, onCheckedChange = onChange)
    }
}
