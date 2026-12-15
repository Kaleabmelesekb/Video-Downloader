package dev.vidgrab.app.sonara.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.DefaultRenderersFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** One kick or bass hit: when it is heard, in the song's own time, and how hard it hit (0.45 to 1). */
class Beat(val timeUs: Long, val strength: Float)

/**
 * Finds kick drum and bass hits in the sound itself. It reads the raw audio on its way to the speaker, so it sees every
 * sample with no microphone permission and no capture-rate limit, and it knows the exact time of each hit. The screen
 * then fires the hit when that time is actually heard, which keeps the pop on the beat.
 */
object BeatTap {
    @Volatile var enabled = false
        set(value) {
            field = value
            if (!value) beats.clear()
        }

    private val beats = ConcurrentLinkedQueue<Beat>()
    @Volatile private var audibleUs = 0L
    @Volatile private var audibleAtNs = 0L
    @Volatile private var playing = false

    internal fun emit(b: Beat) {
        beats.add(b)
        while (beats.size > 48) beats.poll()
    }

    internal fun clear() = beats.clear()

    internal fun heard(positionUs: Long) {
        audibleUs = positionUs
        audibleAtNs = System.nanoTime()
    }

    internal fun setPlaying(p: Boolean) {
        if (!p) audibleUs = nowUs()
        playing = p
        audibleAtNs = System.nanoTime()
    }

    private fun nowUs(): Long = if (playing) audibleUs + (System.nanoTime() - audibleAtNs) / 1000 else audibleUs

    /** The next hit that has reached the speaker by now, or null. Called every frame by the screen. */
    fun poll(): Beat? {
        val now = nowUs()
        while (true) {
            val head = beats.peek() ?: return null
            if (head.timeUs > now) return null
            beats.poll()
            if (now - head.timeUs < 250_000) return head // older than that means the screen was not watching
        }
    }
}

/** The player's usual renderers, with a sink that lets [BeatTap] listen in. */
@UnstableApi
class SonaraRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink? {
        // A roomy audio buffer: a heavy video start (4K decoding) can hold the playback thread for a moment, and a small
        // buffer runs dry in that moment, which is the crackle at the start of some videos.
        val sizes = DefaultAudioTrackBufferSizeProvider.Builder()
            .setMinPcmBufferDurationUs(600_000)
            .setMaxPcmBufferDurationUs(1_500_000)
            .setPcmBufferMultiplicationFactor(8)
            .build()
        val base = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioTrackBufferSizeProvider(sizes)
            .setAudioProcessors(arrayOf<androidx.media3.common.audio.AudioProcessor>(StudioProcessor()))
            .build()
        return BeatSink(base)
    }
}

@UnstableApi
private class BeatSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private val detector = KickDetector()
    private var rate = 0
    private var channels = 0
    private var float = false
    private var analyse = false
    private var curBuffer: ByteBuffer? = null
    private var curTimeUs = Long.MIN_VALUE
    private var basePos = 0

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
        rate = inputFormat.sampleRate
        channels = inputFormat.channelCount
        float = inputFormat.pcmEncoding == C.ENCODING_PCM_FLOAT
        analyse = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW && rate > 8000 && channels in 1..8 &&
            (inputFormat.pcmEncoding == C.ENCODING_PCM_16BIT || float)
        detector.configure(rate)
        curBuffer = null
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (!analyse || !BeatTap.enabled) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        // The same buffer comes back until the sink has taken all of it, so only the newly taken part is analysed.
        if (buffer !== curBuffer || presentationTimeUs != curTimeUs) {
            curBuffer = buffer
            curTimeUs = presentationTimeUs
            basePos = buffer.position()
        }
        val before = buffer.position()
        val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        val after = buffer.position()
        if (after > before) {
            val view = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            view.position(before)
            view.limit(after)
            val bytesPerFrame = channels * (if (float) 4 else 2)
            val startFrame = (before - basePos) / bytesPerFrame
            detector.process(view, channels, float, presentationTimeUs, startFrame)
        }
        return done
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val p = super.getCurrentPositionUs(sourceEnded)
        if (p != AudioSink.CURRENT_POSITION_NOT_SET) BeatTap.heard(p)
        return p
    }

    override fun play() {
        super.play()
        BeatTap.setPlaying(true)
    }

    override fun pause() {
        super.pause()
        BeatTap.setPlaying(false)
    }

    override fun flush() {
        super.flush()
        detector.reset()
        BeatTap.clear()
        curBuffer = null
    }

    override fun reset() {
        super.reset()
        detector.reset()
        BeatTap.clear()
        curBuffer = null
    }
}

/**
 * Kick detection on raw audio.
 *
 *  1. Mix to mono and split into a bass band (below about 110 Hz) and a mid band (250 Hz to 2.5 kHz).
 *  2. Every 5 ms measure how loud each band is, and how far the bass just jumped, in log terms. A log jump does not
 *     depend on how loud the track is, so a crowded, compressed drop still shows its kicks.
 *  3. A hit counts only if the bass jumped clearly more than it usually does (mean plus a few standard deviations of
 *     recent jumps) and more than the mids did. Vocals, snares and synth leads move the mids, not the bass.
 *  4. The jump must be a peak, and hits need a short gap between them.
 */
