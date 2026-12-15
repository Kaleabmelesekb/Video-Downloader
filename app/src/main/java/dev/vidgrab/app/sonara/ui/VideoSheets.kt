@file:OptIn(androidx.media3.common.util.UnstableApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.vidgrab.app.sonara.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import dev.vidgrab.app.sonara.VideoActivity
import dev.vidgrab.app.sonara.player.PlayerHub
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** One round button, in the quick row under the title and in the expanded panel. */
class QuickAction(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val active: Boolean = false,
    val text: String? = null,
    val onClick: () -> Unit,
)

// -- the panel frame ---------------------------------------------------------------------------------------

/** A panel that slides over the right side of the picture, the way MX Player's menus do. Tapping outside closes it. */
@Composable
fun SidePanel(onClose: () -> Unit, scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) {
    val cfg = LocalConfiguration.current
    val width = if (cfg.screenWidthDp > 600) 400 else (cfg.screenWidthDp * 0.9f).toInt()
    val none = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().clickable(interactionSource = none, indication = null, onClick = onClose)) {
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(width.dp)
                .background(Brush.horizontalGradient(0f to Color.Transparent, 0.16f to Color.Black.copy(alpha = 0.8f), 1f to Color.Black.copy(alpha = 0.92f)))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scrollState).padding(start = 44.dp, end = 20.dp, top = 22.dp, bottom = 24.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun PanelTitle(text: String, onBack: (() -> Unit)? = null) {
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.padding(end = 6.dp)) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
        }
        Text(text, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun PanelHeading(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
}

@Composable
internal fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(
            selected = selected, onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary, unselectedColor = Color.White.copy(alpha = 0.55f)),
        )
        Spacer(Modifier.width(16.dp))
        Text(label, color = Color.White, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun CheckRow(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.clickable { onChange(!checked) }.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = checked, onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary, uncheckedColor = Color.White.copy(alpha = 0.55f),
                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
            ),
        )
        Spacer(Modifier.width(14.dp))
        Text(label, color = Color.White, fontSize = 16.sp)
    }
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun LinkRow(label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(18.dp))
        }
        Text(label, color = Color.White, fontSize = 18.sp)
    }
}

@Composable
internal fun Pill(label: String, selected: Boolean = false, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
        fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

/** A round icon button with its name under it. */
@Composable
fun CircleAction(a: QuickAction, modifier: Modifier = Modifier) {
    Column(
        modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = a.onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (a.active) MaterialTheme.colorScheme.primary.copy(alpha = 0.9f) else Color(0xFF2C2C2C).copy(alpha = 0.88f)),
            contentAlignment = Alignment.Center,
        ) {
            if (a.text != null) {
                Text(a.text, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            } else {
                Icon(a.icon, a.label, tint = if (a.active) MaterialTheme.colorScheme.onPrimary else Color.White, modifier = Modifier.size(26.dp))
            }
        }
        Text(
            a.label, color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 13.sp,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

// -- tracks ------------------------------------------------------------------------------------------------

/** The player's tracks, refreshed whenever they or the selection change. */
@Composable
private fun rememberTracks(player: Player): Pair<Tracks, Int> {
    var tracks by remember { mutableStateOf(player.currentTracks) }
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) { tracks = t; version++ }
            override fun onTrackSelectionParametersChanged(parameters: androidx.media3.common.TrackSelectionParameters) { version++ }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    return tracks to version
}

private fun languageName(code: String?): String? =
    code?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).displayLanguage.ifBlank { it } }

@Composable
fun AudioPanel(activity: VideoActivity, onClose: () -> Unit) {
    val player = activity.player
    val (tracks, _) = rememberTracks(player)
    val audioOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)
    var software by remember { mutableStateOf(PlayerHub.softwareAudio) }
    val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }

    SidePanel(onClose) {
        PanelTitle("Audio Track")
        var n = 0
        groups.forEach { g ->
            for (i in 0 until g.length) {
                n++
                val f = g.getTrackFormat(i)
                val name = f.label ?: languageName(f.language)
                val label = "Audio track #$n" + (name?.let { " - $it" } ?: "") + if (f.channelCount > 2) " · ${f.channelCount - 1}.1" else ""
                RadioRow(label, g.isTrackSelected(i) && !audioOff) {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                }
            }
        }
        if (groups.isEmpty()) Text("This video has no audio track the phone can play.", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(vertical = 8.dp))
        RadioRow("Disable", audioOff) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
        }
        CheckRow("Use SW audio decoder", software) { v -> software = v; PlayerHub.setSoftwareAudio(v) }
        Text(
            "Sends sound through the built-in FFmpeg decoders: AC3, E-AC3, DTS, TrueHD and more. Try it when a video has no sound.",
            color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, modifier = Modifier.padding(start = 2.dp, top = 2.dp),
        )
    }
}

