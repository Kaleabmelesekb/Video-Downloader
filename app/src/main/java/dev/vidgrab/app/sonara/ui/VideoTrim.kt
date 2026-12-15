package dev.vidgrab.app.sonara.ui

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import dev.vidgrab.app.sonara.player.PlayerHub
import kotlinx.coroutines.delay
import java.io.File

/** Cuts a piece out of the playing video into a new file in Movies/Sonara. */
@UnstableApi
object ClipExporter {
    fun start(ctx: Context, source: Uri, startMs: Long, endMs: Long, onDone: (String?) -> Unit): Transformer {
        val out = File(ctx.cacheDir, "clip_${System.currentTimeMillis()}.mp4")
        val item = MediaItem.Builder().setUri(source)
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(endMs).build())
            .build()
        val main = Handler(Looper.getMainLooper())
        val t = Transformer.Builder(ctx).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                Thread {
                    val ok = try {
                        val values = ContentValues().apply {
                            put(MediaStore.Video.Media.DISPLAY_NAME, "Sonara_clip_${System.currentTimeMillis()}.mp4")
                            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Sonara")
                        }
                        val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        if (uri == null) false else {
                            ctx.contentResolver.openOutputStream(uri)?.use { o -> out.inputStream().use { it.copyTo(o) } }
                            true
                        }
                    } catch (_: Throwable) {
                        false
                    }
                    out.delete()
                    main.post { onDone(if (ok) null else "Could not save the clip") }
                }.start()
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                out.delete()
                main.post { onDone(exportException.message ?: "Could not cut this video") }
            }
        }).build()
        t.start(EditedMediaItem.Builder(item).build(), out.absolutePath)
        return t
    }
}

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun TrimDialog(positionMs: Long, durationMs: Long, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val source = remember { PlayerHub.player.currentMediaItem?.localConfiguration?.uri }
    var range by remember { mutableStateOf(0f..1f) }
    var working by remember { mutableStateOf<Transformer?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }
    val from = (range.start * durationMs).toLong()
    val to = (range.endInclusive * durationMs).toLong()
    LaunchedEffect(working) {
        val t = working ?: return@LaunchedEffect
        val holder = ProgressHolder()
        while (working === t) {
            t.getProgress(holder)
            progress = holder.progress / 100f
            delay(300)
        }
    }
    AlertDialog(
        onDismissRequest = { if (working == null) onClose() },
        title = { Text("Cut a clip") },
        text = {
            Column {
                if (source == null || durationMs <= 0) {
                    Text("Only videos stored on this phone can be cut.")
                } else {
                    Row {
                        Text("${fmtTime(from)}", modifier = Modifier.weight(1f))
                        Text("${fmtTime(to)}  (${fmtTime(to - from)} long)")
                    }
                    RangeSlider(value = range, onValueChange = { if (working == null) range = it }, valueRange = 0f..1f,
                        colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = SliderBlue, activeTrackColor = SliderBlue))
                    Row {
                        TextButton(onClick = { if (working == null && positionMs < to) range = (positionMs.toFloat() / durationMs)..range.endInclusive }) { Text("Start = now") }
                        TextButton(onClick = { if (working == null && positionMs > from) range = range.start..(positionMs.toFloat() / durationMs) }) { Text("End = now") }
                    }
                    if (working != null) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        Text("Cutting…", modifier = Modifier.padding(top = 4.dp))
                    }
                    message?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
                }
            }
        },
        confirmButton = {
            if (source != null && durationMs > 0) {
                TextButton(
                    enabled = working == null && to - from >= 1000,
                    onClick = {
                        message = null
                        working = ClipExporter.start(ctx, source, from, to) { err ->
                            working = null
                            message = err ?: "Saved to Movies/Sonara"
                        }
                    },
                ) { Text("Cut") }
            }
        },
        dismissButton = {
            TextButton(onClick = { working?.cancel(); working = null; onClose() }) { Text(if (working != null) "Cancel" else "Close") }
        },
    )
}