private class KickDetector {
    private class Biquad {
        var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
        private var z1 = 0.0; private var z2 = 0.0
        fun lowpass(rate: Int, hz: Double) = design(rate, hz, false)
        fun highpass(rate: Int, hz: Double) = design(rate, hz, true)
        private fun design(rate: Int, hz: Double, high: Boolean) {
            val w = 2 * Math.PI * hz / rate
            val alpha = sin(w) / (2 * 0.7071)
            val c = cos(w)
            val a0 = 1 + alpha
            if (high) {
                b0 = (1 + c) / 2 / a0; b1 = -(1 + c) / a0; b2 = (1 + c) / 2 / a0
            } else {
                b0 = (1 - c) / 2 / a0; b1 = (1 - c) / a0; b2 = (1 - c) / 2 / a0
            }
            a1 = -2 * c / a0; a2 = (1 - alpha) / a0
        }
        fun run(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
        fun clear() { z1 = 0.0; z2 = 0.0 }
    }

    private val lp1 = Biquad(); private val lp2 = Biquad()
    private val hp = Biquad(); private val lpMid = Biquad()
    private var rate = 44100
    private var hop = 220
    private var count = 0
    private var eLow = 0.0; private var eMid = 0.0; private var eAll = 0.0

    private val lowHist = DoubleArray(3); private val midHist = DoubleArray(3); private var histN = 0
    private var f0 = 0.0; private var f1 = 0.0; private var t1 = 0L; private var m1 = 0.0
    private var mean = 0.0; private var variance = 0.0
    private var lastBeatUs = Long.MIN_VALUE / 2

    fun configure(sampleRate: Int) {
        rate = sampleRate
        hop = max(64, (sampleRate * 0.005).toInt())
        lp1.lowpass(rate, 110.0); lp2.lowpass(rate, 110.0)
        hp.highpass(rate, 250.0); lpMid.lowpass(rate, 2500.0)
        reset()
    }

    fun reset() {
        lp1.clear(); lp2.clear(); hp.clear(); lpMid.clear()
        count = 0; eLow = 0.0; eMid = 0.0; eAll = 0.0
        histN = 0; f0 = 0.0; f1 = 0.0; mean = 0.0; variance = 0.0
        lastBeatUs = Long.MIN_VALUE / 2
    }

    fun process(buf: ByteBuffer, channels: Int, float: Boolean, bufferTimeUs: Long, startFrame: Int) {
        val frames = buf.remaining() / (channels * (if (float) 4 else 2))
        var frame = 0
        while (frame < frames) {
            var sum = 0.0
            for (c in 0 until channels) {
                sum += if (float) buf.getFloat().toDouble() else buf.getShort() / 32768.0
            }
            val x = sum / channels
            val low = lp2.run(lp1.run(x))
            val mid = lpMid.run(hp.run(x))
            eLow += low * low; eMid += mid * mid; eAll += x * x
            if (++count >= hop) {
                val timeUs = bufferTimeUs + (startFrame + frame) * 1_000_000L / rate
                hopDone(timeUs)
                count = 0; eLow = 0.0; eMid = 0.0; eAll = 0.0
            }
            frame++
        }
    }

    private fun hopDone(timeUs: Long) {
        val low = ln(sqrt(eLow / hop) + 1e-5)
        val mid = ln(sqrt(eMid / hop) + 1e-5)
        val level = sqrt(eAll / hop)
        var lowFlux = 0.0
        var midFlux = 0.0
        if (histN >= 3) {
            lowFlux = max(0.0, low - (lowHist[0] + lowHist[1] + lowHist[2]) / 3)
            midFlux = max(0.0, mid - (midHist[0] + midHist[1] + midHist[2]) / 3)
        }
        lowHist[0] = lowHist[1]; lowHist[1] = lowHist[2]; lowHist[2] = low
        midHist[0] = midHist[1]; midHist[1] = midHist[2]; midHist[2] = mid
        if (histN < 3) histN++

        // Only bass-led jumps count, and silence counts for nothing.
        val flux = if (level > 0.008 && lowFlux > midFlux + 0.04) lowFlux else 0.0

        // The previous hop is the candidate; it is a hit if it was a peak against both neighbours.
        val std = sqrt(variance)
        val threshold = max(0.12, mean + 1.7 * std)
        if (f1 > threshold && f1 >= f0 && f1 > flux && t1 - lastBeatUs > 130_000) {
            lastBeatUs = t1
            val strength = (0.5 + 0.5 * (f1 / threshold - 1.0)).coerceIn(0.45, 1.0).toFloat()
            BeatTap.emit(Beat(t1, strength))
        }
        mean += (flux - mean) / 172.0
        variance += ((flux - mean) * (flux - mean) - variance) / 172.0
        f0 = f1; f1 = flux; t1 = timeUs
    }
}
