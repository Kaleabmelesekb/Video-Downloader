package dev.vidgrab.app.sonara.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vidgrab.app.sonara.player.PlayerHub
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// -- saved player preferences ----------------------------------------------------------------------------------

class IntPref(private val key: String, def: Int) {
    private var st by mutableIntStateOf(PlayerHub.store.getInt(key, def))
    var v: Int
        get() = st
        set(x) { st = x; PlayerHub.store.putInt(key, x) }
}

class BoolPref(private val key: String, def: Boolean) {
    private var st by mutableStateOf(PlayerHub.store.getBool(key, def))
    var v: Boolean
        get() = st
        set(x) { st = x; PlayerHub.store.putBool(key, x) }
}

class FloatPref(private val key: String, def: Float) {
    private var st by mutableStateOf(PlayerHub.store.getFloat(key, def))
    var v: Float
        get() = st
        set(x) { st = x; PlayerHub.store.putFloat(key, x) }
}

/** Everything in the player's settings screen. Each one is saved the moment it changes. */
class VideoPrefs {
    init {
        // Settings from the first version of this screen are cleared once, so nothing odd is left switched on.
        if (!PlayerHub.store.getBool("vp_reset_2", false)) {
            PlayerHub.store.putInt("vp_touch", 0)
            PlayerHub.store.putBool("vp_g_dplay", true)
            PlayerHub.store.putBool("vp_reset_2", true)
        }
    }

    // style
    val barStyle = IntPref("vp_bar_style", 0) // 0 thin, 1 flat
    val barColor = IntPref("vp_bar_color", 0xFFFFFFFF.toInt())
    val barBelow = BoolPref("vp_bar_below", false)
    // screen
    val orientation = IntPref("vp_orient", 0) // 0 follow the video, 1 landscape, 2 portrait, 3 sensor
    val showRemaining = BoolPref("vp_remaining", false)
    val showAtStart = BoolPref("vp_start_ui", true)
    val clockInBar = BoolPref("vp_clock", false)
    // controls
    val touchAction = IntPref("vp_touch", 0)
    val lockMode = IntPref("vp_lock", 0) // 0 lock, 1 kids lock, 2 kids lock with touch effects
    val hideEnabled = BoolPref("vp_hide_on", true)
    val hideSecs = FloatPref("vp_hide_secs", 6f)
    val gSeek = BoolPref("vp_g_seek", true)
    val gZoom = BoolPref("vp_g_zoom", true)
    val gVolume = BoolPref("vp_g_vol", true)
    val gBright = BoolPref("vp_g_bright", true)
    val gDoublePlay = BoolPref("vp_g_dplay", true)
    val gDoubleSeek = BoolPref("vp_g_dseek", true)
    val gLong = BoolPref("vp_g_long", true)
    // navigation
    val seekSpeed = FloatPref("vp_seek_speed", 25f) // seconds for each inch of finger travel
    val moveButtons = BoolPref("vp_move_btns", false)
    val moveInterval = IntPref("vp_move_int", 10)
    val prevNext = BoolPref("vp_prev_next", true)
    val showWhileSeeking = BoolPref("vp_seek_pos", true)
}

private val BarColors = listOf(0xFFFFFFFF.toInt(), 0xFF4DA3FF.toInt(), 0xFFE5484D.toInt(), 0xFF3DD68C.toInt(), 0xFFFFB224.toInt(), 0xFFB57BFF.toInt())

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(shown, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
        }
        ThinSlider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun ChipRow(items: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, t -> Pill(t, selected == i) { onPick(i) } }
    }
}

