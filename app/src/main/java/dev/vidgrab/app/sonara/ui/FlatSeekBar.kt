package dev.vidgrab.app.sonara.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp

/** MX Player's progress bar: a flat outlined rectangle, filled from the left inside the outline. */
@Composable
fun FlatSeekBar(
    fraction: Float,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
) {
    var width by remember { mutableIntStateOf(1) }
    Box(
        modifier
            .height(40.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    onChange((o.x / width).coerceIn(0f, 1f))
                    onDone()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> onChange((o.x / width).coerceIn(0f, 1f)) },
                    onDragEnd = onDone,
                    onDragCancel = onDone,
                ) { change, _ ->
                    onChange((change.position.x / width).coerceIn(0f, 1f))
                    change.consume()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // A thin light outline with the played part filled inside it, edge to edge, and no knob. Like MX Player.
            val h = 13.dp.toPx()
            val top = (size.height - h) / 2f
            val line = 1.dp.toPx()
            val inset = 2.5.dp.toPx()
            drawRect(Color.White.copy(alpha = 0.85f), Offset(line / 2f, top), Size(size.width - line, h), style = Stroke(line))
            val inner = size.width - inset * 2
            drawRect(color.copy(alpha = 0.92f), Offset(inset, top + inset), Size(inner * fraction.coerceIn(0f, 1f), h - inset * 2))
        }
    }
}

/** The music player's bar: a thin line filled from the left, with a round knob. */
@Composable
fun ThinSeekBar(
    fraction: Float,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    var width by remember { mutableIntStateOf(1) }
    Box(
        modifier
            .height(32.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    onChange((o.x / width).coerceIn(0f, 1f))
                    onDone()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> onChange((o.x / width).coerceIn(0f, 1f)) },
                    onDragEnd = onDone,
                    onDragCancel = onDone,
                ) { change, _ ->
                    onChange((change.position.x / width).coerceIn(0f, 1f))
                    change.consume()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val knob = 6.dp.toPx()
            val usable = size.width - knob * 2
            val x = knob + usable * fraction.coerceIn(0f, 1f)
            val cy = size.height / 2f
            drawLine(trackColor, Offset(knob, cy), Offset(size.width - knob, cy), strokeWidth = 1.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(color, Offset(knob, cy), Offset(x, cy), strokeWidth = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(color, knob, Offset(x, cy))
        }
    }
}
