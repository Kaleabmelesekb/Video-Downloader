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
            is AnalyzeState.Ready -> ReadyContent(vm, st.info, st.note)
            AnalyzeState.Idle -> Unit
        }
    }
}

private val audioChoices = listOf(
    Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 320),
    Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 192),
    Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 128),
    Choice(Kind.Audio, audioFormat = "m4a"),
    Choice(Kind.Audio, audioFormat = "opus"),
    Choice(Kind.Audio, audioFormat = "best"),
)

/** The heights offered while the link has not been read yet; the download takes the best one at or below the pick. */
private val guessHeights = listOf(1080, 720, 480, 360, 240)

private fun audioNote(c: Choice) = when (c.audioFormat) {
    "mp3" -> "Plays everywhere"
    "m4a" -> "AAC, small and clear"
    "opus" -> "Best quality for its size"
    else -> "No conversion, fastest"
}

private fun audioSizeGuess(c: Choice, info: MediaInfo): Long = when {
    c.audioFormat == "mp3" && c.audioKbps > 0 && info.durationSec > 0 -> c.audioKbps * 125L * info.durationSec
    c.audioFormat == "mp3" -> 0L
    else -> info.audioSize
}

private fun heightTag(h: Int) = when {
    h >= 4320 -> "8K"
    h >= 2160 -> "4K"
    h >= 1440 -> "2K"
    h >= 1080 -> "Full HD"
    h >= 720 -> "HD"
    else -> ""
}

@Composable
private fun ReadyContent(vm: AppVm, info: MediaInfo, note: String?) {
    // The pick is kept as a choice, not a row number, so it survives the list changing when the link has been read.
    var sel by remember(info.url) {
        mutableStateOf(Choice(Kind.Video, height = Prefs.defaultHeight.v))
    }
    val heights = if (info.exact) info.heights else guessHeights
    // A link with sound only (a song, a podcast) has no picture to choose.
    val audioOnly = info.exact && info.heights.isEmpty() && !info.isPlaylist && info.sizeByHeight.isEmpty() && info.audioSize > 0
    val choice = if (audioOnly && sel.kind == Kind.Video) audioChoices[1] else if (sel.kind == Kind.Video && sel.height != 0 && info.exact && info.heights.isNotEmpty() && sel.height !in info.heights) {
        Choice(Kind.Video, height = info.heights.firstOrNull { it <= sel.height } ?: info.heights.last())
    } else sel
    val picked = remember(info.url, info.entries.size) { info.entries.map { true }.toMutableStateList() }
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
        if (!info.exact && note == null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text("  Checking the exact qualities…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (note != null) {
            Spacer(Modifier.height(8.dp))
            Text("Couldn't check this link: $note You can still try the download.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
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
                item { Spacer(Modifier.height(8.dp)) }
            }
            if (!audioOnly) {
                item { SectionTitle("Video") }
                // The best the link has comes first and is picked unless a lower one is chosen.
                item {
                    val top = heights.firstOrNull() ?: 0
                    val size = if (info.isPlaylist) 0L else info.sizeByHeight[top] ?: 0L
                    OptionRow(
                        selected = choice.kind == Kind.Video && choice.height == 0,
                        quality = "Best", tag = if (info.exact && top > 0) "${top}P ${heightTag(top)}".trim() else "highest",
                        format = "MP4", size = size,
                    ) { sel = Choice(Kind.Video, 0) }
                }
                items(heights.size) { i ->
                    val h = heights[i]
                    OptionRow(
                        selected = choice.kind == Kind.Video && choice.height == h,
                        quality = "${h}P", tag = heightTag(h), format = "MP4",
                        size = if (info.isPlaylist) 0L else info.sizeByHeight[h] ?: 0L,
                    ) { sel = Choice(Kind.Video, h) }
                }
            }
            item { SectionTitle("Music") }
            items(audioChoices.size) { i ->
                val c = audioChoices[i]
                OptionRow(
                    selected = choice == c, quality = c.label.removePrefix("MP3 ").ifEmpty { c.label },
                    tag = "", format = when (c.audioFormat) { "best" -> "Original"; else -> c.audioFormat.uppercase() },
                    size = if (info.isPlaylist) 0L else audioSizeGuess(c, info), note = audioNote(c),
                ) { sel = c }
            }
        }
        Spacer(Modifier.height(8.dp))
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
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

/** One row of the list: the quality, what kind of file it makes, and about how big it is. */
@Composable
private fun OptionRow(selected: Boolean, quality: String, tag: String, format: String, size: Long, note: String = "", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(
                if (tag.isNotEmpty()) "$quality  $tag" else quality,
                style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(format, Modifier.widthIn(min = 64.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (size > 0) "~" + formatSize(size) else "", Modifier.widthIn(min = 76.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