/** The player's settings, in the same groups MX uses: Style, Screen, Controls, Navigation and subtitle Layout. */
@Composable
fun PlayerSettingsPanel(vp: VideoPrefs, subStyle: SubtitleStyle, onSubtitleText: () -> Unit, onClose: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Style", "Screen", "Controls", "Navigation", "Layout")
    SidePanel(onClose) {
        PanelTitle("Settings")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { i, t -> Pill(t, tab == i) { tab = i } }
        }
        when (tab) {
            0 -> {
                PanelHeading("Progress bar")
                ChipRow(listOf("Thin line", "Flat bar"), vp.barStyle.v) { vp.barStyle.v = it }
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BarColors.forEach { c ->
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                                .border(if (vp.barColor.v == c) 3.dp else 1.dp, if (vp.barColor.v == c) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.4f), CircleShape)
                                .clickable { vp.barColor.v = c },
                        )
                    }
                }
                CheckRow("Place progress bar below buttons", vp.barBelow.v) { vp.barBelow.v = it }
            }
            1 -> {
                PanelHeading("Orientation")
                ChipRow(listOf("Use video orientation", "Landscape", "Portrait", "Sensor"), vp.orientation.v) { vp.orientation.v = it }
                CheckRow("Show remaining time", vp.showRemaining.v) { vp.showRemaining.v = it }
                CheckRow("Show battery and clock in the title bar", vp.clockInBar.v) { vp.clockInBar.v = it }
                CheckRow("Show interface when a video starts", vp.showAtStart.v) { vp.showAtStart.v = it }
            }
            2 -> {
                PanelHeading("Touch action")
                ChipRow(
                    listOf("Show or hide interface", "Pause or resume", "Show interface + pause", "Show, then pause"),
                    vp.touchAction.v,
                ) { vp.touchAction.v = it }
                PanelHeading("Lock mode")
                ChipRow(listOf("Lock", "Kids lock", "Kids lock + touch effects"), vp.lockMode.v) { vp.lockMode.v = it }
                PanelHeading("Gestures")
                CheckRow("Seek position", vp.gSeek.v) { vp.gSeek.v = it }
                CheckRow("Video zoom and pan (pinch)", vp.gZoom.v) { vp.gZoom.v = it }
                CheckRow("Volume (right side)", vp.gVolume.v) { vp.gVolume.v = it }
                CheckRow("Brightness (left side)", vp.gBright.v) { vp.gBright.v = it }
                CheckRow("Play or pause (double tap middle)", vp.gDoublePlay.v) { vp.gDoublePlay.v = it }
                CheckRow("Rewind or forward (double tap sides)", vp.gDoubleSeek.v) { vp.gDoubleSeek.v = it }
                CheckRow("2× speed (long press)", vp.gLong.v) { vp.gLong.v = it }
                PanelHeading("Interface")
                CheckRow("Hide the interface by itself", vp.hideEnabled.v) { vp.hideEnabled.v = it }
                if (vp.hideEnabled.v) {
                    SliderRow("Wait before hiding", vp.hideSecs.v, 2f..15f, "${vp.hideSecs.v.roundToInt()} sec") { vp.hideSecs.v = it.roundToInt().toFloat() }
                }
            }
            3 -> {
                SliderRow("Seek speed (seconds per inch)", vp.seekSpeed.v, 5f..60f, "${vp.seekSpeed.v.roundToInt()}") { vp.seekSpeed.v = it.roundToInt().toFloat() }
                CheckRow("Forward and backward buttons", vp.moveButtons.v) { vp.moveButtons.v = it }
                SliderRow("Move interval", vp.moveInterval.v.toFloat(), 3f..60f, "${vp.moveInterval.v} sec") { vp.moveInterval.v = it.roundToInt() }
                CheckRow("Previous and next buttons", vp.prevNext.v) { vp.prevNext.v = it }
                CheckRow("Show the position while seeking", vp.showWhileSeeking.v) { vp.showWhileSeeking.v = it }
            }
            else -> {
                SliderRow("Subtitle size", subStyle.size, 0.6f..2.2f, "${(subStyle.size * 100).roundToInt()}%") { subStyle.size = it; subStyle.save() }
                SliderRow("Bottom margin", subStyle.bottom, 0f..0.4f, "${(subStyle.bottom * 100).roundToInt()}") { subStyle.bottom = it; subStyle.save() }
                PanelHeading("Background")
                ChipRow(SubtitleStyle.BackgroundNames, subStyle.background) { subStyle.background = it; subStyle.save() }
                LinkRow("More subtitle text options") { onSubtitleText() }
            }
        }
    }
}

// -- aspect ratio ----------------------------------------------------------------------------------------------

