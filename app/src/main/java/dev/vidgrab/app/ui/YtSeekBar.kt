package dev.vidgrab.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

val YtRed = Color(0xFFFF0000)

/**
 * A thin line like YouTube's: grey track, lighter grey for what is loaded, red for what was played, and a red dot that
 * appears while the finger is on it. Tap or drag to move; [interactive] false draws it without a touch area.
 */
@Composable
fun YtSeekBar(
    progress: Float, buffered: Float, modifier: Modifier = Modifier, interactive: Boolean = true,
    onSeekStart: () -> Unit = {}, onSeek: (Float) -> Unit = {}, onSeekEnd: (Float) -> Unit = {},
) {
    var width by remember { mutableStateOf(1f) }
    var touching by remember { mutableStateOf(false) }
    val gestures = if (!interactive) Modifier else Modifier
        .pointerInput(Unit) { detectTapGestures { o -> val f = (o.x / width).coerceIn(0f, 1f); onSeekStart(); onSeek(f); onSeekEnd(f) } }
        .pointerInput(Unit) {
            var f = 0f
            detectHorizontalDragGestures(
                onDragStart = { o -> touching = true; f = (o.x / width).coerceIn(0f, 1f); onSeekStart(); onSeek(f) },
                onDragEnd = { touching = false; onSeekEnd(f) },
                onDragCancel = { touching = false; onSeekEnd(f) },
                onHorizontalDrag = { change, _ -> f = (change.position.x / width).coerceIn(0f, 1f); onSeek(f) },
            )
        }
    Box(modifier.fillMaxWidth().height(if (interactive) 26.dp else 3.dp).then(gestures)) {
        Canvas(Modifier.matchParentSize()) {
            width = size.width.coerceAtLeast(1f)
            val h = (if (touching) 4.dp else 3.dp).toPx()
            val y = size.height / 2 - h / 2
            drawRect(Color.White.copy(alpha = 0.3f), Offset(0f, y), Size(size.width, h))
            drawRect(Color.White.copy(alpha = 0.5f), Offset(0f, y), Size(size.width * buffered.coerceIn(0f, 1f), h))
            val x = size.width * progress.coerceIn(0f, 1f)
            drawRect(YtRed, Offset(0f, y), Size(x, h))
            if (interactive) drawCircle(YtRed, radius = (if (touching) 8.dp else 6.dp).toPx(), center = Offset(x, size.height / 2))
        }
    }
}