@Composable
fun SubtitlePanel(activity: VideoActivity, onClose: () -> Unit, onStyle: () -> Unit, onSearch: () -> Unit) {
    val player = activity.player
    val (tracks, _) = rememberTracks(player)
    val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
    val textDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
    val usingExternal = activity.activeExternal >= 0
    val off = !usingExternal && (textDisabled || groups.none { it.isSelected })

    SidePanel(onClose) {
        PanelTitle("Subtitle")
        RadioRow("Off", off) {
            activity.selectExternal(-1)
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        }
        var n = 0
        groups.forEach { g ->
            for (i in 0 until g.length) {
                n++
                val f = g.getTrackFormat(i)
                val name = f.label ?: languageName(f.language)
                RadioRow("Subtitle #$n" + (name?.let { " - $it" } ?: ""), g.isTrackSelected(i) && !off && !usingExternal) {
                    activity.selectExternal(-1)
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                }
            }
        }
        activity.externalSubs.forEachIndexed { i, s ->
            RadioRow(s.name, activity.activeExternal == i) { activity.selectExternal(i) }
        }
        // Tracks inside the video can only be shifted once they are read out of the file.
        var pickedNth = -1
        var pickedLabel = ""
        var k = 0
        groups.forEach { g ->
            for (i in 0 until g.length) {
                if (g.isTrackSelected(i) && !off && !usingExternal) {
                    pickedNth = k
                    val f = g.getTrackFormat(i)
                    pickedLabel = f.label ?: languageName(f.language) ?: "Subtitle #${k + 1}"
                }
                k++
            }
        }
        if (pickedNth >= 0) LinkRow("Adjust timing of this track", Icons.Rounded.Tune) { activity.unlockEmbedded(pickedNth, pickedLabel) }
        Spacer(Modifier.height(6.dp))
        LinkRow("Open", Icons.Rounded.FolderOpen) { onClose(); activity.pickSubtitle() }
        LinkRow("Search online", Icons.Rounded.Search, onSearch)
        LinkRow("Customization", Icons.Rounded.TextFields, onStyle)

        PanelHeading("Synchronization")
        if (usingExternal) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("−0.5") { activity.subtitleDelayMs -= 500 }
                Pill("−0.1") { activity.subtitleDelayMs -= 100 }
                Text(
                    "%+.1f s".format(activity.subtitleDelayMs / 1000.0), color = Color.White, fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(62.dp), textAlign = TextAlign.Center,
                )
                Pill("+0.1") { activity.subtitleDelayMs += 100 }
                Pill("+0.5") { activity.subtitleDelayMs += 500 }
            }
            Spacer(Modifier.height(6.dp))
            Pill("Reset") { activity.subtitleDelayMs = 0L }
            Text("A positive delay shows the text later.", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        } else {
            Text("Pick \"Adjust timing of this track\" above to shift a subtitle that is inside the video.", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
        }
    }
}

@Composable
fun SubtitleStylePanel(style: SubtitleStyle, onBack: () -> Unit) {
    val back = { style.save(); onBack() }
    SidePanel(back) {
        PanelTitle("Customization", back)
        Text("Size  ${(style.size * 100).roundToInt()}%", color = Color.White, fontSize = 15.sp)
        ThinSlider(value = style.size, onValueChange = { style.size = (it * 20).roundToInt() / 20f }, valueRange = 0.6f..2.2f)
        Text("Height from the bottom  ${(style.bottom * 100).roundToInt()}%", color = Color.White, fontSize = 15.sp)
        ThinSlider(value = style.bottom, onValueChange = { style.bottom = (it * 100).roundToInt() / 100f }, valueRange = 0f..0.4f)
        Text("Colour", color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            SubtitleStyle.Colors.forEach { c ->
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(Color(c)).clickable { style.color = c },
                    contentAlignment = Alignment.Center,
                ) { if (style.color == c) Box(Modifier.size(12.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))) }
            }
        }
        Text("Font", color = Color.White, fontSize = 15.sp)
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp),
        ) {
            items(SubFonts.names.size) { i ->
                val on = style.font == i
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (on) Color.White else Color.White.copy(alpha = 0.14f))
                        .clickable { style.font = i }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(SubFonts.names[i], color = if (on) Color.Black else Color.White, fontSize = 15.sp, fontFamily = SubFonts.family(i))
                }
            }
        }
        Text("Background", color = Color.White, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            SubtitleStyle.BackgroundNames.forEachIndexed { i, name -> Pill(name, style.background == i) { style.background = i } }
        }
        Box(
            Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2B2B38)).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Sample subtitle line", color = Color(style.color), fontWeight = FontWeight.SemiBold, fontFamily = SubFonts.family(style.font),
                fontSize = (18 * style.size).coerceAtMost(40f).sp,
                modifier = if (style.background == 1) Modifier.background(Color.Black.copy(alpha = 0.6f)) else Modifier,
            )
        }
    }
}