val AspectModes = listOf("fit" to "Default", "crop" to "Crop to fill", "stretch" to "Stretch", "1:1" to "1:1", "4:3" to "4:3", "16:9" to "16:9", "18:9" to "18:9", "21:9" to "21:9", "2.21:1" to "2.21:1", "2.35:1" to "2.35:1", "2.39:1" to "2.39:1")

fun aspectRatioOf(mode: String): Float? = when (mode) {
    "1:1" -> 1f
    "4:3" -> 4f / 3f
    "16:9" -> 16f / 9f
    "18:9" -> 2f
    "21:9" -> 21f / 9f
    "2.21:1" -> 2.21f
    "2.35:1" -> 2.35f
    "2.39:1" -> 2.39f
    else -> null
}

@Composable
fun AspectPanel(mode: String, applyAll: Boolean, onPick: (String) -> Unit, onApplyAll: (Boolean) -> Unit, onClose: () -> Unit) {
    SidePanel(onClose) {
        PanelTitle("Aspect ratio")
        AspectModes.forEach { (id, label) -> RadioRow(label, mode == id) { onPick(id) } }
        CheckRow("Apply to all videos", applyAll) { onApplyAll(it) }
    }
}

// -- A-B repeat ------------------------------------------------------------------------------------------------

/** The small A / B card in the corner: set the start, set the end, and the part in between repeats. */
@Composable
fun BoxScope.AbOverlay(a: Long?, b: Long?, onA: () -> Unit, onB: () -> Unit, onClose: () -> Unit) {
    Column(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = 84.dp)
            .width(230.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("A - B Repeat", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.Close, "Close", tint = Color.White, modifier = Modifier.size(20.dp).clickable(onClick = onClose))
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AbButton("A", a, Modifier.weight(1f), onA)
            AbButton("B", b, Modifier.weight(1f), onB)
        }
    }
}

