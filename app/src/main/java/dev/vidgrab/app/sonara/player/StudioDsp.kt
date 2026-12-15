package dev.vidgrab.app.sonara.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** Everything the studio sound can be set to. Plain numbers, so it is saved and tested without Android. */
data class StudioSettings(
    val eqOn: Boolean = false,
    /** Gain in dB for each of [StudioDsp.BANDS_HZ], -12 to +12. */
    val gains: List<Float> = List(StudioDsp.BANDS_HZ.size) { 0f },
    /** Level change before the equaliser, in dB, so a boosted curve can be pulled back down to avoid clipping. */
    val preampDb: Float = 0f,
    val reverbOn: Boolean = false,
    /** How much reverb is heard, 0 to 1. */
    val mix: Float = 0.25f,
    /** Room size, 0.5 (a booth) to 2 (a cathedral). */
    val size: Float = 1f,
    /** How long the tail takes to fade by 60 dB, in seconds. */
    val decay: Float = 1.8f,
    val preDelayMs: Float = 20f,
    /** How quickly the highs die away in the tail, 0 (bright) to 1 (dark). */
    val damping: Float = 0.4f,
    /** The reverb ignores everything below this, in Hz, which keeps the bass clean. */
    val lowCutHz: Float = 100f,
    /** 0 is mono, 1 is full stereo spread. */
    val width: Float = 1f,
)

/**
 * The studio equaliser and reverb on plain interleaved float samples, one or two channels.
 *
 * The equaliser is ten peaking filters (RBJ biquads) an octave apart. The reverb is the classic Freeverb layout of
 * eight parallel damped comb filters feeding four allpass filters per side, with a pre-delay in front, a low cut on
 * the tail and a stereo width control. Size, decay and damping change the filters' lengths and feedback live.
 */
class StudioDsp(private val rate: Int, private val channels: Int) {
    companion object {
        val BANDS_HZ = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
        private const val Q = 1.1
        private val COMBS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        private val ALLPASS = intArrayOf(556, 441, 341, 225)
        private const val SPREAD = 23
        private const val MAX_SIZE = 2f
        private const val MAX_PREDELAY_S = 0.25
    }

    private val nb = BANDS_HZ.size
    private val b0 = DoubleArray(nb); private val b1 = DoubleArray(nb); private val b2 = DoubleArray(nb)
    private val a1 = DoubleArray(nb); private val a2 = DoubleArray(nb)
    private val bandOn = BooleanArray(nb)
    private val z1 = DoubleArray(nb * 2); private val z2 = DoubleArray(nb * 2)
    private var anyBand = false
    private var preamp = 1f

    private val scale = rate / 44100.0
    private val sides = if (channels == 1) 1 else 2

    private class Comb(maxLen: Int) {
        val buf = FloatArray(maxLen); var idx = 0; var len = maxLen; var store = 0f; var feedback = 0.8f
    }

    private class AllPass(maxLen: Int) {
        val buf = FloatArray(maxLen); var idx = 0; var len = maxLen
    }

    private val combs = Array(sides) { side -> Array(COMBS.size) { Comb(((COMBS[it] + side * SPREAD) * scale * MAX_SIZE).toInt() + 2) } }
    private val allpasses = Array(sides) { side -> Array(ALLPASS.size) { AllPass(((ALLPASS[it] + side * SPREAD) * scale * MAX_SIZE).toInt() + 2) } }
    private val preBuf = FloatArray((rate * MAX_PREDELAY_S).toInt() + 2)
    private var preIdx = 0
    private var preLen = 1
    private val hpX = FloatArray(2); private val hpY = FloatArray(2)
    private var hpA = 0.99f
    private var damp = 0.4f
    private var wetOn = false
    private var dryGain = 1f
    private var wetGain = 0f
    private var w1 = 1f
    private var w2 = 0f

    fun reset() {
        z1.fill(0.0); z2.fill(0.0)
        for (side in combs) for (c in side) { c.buf.fill(0f); c.store = 0f; c.idx = 0 }
        for (side in allpasses) for (a in side) { a.buf.fill(0f); a.idx = 0 }
        preBuf.fill(0f); preIdx = 0
        hpX.fill(0f); hpY.fill(0f)
    }

