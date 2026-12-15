package dev.vidgrab.app.sonara.player

import android.media.audiofx.Visualizer
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** Live spectrum bars from the output mix. Needs the record-audio permission; fails quietly without it. */
class VisualizerHub {
    companion object {
        const val BARS = 40
    }

    private var viz: Visualizer? = null
    private val smooth = FloatArray(BARS)
    private val _bars = MutableStateFlow(FloatArray(BARS))
    val bars: StateFlow<FloatArray> = _bars

    val running: Boolean get() = viz != null

    private var captureSize = 1024
    private var bassAvg = 0f
    private var fluxAvg = 0f
    private var prevLevel = 0f
    private var lastKickNs = 0L
    private val _kicks = MutableSharedFlow<Float>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** One value (0.4 to 1, the hit's strength) each time a kick drum or bass hit lands. Nothing in between. */
    val kicks: SharedFlow<Float> = _kicks

    fun start(session: Int): Boolean {
        stop()
        if (session <= 0) return false
        return try {
            val v = Visualizer(session)
            val range = Visualizer.getCaptureSizeRange()
            captureSize = minOf(1024, range[1]).coerceAtLeast(range[0])
            v.setCaptureSize(captureSize)
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}

                override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) consume(fft, samplingRate)
                }
            }, Visualizer.getMaxCaptureRate(), false, true)
            v.setEnabled(true)
            viz = v
            true
        } catch (_: Throwable) {
            viz = null
            false
        }
    }

    private fun consume(fft: ByteArray, samplingRateMilliHz: Int) {
        val pairs = fft.size / 2
        if (pairs < 4) return
        // Bass: roughly 40 to 130 Hz. Each bin is sampling rate / capture size wide.
        val binHz = (samplingRateMilliHz / 1000f).coerceAtLeast(8000f) / captureSize
        val k0 = max(1, (40f / binHz).roundToInt())
        val k1 = (max(k0, (130f / binHz).roundToInt())).coerceAtMost(pairs - 1)
        var bassPeak = 0f
        for (k in k0..k1) bassPeak = max(bassPeak, hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat()))
        val level = (ln(1f + bassPeak) / ln(1f + 181f)).coerceIn(0f, 1f)
        // A kick is a sudden jump in the low end, well above the usual jumps, that is also louder than the sustained bass.
        val flux = (level - prevLevel).coerceAtLeast(0f)
        val now = System.nanoTime()
        val isKick = flux > max(0.07f, fluxAvg * 2.4f) && level > 0.3f && level > bassAvg * 1.12f &&
            now - lastKickNs > 170_000_000L
        if (isKick) {
            lastKickNs = now
            _kicks.tryEmit(((level - bassAvg) * 3f + 0.4f).coerceIn(0.4f, 1f))
        }
        fluxAvg = fluxAvg * 0.92f + flux * 0.08f
        bassAvg = bassAvg * 0.93f + level * 0.07f
        prevLevel = level
        val usable = pairs / 2 // the low half carries the music
        val out = FloatArray(BARS)
        for (b in 0 until BARS) {
            // Log-spaced bins so bass gets room and treble is not squashed into one bar.
            val from = 1 + (usable.toFloat().pow(b / BARS.toFloat()) - 1f).toInt()
            val to = max(from + 1, 1 + (usable.toFloat().pow((b + 1) / BARS.toFloat()) - 1f).toInt())
            var peak = 0f
            for (k in from until minOf(to, usable)) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                peak = max(peak, hypot(re, im))
            }
            val lv = (ln(1f + peak) / ln(1f + 181f)).coerceIn(0f, 1f)
            smooth[b] = if (lv > smooth[b]) lv else smooth[b] * 0.85f + lv * 0.15f
            out[b] = smooth[b]
        }
        _bars.value = out
    }

    fun stop() {
        try {
            viz?.setEnabled(false)
            viz?.release()
        } catch (_: Throwable) {
        }
        viz = null
        smooth.fill(0f)
        bassAvg = 0f
        fluxAvg = 0f
        prevLevel = 0f
        _bars.value = FloatArray(BARS)
    }
}