@Composable
private fun AbButton(label: String, at: Long?, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(4.dp)).background(if (at != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        if (at != null) Text(fmtTime(at), color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
    }
}

// -- sleep timer with a number pad -----------------------------------------------------------------------------

@Composable
fun SleepKeypadDialog(onClose: () -> Unit) {
    val ui by PlayerHub.ui.collectAsStateWithLifecycle()
    val active = ui.sleepRemainingMs > 0 || ui.sleepEndOfTrack
    var digits by remember { mutableStateOf("") }
    var finish by remember { mutableStateOf(false) }
    val n = digits.padStart(4, '0')
    val hours = n.substring(0, 2).toInt()
    val mins = n.substring(2).toInt()
    val total = hours * 60 + mins
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Sleep timer") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (active) {
                    Text(
                        if (ui.sleepEndOfTrack) "Stopping after this video." else "Stopping in ${fmtTime(ui.sleepRemainingMs)}.",
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$hours", fontSize = 40.sp)
                    Text("h ", fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
                    Text("%02d".format(mins), fontSize = 40.sp)
                    Text("m", fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
                    Spacer(Modifier.width(12.dp))
                    Icon(Icons.Rounded.Close, "Clear", Modifier.size(24.dp).clickable { digits = digits.dropLast(1) })
                }
                Spacer(Modifier.height(8.dp))
                listOf("123", "456", "789", "0").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        row.forEach { d ->
                            Box(
                                Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .clickable { if (digits.length < 4) digits = (digits + d).trimStart('0') },
                                contentAlignment = Alignment.Center,
                            ) { Text(d.toString(), fontSize = 20.sp) }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { finish = !finish }.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(checked = finish, onCheckedChange = null)
                    Spacer(Modifier.width(10.dp))
                    Text("Play last media to the end", fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = total > 0 || finish,
                onClick = {
                    if (total > 0) PlayerHub.sleepAfter(total, finish) else PlayerHub.sleepAtEndOfTrack()
                    onClose()
                },
            ) { Text("Start") }
        },
        dismissButton = { TextButton(onClick = { PlayerHub.cancelSleep(); onClose() }) { Text("Stop") } },
    )
}

// -- audio effect presets and equalizer, in two tabs -----------------------------------------------------------

private class FxPreset(val name: String, val curve: (Float) -> Float, val bass: Int, val virt: Int)

private val FxPresets = listOf(
    FxPreset("Original", { 0f }, 0, 0),
    FxPreset("Clarity", { t -> if (t < 0.3f) -0.2f else if (t < 0.6f) 0.1f else 0.5f }, 0, 0),
    FxPreset("Bass Boost", { t -> if (t < 0.2f) 0.9f else if (t < 0.45f) 0.45f else 0f }, 600, 0),
    FxPreset("Treble Boost", { t -> if (t > 0.65f) 0.8f else if (t > 0.4f) 0.2f else -0.1f }, 0, 0),
    FxPreset("Movie", { t -> if (t < 0.3f) 0.5f else if (t < 0.6f) -0.1f else 0.3f }, 300, 600),
    FxPreset("Music", { t -> if (t < 0.3f) 0.4f else if (t < 0.6f) -0.1f else 0.4f }, 0, 0),
)

@Composable
fun AudioFxPanel(startTab: Int, onClose: () -> Unit) {
    val eq by PlayerHub.effects.state.collectAsStateWithLifecycle()
    val fx = PlayerHub.effects
    var tab by remember { mutableIntStateOf(startTab) }
    var picked by remember { mutableIntStateOf(-1) }
    SidePanel(onClose) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            Pill("Audio Effect", tab == 0) { tab = 0 }
            Pill("Equalizer", tab == 1) { tab = 1 }
        }
        if (!eq.available) {
            Text("Effects attach once the sound starts. Try again in a moment.", color = Color.White.copy(alpha = 0.7f))
            return@SidePanel
        }
        ToggleRow(if (tab == 0) "Effects on" else "Equalizer", eq.enabled) { fx.setEnabled(it) }
        if (tab == 0) {
            FxPresets.chunked(2).forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { c, p ->
                        val idx = r * 2 + c
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .background(if (picked == idx) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.1f))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                .clickable {
                                    picked = idx
                                    fx.setEnabled(true)
                                    val n = eq.levels.size
                                    for (i in 0 until n) {
                                        val t = if (n > 1) i / (n - 1f) else 0f
                                        fx.setBand(i, (p.curve(t) * eq.maxLevel * 0.7f).roundToInt().coerceIn(eq.minLevel, eq.maxLevel))
                                    }
                                    fx.setBass(p.bass)
                                    fx.setVirtualizer(p.virt)
                                }
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(p.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            Text("Bass boost  ${eq.bass / 10}%" + if (!eq.bassSupported) "  (not on this phone)" else "", color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp))
            ThinSlider(value = eq.bass / 10f, onValueChange = { fx.setBass((it * 10).roundToInt()) }, valueRange = 0f..100f, enabled = eq.bassSupported)
            Text("Virtualizer  ${eq.virt / 10}%" + if (!eq.virtSupported) "  (not on this phone)" else "", color = Color.White, fontSize = 15.sp)
            ThinSlider(value = eq.virt / 10f, onValueChange = { fx.setVirtualizer((it * 10).roundToInt()) }, valueRange = 0f..100f, enabled = eq.virtSupported)
            Text("Loudness boost  ${(eq.loudness / 15f).roundToInt()}%", color = Color.White, fontSize = 15.sp)
            ThinSlider(value = eq.loudness / 15f, onValueChange = { fx.setLoudness((it * 15).roundToInt()) }, valueRange = 0f..100f)
        } else {
            if (eq.presets.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Custom", eq.preset < 0) { fx.reset() }
                    eq.presets.forEachIndexed { i, name -> Pill(name, eq.preset == i) { fx.usePreset(i) } }
                }
            }
            eq.freqsHz.forEachIndexed { i, hz ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (hz >= 1000) "${hz / 1000}k" else "$hz", color = Color.White, fontSize = 13.sp, modifier = Modifier.width(40.dp))
                    ThinSlider(
                        value = eq.levels.getOrElse(i) { 0 }.toFloat(),
                        onValueChange = { fx.setBand(i, it.roundToInt()) },
                        valueRange = eq.minLevel.toFloat()..eq.maxLevel.toFloat(),
                        enabled = eq.enabled, modifier = Modifier.weight(1f),
                    )
                    Text("${eq.levels.getOrElse(i) { 0 } / 100} dB", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.width(52.dp))
                }
            }
            PanelHeading("Reverb")
            if (eq.reverbSupported) {
                ChipRow(listOf("None", "Small room", "Medium room", "Large room", "Medium hall", "Large hall", "Plate"), eq.reverb) { fx.setReverb(it) }
            } else {
                Text("Not on this phone", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
            }
            val st by dev.vidgrab.app.sonara.player.Studio.state.collectAsState()
            PanelHeading("Studio equalizer")
            ChipRow(
                listOf("Off") + dev.vidgrab.app.sonara.player.Studio.eqPresets.map { it.name },
                if (!st.eqOn) 0 else dev.vidgrab.app.sonara.player.Studio.eqPresetIndex(st) + 1,
            ) { i ->
                if (i == 0) dev.vidgrab.app.sonara.player.Studio.update { it.copy(eqOn = false) }
                else dev.vidgrab.app.sonara.player.Studio.pickEq(dev.vidgrab.app.sonara.player.Studio.eqPresets[i - 1])
            }
            PanelHeading("Studio reverb")
            ChipRow(listOf("Off") + dev.vidgrab.app.sonara.player.Studio.rooms.map { it.name }, if (!st.reverbOn) 0 else -1) { i ->
                if (i == 0) dev.vidgrab.app.sonara.player.Studio.update { it.copy(reverbOn = false) }
                else dev.vidgrab.app.sonara.player.Studio.pickRoom(dev.vidgrab.app.sonara.player.Studio.rooms[i - 1])
            }
            if (st.reverbOn) {
                Text("Mix  ${(st.mix * 100).roundToInt()}%", color = Color.White, fontSize = 15.sp)
                ThinSlider(value = st.mix, onValueChange = { v -> dev.vidgrab.app.sonara.player.Studio.update { it.copy(mix = v) } }, valueRange = 0f..1f)
                Text("Decay  %.1f s".format(st.decay), color = Color.White, fontSize = 15.sp)
                ThinSlider(value = st.decay, onValueChange = { v -> dev.vidgrab.app.sonara.player.Studio.update { it.copy(decay = v) } }, valueRange = 0.2f..8f)
            }
            Text("Every control: Now Playing menu → Equalizer.", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
            TextButton(onClick = { fx.reset() }) { Text("Reset") }
        }
    }
}