// -- speed, queue ------------------------------------------------------------------------------------------

private fun speedText(s: Float) = "${"%.2f".format(s).trimEnd('0').trimEnd('.')}x"

@Composable
fun SpeedPanel(speed: Float, onClose: () -> Unit) {
    val player = PlayerHub.player
    SidePanel(onClose) {
        PanelTitle("Playback speed")
        Text(speedText(speed), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { player.setPlaybackSpeed((speed - 0.05f).coerceAtLeast(0.25f)) }) { Text("−0.05") }
            ThinSlider(
                value = speed, onValueChange = { player.setPlaybackSpeed((it * 20).roundToInt() / 20f) },
                valueRange = 0.25f..4f, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { player.setPlaybackSpeed((speed + 0.05f).coerceAtMost(4f)) }) { Text("+0.05") }
        }
        Spacer(Modifier.height(8.dp))
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f, 4f).chunked(3).forEach { row ->
            Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { s -> Pill(speedText(s), abs(speed - s) < 0.01f) { player.setPlaybackSpeed(s) } }
            }
        }
    }
}

@Composable
fun QueuePanel(onClose: () -> Unit) {
    val player = PlayerHub.player
    val ui by PlayerHub.ui.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val titles = remember(ui.queueVersion) { (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaMetadata.title?.toString().orEmpty() } }
    val ids = remember(ui.queueVersion) { (0 until player.mediaItemCount).map { -(player.getMediaItemAt(it).mediaId.toLongOrNull() ?: -2L) - 2 } }
    // Open at the video that is playing, not at the top of a long list.
    val scroll = rememberScrollState()
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { 75.dp.toPx() }
    androidx.compose.runtime.LaunchedEffect(ui.currentIndex, titles.size) {
        scroll.scrollTo(((ui.currentIndex - 1).coerceAtLeast(0) * rowPx).toInt())
    }
    SidePanel(onClose, scroll) {
        PanelTitle("Up next")
        titles.forEachIndexed { i, t ->
            val current = i == ui.currentIndex
            Row(
                Modifier.fillMaxWidth().clickable { player.seekTo(i, 0L); player.play(); onClose() }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val vid = ids[i]
                val bmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(dev.vidgrab.app.sonara.player.VideoThumbs.cached(vid), vid) {
                    value = dev.vidgrab.app.sonara.player.VideoThumbs.cached(vid)
                    if (value == null) value = dev.vidgrab.app.sonara.player.VideoThumbs.load(ctx, vid)
                }
                Box(
                    Modifier.width(112.dp).height(63.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.12f))
                        .then(if (current) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)) else Modifier),
                ) {
                    bmp?.let { b ->
                        androidx.compose.foundation.Image(
                            remember(b) { b.asImageBitmap() }, null, Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "${i + 1}.  $t", color = if (current) MaterialTheme.colorScheme.primary else Color.White, fontSize = 14.sp,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// -- sound -------------------------------------------------------------------------------------------------

@Composable
fun EqualizerPanel(onClose: () -> Unit) {
    val eq by PlayerHub.effects.state.collectAsStateWithLifecycle()
    val fx = PlayerHub.effects
    SidePanel(onClose) {
        PanelTitle("Equalizer")
        if (!eq.available) {
            Text("The equalizer attaches once the sound starts. Try again in a moment.", color = Color.White.copy(alpha = 0.7f))
        } else {
            ToggleRow("On", eq.enabled) { fx.setEnabled(it) }
            if (eq.presets.isNotEmpty()) {
                PanelHeading("Presets")
                eq.presets.withIndex().chunked(2).forEach { row ->
                    Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (i, name) -> Pill(name, eq.preset == i) { fx.usePreset(i) } }
                    }
                }
            }
            PanelHeading("Bands")
            eq.freqsHz.forEachIndexed { i, hz ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (hz >= 1000) "${hz / 1000}k" else "$hz", color = Color.White, fontSize = 13.sp, modifier = Modifier.width(40.dp))
                    ThinSlider(
                        value = eq.levels.getOrElse(i) { 0 }.toFloat(),
                        onValueChange = { fx.setBand(i, it.roundToInt()) },
                        valueRange = eq.minLevel.toFloat()..eq.maxLevel.toFloat(),
                        enabled = eq.enabled, modifier = Modifier.weight(1f),
                    )
                }
            }
            TextButton(onClick = { fx.reset() }) { Text("Reset") }
        }
    }
}