    fun apply(s: StudioSettings) {
        // equaliser
        anyBand = false
        for (i in 0 until nb) {
            val g = if (s.eqOn) s.gains.getOrElse(i) { 0f }.coerceIn(-12f, 12f) else 0f
            val f = BANDS_HZ[i].toDouble()
            bandOn[i] = s.eqOn && abs(g) >= 0.05f && f < rate * 0.45
            if (!bandOn[i]) continue
            anyBand = true
            val a = 10.0.pow(g / 40.0)
            val w0 = 2 * PI * f / rate
            val alpha = sin(w0) / (2 * Q)
            val c = cos(w0)
            val a0 = 1 + alpha / a
            b0[i] = (1 + alpha * a) / a0
            b1[i] = -2 * c / a0
            b2[i] = (1 - alpha * a) / a0
            a1[i] = -2 * c / a0
            a2[i] = (1 - alpha / a) / a0
        }
        preamp = if (s.eqOn) 10f.pow(s.preampDb.coerceIn(-12f, 12f) / 20f) else 1f

        // reverb
        wetOn = s.reverbOn && s.mix > 0.001f
        val size = s.size.coerceIn(0.5f, MAX_SIZE)
        val rt = s.decay.coerceIn(0.2f, 10f)
        damp = (s.damping.coerceIn(0f, 1f) * 0.85f)
        for (side in 0 until sides) {
            for (k in COMBS.indices) {
                val c = combs[side][k]
                c.len = ((COMBS[k] + side * SPREAD) * scale * size).toInt().coerceIn(8, c.buf.size)
                if (c.idx >= c.len) c.idx = 0
                c.feedback = 10.0.pow(-3.0 * c.len / (rt * rate)).toFloat().coerceAtMost(0.985f)
            }
            for (k in ALLPASS.indices) {
                val a = allpasses[side][k]
                a.len = ((ALLPASS[k] + side * SPREAD) * scale * (0.6f + 0.4f * size)).toInt().coerceIn(8, a.buf.size)
                if (a.idx >= a.len) a.idx = 0
            }
        }
        preLen = (s.preDelayMs.coerceIn(0f, 200f) * rate / 1000f).toInt().coerceIn(1, preBuf.size - 1)
        if (preIdx >= preLen) preIdx = 0
        hpA = exp(-2.0 * PI * s.lowCutHz.coerceIn(20f, 800f) / rate).toFloat()
        val m = s.mix.coerceIn(0f, 1f)
        dryGain = 1f - m * 0.5f
        wetGain = m * 2.5f
        val width = s.width.coerceIn(0f, 1f)
        w1 = 0.5f + width / 2f
        w2 = 0.5f - width / 2f
    }

    /** Processes [frames] interleaved frames in place. */
    fun process(x: FloatArray, frames: Int) {
        val ch = channels
        if (anyBand || preamp != 1f) {
            for (f in 0 until frames) {
                for (c in 0 until ch) {
                    var v = x[f * ch + c].toDouble() * preamp
                    if (anyBand) {
                        for (i in 0 until nb) {
                            if (!bandOn[i]) continue
                            val zi = i * 2 + c
                            val y = b0[i] * v + z1[zi]
                            z1[zi] = b1[i] * v - a1[i] * y + z2[zi]
                            z2[zi] = b2[i] * v - a2[i] * y
                            v = y
                        }
                    }
                    x[f * ch + c] = v.toFloat()
                }
            }
        }
        if (wetOn) {
            for (f in 0 until frames) {
                val l = x[f * ch]
                val r = if (ch > 1) x[f * ch + 1] else l
                // pre-delay on the mono sum
                val delayed = preBuf[preIdx]
                preBuf[preIdx] = (l + r) * 0.5f
                if (++preIdx >= preLen) preIdx = 0
                val input = delayed * 0.03f
                var outL = 0f
                var outR = 0f
                for (side in 0 until sides) {
                    var acc = 0f
                    for (c in combs[side]) {
                        val o = c.buf[c.idx]
                        c.store = o * (1f - damp) + c.store * damp
                        c.buf[c.idx] = input + c.store * c.feedback
                        if (++c.idx >= c.len) c.idx = 0
                        acc += o
                    }
                    for (a in allpasses[side]) {
                        val bo = a.buf[a.idx]
                        val o = -acc + bo
                        a.buf[a.idx] = acc + bo * 0.5f
                        if (++a.idx >= a.len) a.idx = 0
                        acc = o
                    }
                    // low cut on the tail
                    val hp = hpA * (hpY[side] + acc - hpX[side])
                    hpX[side] = acc
                    hpY[side] = hp
                    if (side == 0) outL = hp else outR = hp
                }
                if (ch == 1) {
                    x[f] = (l * dryGain + outL * wetGain).coerceIn(-1f, 1f)
                } else {
                    val wl = outL * w1 + outR * w2
                    val wr = outR * w1 + outL * w2
                    x[f * ch] = (l * dryGain + wl * wetGain).coerceIn(-1f, 1f)
                    x[f * ch + 1] = (r * dryGain + wr * wetGain).coerceIn(-1f, 1f)
                }
            }
        } else if (anyBand || preamp != 1f) {
            for (i in 0 until frames * ch) x[i] = x[i].coerceIn(-1f, 1f)
        }
    }
}
