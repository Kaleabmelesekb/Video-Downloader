package dev.vidgrab.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import dev.vidgrab.app.sonara.player.PlayerHub
import dev.vidgrab.app.sonara.ui.FlatSeekBar
import dev.vidgrab.app.sonara.ui.fmtTime
import kotlinx.coroutines.delay

private val speedChoices = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/** The audio player: Sonara's player underneath (so it keeps going with the screen off), with the same flat progress bar. */
@Composable
fun AudioPlayerScreen(onClose: () -> Unit) {
    val ui by PlayerHub.ui.collectAsStateWithLifecycle()
    var pos by remember { mutableLongStateOf(0L) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            pos = PlayerHub.player.currentPosition
            delay(250)
        }
    }
    val art = PlayerHub.player.currentMediaItem?.mediaMetadata?.artworkUri
    val dur = ui.durationMs
    val frac = scrub ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val pulse by animateFloatAsState(if (ui.isPlaying) 1f else 0.9f, tween(400), label = "pulse")

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).clickable(enabled = false) {}.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close", Modifier.size(30.dp)) }
            Text("Now playing", Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
            Box {
                TextButton(onClick = { menu = true }) { Text(if (ui.speed == 1f) "1x" else "${ui.speed}x") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    speedChoices.forEach { s ->
                        DropdownMenuItem(text = { Text("${s}x".replace(".0x", "x")) }, onClick = { menu = false; PlayerHub.setSpeedPitch(s, 1f) })
                    }
                    DropdownMenuItem(text = { Text("Sleep in 15 min") }, onClick = { menu = false; PlayerHub.sleepAfter(15) })
                    DropdownMenuItem(text = { Text("Sleep in 30 min") }, onClick = { menu = false; PlayerHub.sleepAfter(30) })
                    DropdownMenuItem(text = { Text("Sleep in 60 min") }, onClick = { menu = false; PlayerHub.sleepAfter(60) })
                    DropdownMenuItem(text = { Text("Sleep after this track") }, onClick = { menu = false; PlayerHub.sleepAtEndOfTrack() })
                    if (ui.sleepRemainingMs > 0 || ui.sleepEndOfTrack) DropdownMenuItem(text = { Text("Cancel sleep timer") }, onClick = { menu = false; PlayerHub.cancelSleep() })
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(1f).scale(pulse).clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(Icons.Rounded.Audiotrack, null, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(24.dp))
        Text(ui.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (ui.artist.isNotBlank()) Text(ui.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.widthIn(max = 520.dp)) {
            Text(fmtTime(if (scrub != null) (scrub!! * dur).toLong() else pos), style = MaterialTheme.typography.labelMedium)
            FlatSeekBar(
                fraction = frac, onChange = { scrub = it },
                onDone = { scrub?.let { f -> if (dur > 0) PlayerHub.seekTo((f * dur).toLong()) }; scrub = null },
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            )
            Text(fmtTime(dur), style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().widthIn(max = 520.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { PlayerHub.toggleShuffle() }) {
                Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (ui.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { PlayerHub.previous() }, Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(34.dp)) }
            IconButton(
                onClick = { PlayerHub.toggle() },
                Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            ) {
                Icon(if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.isPlaying) "Pause" else "Play", Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
            IconButton(onClick = { PlayerHub.next() }, Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(34.dp)) }
            IconButton(onClick = { PlayerHub.cycleRepeat() }) {
                Icon(
                    if (ui.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat",
                    tint = if (ui.repeat == Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** A thin bar above the tabs while a song plays and the full player is closed. */
@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val ui by PlayerHub.ui.collectAsStateWithLifecycle()
    if (!ui.hasTrack || ui.isVideo) return
    val art = PlayerHub.player.currentMediaItem?.mediaMetadata?.artworkUri
    var pos by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var buf by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(ui.isPlaying, ui.title) {
        while (true) {
            val d = PlayerHub.player.duration
            pos = if (d > 0) (PlayerHub.player.currentPosition.toFloat() / d) else 0f
            buf = if (d > 0) (PlayerHub.player.bufferedPosition.toFloat() / d) else 0f
            kotlinx.coroutines.delay(500)
        }
    }
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
    // A thin line along the top edge, as in YouTube: how much was played, and how much is loaded.
    YtSeekBar(progress = pos, buffered = buf, interactive = false)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Rounded.Audiotrack, null)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(ui.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (ui.artist.isNotBlank()) Text(ui.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { PlayerHub.toggle() }) { Icon(if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (ui.isPlaying) "Pause" else "Play") }
        IconButton(onClick = { PlayerHub.next() }) { Icon(Icons.Rounded.SkipNext, "Next") }
    }
    }
}
