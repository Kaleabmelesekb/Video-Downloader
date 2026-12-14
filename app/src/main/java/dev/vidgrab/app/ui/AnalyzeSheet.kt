package dev.vidgrab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.Kind
import dev.vidgrab.app.data.MediaInfo
import dev.vidgrab.app.data.Prefs

private val audioChoices = listOf(
    Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 320),
    Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 192),
    Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 128),
    Choice(Kind.Audio, audioFormat = "m4a"),
    Choice(Kind.Audio, audioFormat = "opus"),
    Choice(Kind.Audio, audioFormat = "best"),
)

private fun audioNote(c: Choice) = when (c.audioFormat) {
    "mp3" -> "Plays everywhere"
    "m4a" -> "AAC, small and clear"
    "opus" -> "Best quality for its size"
    else -> "No conversion, fastest"
}

private fun heightTag(h: Int) = when {
    h >= 4320 -> "8K"
    h >= 2160 -> "4K"
    h >= 1440 -> "2K"
    h >= 1080 -> "Full HD"
    h >= 720 -> "HD"
    else -> ""
}

/** The sheet that opens for a link: what it is, then which quality or format to download. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyzeSheet(vm: AppVm) {
    val st = vm.analyze
    if (st is AnalyzeState.Idle) return
    ModalBottomSheet(
        onDismissRequest = { vm.dismissAnalyze() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        when (st) {
            is AnalyzeState.Loading -> Column(
                Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("Reading the link…", style = MaterialTheme.typography.titleMedium)
                Text(Links.host(st.url), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { vm.dismissAnalyze() }) { Text("Cancel") }
            }
            is AnalyzeState.Error -> Column(Modifier.fillMaxWidth().padding(24.dp)) {
                Text("Can't download this link", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(st.message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { vm.analyze(st.url) }) { Text("Try again") }
                    OutlinedButton(onClick = { vm.dismissAnalyze() }) { Text("Close") }
                }
                Spacer(Modifier.height(24.dp))
            }
            is AnalyzeState.Ready -> ReadyContent(vm, st.info)
            AnalyzeState.Idle -> Unit
        }
    }
}

@Composable
private fun ReadyContent(vm: AppVm, info: MediaInfo) {
    var mode by remember { mutableIntStateOf(0) } // 0 video, 1 audio
    val videoHeights = remember(info) { listOf(0) + info.heights }
    var videoSel by remember(info) {
        val want = Prefs.defaultHeight.v
        val idx = if (want == 0 || info.heights.isEmpty()) 0 else (info.heights.indexOfFirst { it <= want }.takeIf { it >= 0 } ?: (info.heights.size - 1)) + 1
        mutableIntStateOf(idx)
    }
    var audioSel by remember { mutableIntStateOf(when (Prefs.defaultAudio.v) { "m4a" -> 3; "opus" -> 4; "best" -> 5; else -> 1 }) }
    val picked = remember(info) { info.entries.map { true }.toMutableStateList() }
    val chosenEntries = info.entries.filterIndexed { i, _ -> picked.getOrNull(i) == true }

    Column(Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width96().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                if (info.thumbnail != null) AsyncImage(info.thumbnail, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                val d = formatDuration(info.durationSec)
                if (d.isNotEmpty()) Text(
                    d, fontSize = 11.sp, color = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(info.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val sub = listOf(info.site, info.uploader).filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (info.isPlaylist) Text("Playlist · ${info.entries.size} items", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Video") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Audio") })
        }
        Spacer(Modifier.height(4.dp))

        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            if (info.isPlaylist) {
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${chosenEntries.size} of ${info.entries.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = {
                            val all = picked.all { it }
                            for (i in picked.indices) picked[i] = !all
                        }) { Text(if (picked.all { it }) "Select none" else "Select all") }
                    }
                }
                items(info.entries.size) { i ->
                    val e = info.entries[i]
                    Row(Modifier.fillMaxWidth().clickable { picked[i] = !picked[i] }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = picked[i], onCheckedChange = { picked[i] = it })
                        Text(e.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        val d = formatDuration(e.durationSec)
                        if (d.isNotEmpty()) Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                item { Spacer(Modifier.height(8.dp)); Text("Quality for all", style = MaterialTheme.typography.labelLarge) }
            }
            if (mode == 0) {
                items(videoHeights.size) { i ->
                    val h = videoHeights[i]
                    val size = if (h == 0) info.sizeByHeight[info.heights.firstOrNull() ?: 0] ?: 0L else info.sizeByHeight[h] ?: 0L
                    OptionRow(
                        selected = videoSel == i,
                        title = if (h == 0) "Best available" else "${h}p",
                        note = if (h == 0) "Highest quality this link has" else heightTag(h),
                        trailing = if (info.isPlaylist) "" else formatSize(size),
                    ) { videoSel = i }
                }
            } else {
                items(audioChoices.size) { i ->
                    val c = audioChoices[i]
                    OptionRow(selected = audioSel == i, title = c.label, note = audioNote(c), trailing = "") { audioSel = i }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val choice = if (mode == 0) Choice(Kind.Video, height = videoHeights[videoSel]) else audioChoices[audioSel]
        Button(
            onClick = { if (info.isPlaylist) vm.downloadEntries(info, chosenEntries, choice) else vm.download(info, choice) },
            enabled = !info.isPlaylist || chosenEntries.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(Icons.Rounded.Download, null, Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (info.isPlaylist) "Download ${chosenEntries.size} items · ${choice.label}" else "Download · ${choice.label}")
        }
        Spacer(Modifier.height(20.dp))
    }
}

private fun Modifier.width96() = this.then(Modifier.widthIn(min = 96.dp, max = 96.dp))

@Composable
private fun OptionRow(selected: Boolean, title: String, note: String, trailing: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing.isNotEmpty()) Text("~$trailing", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