// -- screenshot preview ----------------------------------------------------------------------------------------

/** After a screenshot: the picture itself, with share and delete, for a few seconds. */
@Composable
fun BoxScope.ShotToolbar(shot: dev.vidgrab.app.sonara.VideoActivity.Shot?, onShare: () -> Unit, onDelete: () -> Unit, onGone: () -> Unit) {
    LaunchedEffect(shot) {
        if (shot != null) {
            delay(5000)
            onGone()
        }
    }
    if (shot == null) return
    Row(
        Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val img = remember(shot.bmp) { shot.bmp.asImageBitmap() }
        Image(
            img, "Screenshot", Modifier.size(width = 110.dp, height = 62.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Crop,
        )
        Row(
            Modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, "Share", tint = Color.White) }
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, "Delete", tint = Color.White) }
        }
    }
}

@Suppress("unused")
private fun keepBitmapImport(b: Bitmap) = b

// -- kids lock: touches draw a ring -----------------------------------------------------------------------------

class SparkPoint(val id: Long, val at: androidx.compose.ui.geometry.Offset)

@Composable
fun Spark(at: androidx.compose.ui.geometry.Offset, onDone: () -> Unit) {
    val p = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        p.animateTo(1f, androidx.compose.animation.core.tween(650))
        onDone()
    }
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val k = p.value
        drawCircle(Color.White.copy(alpha = (1f - k) * 0.85f), radius = 26.dp.toPx() + 90.dp.toPx() * k, center = at, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
        drawCircle(Color(0xFFFFB224).copy(alpha = (1f - k) * 0.6f), radius = 18.dp.toPx() * (1f - k) + 4.dp.toPx(), center = at)
    }
}