@Composable
fun AudioEffectPanel(onClose: () -> Unit) {
    val eq by PlayerHub.effects.state.collectAsStateWithLifecycle()
    val fx = PlayerHub.effects
    SidePanel(onClose) {
        PanelTitle("Audio Effect")
        if (!eq.available) {
            Text("Effects attach once the sound starts. Try again in a moment.", color = Color.White.copy(alpha = 0.7f))
        } else {
            ToggleRow("Effects on", eq.enabled) { fx.setEnabled(it) }
            Text("Bass boost  ${eq.bass / 10}%" + if (!eq.bassSupported) "  (not on this phone)" else "", color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            ThinSlider(value = eq.bass / 10f, onValueChange = { fx.setBass((it * 10).roundToInt()) }, valueRange = 0f..100f, enabled = eq.bassSupported)
            Text("Virtualizer  ${eq.virt / 10}%" + if (!eq.virtSupported) "  (not on this phone)" else "", color = Color.White, fontSize = 15.sp)
            ThinSlider(value = eq.virt / 10f, onValueChange = { fx.setVirtualizer((it * 10).roundToInt()) }, valueRange = 0f..100f, enabled = eq.virtSupported)
            Text("Loudness boost  ${(eq.loudness / 15f).roundToInt()}%", color = Color.White, fontSize = 15.sp)
            ThinSlider(value = eq.loudness / 15f, onValueChange = { fx.setLoudness((it * 15).roundToInt()) }, valueRange = 0f..100f)
        }
    }
}

// -- shortcuts, bookmarks, more ------------------------------------------------------------------------

@Composable
fun QuickPanel(items: List<QuickAction>, shortcuts: Boolean, onShortcuts: (Boolean) -> Unit, onClose: () -> Unit) {
    SidePanel(onClose) {
        Spacer(Modifier.height(6.dp))
        items.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { a -> CircleAction(a, Modifier.weight(1f)) }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        ToggleRow("Shortcuts", shortcuts, onShortcuts)
    }
}

@Composable
fun CustomisePanel(
    all: List<QuickAction>, enabled: Set<String>, onToggle: (String) -> Unit,
    topItems: List<Pair<String, String>>, topEnabled: Set<String>, onTopToggle: (String) -> Unit,
    onClose: () -> Unit,
) {
    SidePanel(onClose) {
        PanelTitle("Customise items")
        PanelHeading("Top bar")
        topItems.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (k, label) -> CheckRow(label, k in topEnabled, Modifier.weight(1f)) { onTopToggle(k) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        PanelHeading("Buttons under the title")
        Text("Pick the buttons shown under the title.", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
        all.filter { it.key != "customise" }.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { a -> CheckRow(a.label, a.key in enabled, Modifier.weight(1f)) { onToggle(a.key) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun BookmarksPanel(activity: VideoActivity, positionMs: Long, onSeek: (Long) -> Unit, onClose: () -> Unit) {
    val id = activity.currentVideoId()
    var marks by remember { mutableStateOf(if (id != null) PlayerHub.store.getLongList("bm_$id").sorted() else emptyList()) }
    fun save(list: List<Long>) {
        marks = list.distinct().sorted()
        if (id != null) PlayerHub.store.putLongList("bm_$id", marks)
    }
    SidePanel(onClose) {
        PanelTitle("Bookmarks")
        LinkRow("Add bookmark at ${fmtTime(positionMs)}") { save(marks + positionMs) }
        if (marks.isEmpty()) Text("Nothing saved for this video yet.", color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 8.dp))
        marks.forEach { m ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    fmtTime(m), color = Color.White, fontSize = 18.sp,
                    modifier = Modifier.weight(1f).clickable { onSeek(m); onClose() }.padding(vertical = 13.dp),
                )
                IconButton(onClick = { save(marks - m) }) { Icon(Icons.Rounded.Close, "Remove", tint = Color.White.copy(alpha = 0.7f)) }
            }
        }
    }
}

@Composable
fun MorePanel(items: List<QuickAction>, onClose: () -> Unit) {
    SidePanel(onClose) {
        PanelTitle("More")
        PanelHeading("Tools")
        items.forEach { a -> LinkRow(a.label, a.icon) { a.onClick() } }
    }
}

// -- dialogs -----------------------------------------------------------------------------------------------

@Composable
fun DecoderDialog(onClose: () -> Unit, onChanged: (Int) -> Unit) {
    var mode by remember { mutableIntStateOf(PlayerHub.decoderMode) }
    val rows = listOf(
        0 to "HW decoder" to "Hardware only. Smoothest, uses the least battery.",
        1 to "HW+ decoder" to "Hardware first, software when the hardware cannot play it.",
        2 to "SW decoder" to "Software first. Plays more formats, but heavy files may stutter.",
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Select decoder") },
        text = {
            Column {
                rows.forEach { (pair, hint) ->
                    val (m, name) = pair
                    Row(
                        Modifier.fillMaxWidth().clickable { mode = m; PlayerHub.setDecoderMode(m); onChanged(m); onClose() }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        RadioButton(selected = mode == m, onClick = null)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
fun RenameDialog(current: String, onDone: (String) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Rename") },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onDone(text.trim()) }, enabled = text.isNotBlank()) { Text("Rename") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
fun VideoInfoDialog(activity: VideoActivity, durationMs: Long, onClose: () -> Unit) {
    val p = activity.player
    val v = p.videoFormat
    val a = p.audioFormat
    val rows = buildList {
        add("Title" to (p.mediaMetadata.title?.toString() ?: ""))
        add("Length" to fmtTime(durationMs))
        add("Decoder" to when (PlayerHub.decoderMode) { 0 -> "Hardware"; 2 -> "Software first"; else -> "Hardware, software backup" })
        if (v != null) {
            add("Resolution" to "${v.width}×${v.height}")
            if (v.frameRate > 0) add("Frame rate" to "${"%.2f".format(v.frameRate).trimEnd('0').trimEnd('.')} fps")
            add("Video" to listOfNotNull(v.sampleMimeType?.substringAfter('/')?.uppercase(), v.codecs).joinToString(" · "))
            if (v.bitrate > 0) add("Video bitrate" to "${v.bitrate / 1000} kbps")
        }
        if (a != null) {
            add("Audio" to listOfNotNull(a.sampleMimeType?.substringAfter('/')?.uppercase(), a.codecs).joinToString(" · "))
            if (a.channelCount > 0) add("Channels" to "${a.channelCount}")
            if (a.sampleRate > 0) add("Sample rate" to "${a.sampleRate} Hz")
            if (a.bitrate > 0) add("Audio bitrate" to "${a.bitrate / 1000} kbps")
        }
    }.filter { it.second.isNotBlank() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Video info") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { (k, value) ->
                    Column {
                        Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(value, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
fun VideoSleepDialog(onClose: () -> Unit) {
    val ui by PlayerHub.ui.collectAsStateWithLifecycle()
    val active = ui.sleepRemainingMs > 0 || ui.sleepEndOfTrack
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Sleep timer") },
        text = {
            Column {
                if (active) {
                    Text(
                        if (ui.sleepEndOfTrack) "Stopping after this video." else "Stopping in ${fmtTime(ui.sleepRemainingMs)}.",
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                listOf(10, 15, 30, 45, 60, 90).forEach { m ->
                    Text(
                        "$m minutes",
                        modifier = Modifier.fillMaxWidth().clickable { PlayerHub.sleepAfter(m); onClose() }.padding(vertical = 12.dp),
                    )
                }
                Text(
                    "End of this video",
                    modifier = Modifier.fillMaxWidth().clickable { PlayerHub.sleepAtEndOfTrack(); onClose() }.padding(vertical = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        dismissButton = { if (active) TextButton(onClick = { PlayerHub.cancelSleep(); onClose() }) { Text("Turn off") } },
    )
}

/** Type a time like 1:23:45 or 12:30 (or just seconds) to jump straight there. */
@Composable
fun JumpDialog(durationMs: Long, onJump: (Long) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val target = remember(text) {
        val parts = text.trim().split(':')
        val nums = parts.map { it.toLongOrNull() }
        if (text.isBlank() || parts.size > 3 || nums.any { it == null || it < 0 }) null
        else nums.filterNotNull().fold(0L) { acc, n -> acc * 60 + n } * 1000L
    }
    val valid = target != null && (durationMs <= 0 || target <= durationMs)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Jump to time") },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    label = { Text("e.g. 1:23:45 or 12:30") }, modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Length ${fmtTime(durationMs)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { target?.let(onJump) }, enabled = valid) { Text("Go") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
