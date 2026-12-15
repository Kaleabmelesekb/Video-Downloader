package dev.vidgrab.app.sonara.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

/** The blue of the video progress bar. */
val SliderBlue = Color(0xFF4DA3FF)

/** Every slider in the app: a hairline track, a thin blue fill and a small round knob, like the progress bars. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val accent = if (enabled) SliderBlue else MaterialTheme.colorScheme.outline
    val base = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        thumb = { Box(Modifier.size(13.dp).background(accent, CircleShape)) },
        track = { st ->
            val span = (st.valueRange.endInclusive - st.valueRange.start).coerceAtLeast(1e-6f)
            val f = ((st.value - st.valueRange.start) / span).coerceIn(0f, 1f)
            Canvas(Modifier.fillMaxWidth().height(13.dp)) {
                val y = size.height / 2
                drawLine(base, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
                if (f > 0f) drawLine(accent, Offset(0f, y), Offset(size.width * f, y), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            }
        },
    )
}
