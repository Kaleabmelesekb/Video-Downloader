package dev.vidgrab.app.sonara.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import dev.vidgrab.app.sonara.data.Store
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A named equaliser curve, one gain in dB per band of [StudioDsp.BANDS_HZ]. */
class EqPreset(val name: String, val gains: List<Float>)

/** A named reverb room. */
class RoomPreset(val name: String, val apply: (StudioSettings) -> StudioSettings)

/** The studio sound: its saved settings, its presets, and the live state the screens watch. */
object Studio {
    private var store: Store? = null
    private val _state = MutableStateFlow(StudioSettings())
    val state: StateFlow<StudioSettings> = _state

    val eqPresets = listOf(
        EqPreset("Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Bass boost", listOf(6f, 5.5f, 4.5f, 2.5f, 0.5f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Bass cut", listOf(-6f, -5f, -3.5f, -1.5f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Treble boost", listOf(0f, 0f, 0f, 0f, 0f, 1f, 2.5f, 4f, 5.5f, 6f)),
        EqPreset("Vocal", listOf(-3f, -2.5f, -1f, 1f, 3f, 4f, 3.5f, 2f, 0f, -1f)),
        EqPreset("Rock", listOf(4.5f, 3.5f, 2f, -1f, -2.5f, -1f, 1.5f, 3.5f, 4.5f, 4.5f)),
        EqPreset("Pop", listOf(-1.5f, -0.5f, 1.5f, 3f, 3.5f, 2.5f, 0.5f, -1f, -1.5f, -1.5f)),
        EqPreset("Jazz", listOf(3f, 2.5f, 1.5f, 2f, -1.5f, -1.5f, 0f, 1f, 2f, 3f)),
        EqPreset("Classical", listOf(3.5f, 3f, 2.5f, 2f, -1f, -1f, 0f, 1.5f, 2.5f, 3f)),
        EqPreset("Electronic", listOf(5f, 4.5f, 2.5f, 0f, -2f, 1.5f, 0.5f, 2f, 4.5f, 5f)),
        EqPreset("Hip-hop", listOf(5.5f, 5f, 3.5f, 2.5f, -1f, -1f, 1f, -0.5f, 2f, 3f)),
        EqPreset("Acoustic", listOf(3.5f, 3f, 2.5f, 1.5f, 1f, 1f, 2f, 2.5f, 3f, 2f)),
        EqPreset("Loudness", listOf(5f, 4f, 1.5f, 0f, -1f, -0.5f, 0f, 1.5f, 3.5f, 4.5f)),
        EqPreset("Podcast", listOf(-6f, -5f, -3f, 0f, 2f, 4f, 4f, 2f, -1f, -3f)),
    )

    /** Rooms in the spirit of a studio reverb plugin: a small few, each one a believable space. */
    val rooms = listOf(
        RoomPreset("Small room") { it.copy(size = 0.7f, decay = 0.6f, preDelayMs = 4f, damping = 0.55f, lowCutHz = 120f, width = 0.8f, mix = 0.22f) },
        RoomPreset("Studio") { it.copy(size = 0.9f, decay = 1.0f, preDelayMs = 8f, damping = 0.45f, lowCutHz = 100f, width = 1f, mix = 0.2f) },
        RoomPreset("Vocal plate") { it.copy(size = 1f, decay = 1.6f, preDelayMs = 18f, damping = 0.3f, lowCutHz = 180f, width = 1f, mix = 0.25f) },
        RoomPreset("Bright hall") { it.copy(size = 1.3f, decay = 2.4f, preDelayMs = 25f, damping = 0.25f, lowCutHz = 140f, width = 1f, mix = 0.28f) },
        RoomPreset("Warm hall") { it.copy(size = 1.4f, decay = 2.8f, preDelayMs = 30f, damping = 0.6f, lowCutHz = 90f, width = 1f, mix = 0.28f) },
        RoomPreset("Concert hall") { it.copy(size = 1.7f, decay = 3.8f, preDelayMs = 40f, damping = 0.5f, lowCutHz = 80f, width = 1f, mix = 0.3f) },
        RoomPreset("Cathedral") { it.copy(size = 2f, decay = 7f, preDelayMs = 55f, damping = 0.65f, lowCutHz = 70f, width = 1f, mix = 0.35f) },
    )

    fun init(s: Store) {
        store = s
        val raw = s.getString("studio_v1", "")
        if (raw.isBlank()) return
        try {
            val p = raw.split(',')
            val d = StudioSettings()
            _state.value = StudioSettings(
                eqOn = p[0] == "1",
                preampDb = p[1].toFloat(),
                reverbOn = p[2] == "1",
                mix = p[3].toFloat(), size = p[4].toFloat(), decay = p[5].toFloat(), preDelayMs = p[6].toFloat(),
                damping = p[7].toFloat(), lowCutHz = p[8].toFloat(), width = p[9].toFloat(),
                gains = List(d.gains.size) { i -> p.getOrNull(10 + i)?.toFloatOrNull() ?: 0f },
            )
        } catch (_: Throwable) {
        }
    }

    fun update(change: (StudioSettings) -> StudioSettings) {
        val n = change(_state.value)
        _state.value = n
        val line = buildList {
            add(if (n.eqOn) "1" else "0"); add(n.preampDb); add(if (n.reverbOn) "1" else "0")
            add(n.mix); add(n.size); add(n.decay); add(n.preDelayMs); add(n.damping); add(n.lowCutHz); add(n.width)
            addAll(n.gains)
        }.joinToString(",")
        store?.putString("studio_v1", line)
    }

    fun setBand(i: Int, db: Float) = update { s ->
        s.copy(eqOn = true, gains = s.gains.mapIndexed { k, g -> if (k == i) db.coerceIn(-12f, 12f) else g })
    }

    fun resetEq() = update { it.copy(gains = List(it.gains.size) { 0f }, preampDb = 0f) }

    fun pickEq(p: EqPreset) = update { it.copy(eqOn = true, gains = p.gains) }

    fun pickRoom(r: RoomPreset) = update { r.apply(it).copy(reverbOn = true) }

    /** Which preset the current gains equal, or -1. */
    fun eqPresetIndex(s: StudioSettings): Int = eqPresets.indexOfFirst { p -> p.gains.indices.all { kotlin.math.abs(p.gains[it] - s.gains[it]) < 0.01f } }
}

/**
 * Puts [Studio]'s equaliser and reverb into the player's audio path, so they work for songs and videos alike,
 * on speakers, headphones and Bluetooth. It always runs (switched off it just passes sound through) so turning it on
 * never restarts playback. It handles 16-bit and float stereo or mono; anything else goes by untouched.
 */
@UnstableApi
class StudioProcessor : BaseAudioProcessor() {
    private var dsp: StudioDsp? = null
    private var applied: StudioSettings? = null
    private var float = false
    private var channels = 2
    private var scratch = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) || inputAudioFormat.channelCount !in 1..2 || inputAudioFormat.sampleRate < 8000) {
            dsp = null
            return AudioProcessor.AudioFormat.NOT_SET
        }
        float = enc == C.ENCODING_PCM_FLOAT
        channels = inputAudioFormat.channelCount
        dsp = StudioDsp(inputAudioFormat.sampleRate, channels)
        applied = null
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val d = dsp
        if (d == null) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val now = Studio.state.value
        if (now !== applied) {
            d.apply(now)
            applied = now
        }
        val bytes = if (float) 4 else 2
        val samples = size / bytes
        val frames = samples / channels
        if (scratch.size < samples) scratch = FloatArray(samples)
        inputBuffer.order(ByteOrder.nativeOrder())
        out.order(ByteOrder.nativeOrder())
        if (float) {
            for (i in 0 until samples) scratch[i] = inputBuffer.float
        } else {
            for (i in 0 until samples) scratch[i] = inputBuffer.short / 32768f
        }
        d.process(scratch, frames)
        if (float) {
            for (i in 0 until samples) out.putFloat(scratch[i])
        } else {
            for (i in 0 until samples) out.putShort((scratch[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        }
        // a half frame left over (never expected) is passed through as it came
        while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        out.flip()
    }
}
