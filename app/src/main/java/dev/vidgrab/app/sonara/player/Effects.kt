package dev.vidgrab.app.sonara.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import dev.vidgrab.app.sonara.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class EqState(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val minLevel: Int = -1500,
    val maxLevel: Int = 1500,
    val freqsHz: List<Int> = emptyList(),
    val levels: List<Int> = emptyList(),
    val presets: List<String> = emptyList(),
    val preset: Int = -1,
    val bass: Int = 0,
    val bassSupported: Boolean = false,
    val virt: Int = 0,
    val virtSupported: Boolean = false,
    val loudness: Int = 0,
    val reverb: Int = 0,
    val reverbSupported: Boolean = false,
)

/** The equalizer, bass boost, virtualizer and loudness gain on the player's audio session. */
class Effects(private val store: Store) {
    private var eq: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private var reverbFx: android.media.audiofx.PresetReverb? = null
    private var reverb = store.getInt("eq_reverb", 0)

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state

    private var enabled = store.getBool("eq_on", false)
    private var bass = store.getInt("eq_bass", 0)
    private var virt = store.getInt("eq_virt", 0)
    private var loudness = store.getInt("eq_loud", 0)
    private var preset = store.getInt("eq_preset", -1)
    private var savedLevels = store.getIntList("eq_levels")

    fun attach(session: Int) {
        release()
        if (session <= 0) return
        try {
            val e = Equalizer(0, session)
            eq = e
            val bands = e.numberOfBands.toInt()
            val range = e.bandLevelRange
            val freqs = (0 until bands).map { e.getCenterFreq(it.toShort()) / 1000 }
            val levels = if (savedLevels.size == bands) savedLevels
            else (0 until bands).map { e.getBandLevel(it.toShort()).toInt() }
            val presets = (0 until e.numberOfPresets.toInt()).map { e.getPresetName(it.toShort()) }
            _state.value = _state.value.copy(
                available = true,
                minLevel = range[0].toInt(),
                maxLevel = range[1].toInt(),
                freqsHz = freqs,
                levels = levels,
                presets = presets,
            )
        } catch (_: Throwable) {
            eq = null
            _state.value = EqState()
        }
        try {
            bassBoost = BassBoost(0, session)
        } catch (_: Throwable) {
            bassBoost = null
        }
        try {
            virtualizer = Virtualizer(0, session)
        } catch (_: Throwable) {
            virtualizer = null
        }
        try {
            loud = LoudnessEnhancer(session)
        } catch (_: Throwable) {
            loud = null
        }
        try {
            reverbFx = android.media.audiofx.PresetReverb(0, session)
        } catch (_: Throwable) {
            reverbFx = null
        }
        _state.value = _state.value.copy(
            reverb = reverb,
            reverbSupported = reverbFx != null,
            enabled = enabled,
            preset = preset,
            bass = bass,
            bassSupported = bassBoost?.strengthSupported == true,
            virt = virt,
            virtSupported = virtualizer?.strengthSupported == true,
            loudness = loudness,
        )
        applyAll()
    }

    private fun applyAll() {
        val s = _state.value
        try {
            eq?.let { e ->
                s.levels.forEachIndexed { i, l -> e.setBandLevel(i.toShort(), l.toShort()) }
                e.setEnabled(enabled)
            }
        } catch (_: Throwable) {
        }
        try {
            bassBoost?.let {
                if (it.strengthSupported) it.setStrength(bass.toShort())
                it.setEnabled(enabled && bass > 0)
            }
        } catch (_: Throwable) {
        }
        try {
            virtualizer?.let {
                if (it.strengthSupported) it.setStrength(virt.toShort())
                it.setEnabled(enabled && virt > 0)
            }
        } catch (_: Throwable) {
        }
        try {
            reverbFx?.let {
                it.setPreset(reverb.toShort())
                it.setEnabled(enabled && reverb > 0)
            }
        } catch (_: Throwable) {
        }
        try {
            loud?.let {
                it.setTargetGain(loudness)
                it.setEnabled(enabled && loudness > 0)
            }
        } catch (_: Throwable) {
        }
    }

    fun setEnabled(on: Boolean) {
        enabled = on
        store.putBool("eq_on", on)
        _state.value = _state.value.copy(enabled = on)
        applyAll()
    }

    fun setBand(index: Int, level: Int) {
        val s = _state.value
        if (index !in s.levels.indices) return
        val l = s.levels.toMutableList()
        l[index] = level.coerceIn(s.minLevel, s.maxLevel)
        preset = -1
        store.putInt("eq_preset", -1)
        store.putIntList("eq_levels", l)
        savedLevels = l
        _state.value = s.copy(levels = l, preset = -1)
        try {
            eq?.setBandLevel(index.toShort(), l[index].toShort())
        } catch (_: Throwable) {
        }
    }

    fun usePreset(index: Int) {
        val e = eq ?: return
        try {
            e.usePreset(index.toShort())
            val levels = (0 until e.numberOfBands.toInt()).map { e.getBandLevel(it.toShort()).toInt() }
            preset = index
            store.putInt("eq_preset", index)
            store.putIntList("eq_levels", levels)
            savedLevels = levels
            _state.value = _state.value.copy(levels = levels, preset = index)
            if (!enabled) setEnabled(true)
        } catch (_: Throwable) {
        }
    }

    fun setBass(v: Int) {
        bass = v.coerceIn(0, 1000)
        store.putInt("eq_bass", bass)
        _state.value = _state.value.copy(bass = bass)
        applyAll()
    }

    fun setVirtualizer(v: Int) {
        virt = v.coerceIn(0, 1000)
        store.putInt("eq_virt", virt)
        _state.value = _state.value.copy(virt = virt)
        applyAll()
    }

    fun setReverb(preset: Int) {
        reverb = preset.coerceIn(0, 6)
        store.putInt("eq_reverb", reverb)
        _state.value = _state.value.copy(reverb = reverb)
        applyAll()
    }

    fun setLoudness(mB: Int) {
        loudness = mB.coerceIn(0, 1500)
        store.putInt("eq_loud", loudness)
        _state.value = _state.value.copy(loudness = loudness)
        applyAll()
    }

    fun reset() {
        val s = _state.value
        val flat = s.levels.map { 0 }
        preset = -1
        bass = 0
        virt = 0
        loudness = 0
        store.putInt("eq_preset", -1)
        store.putIntList("eq_levels", flat)
        savedLevels = flat
        store.putInt("eq_bass", 0)
        store.putInt("eq_virt", 0)
        store.putInt("eq_loud", 0)
        reverb = 0
        store.putInt("eq_reverb", 0)
        _state.value = s.copy(levels = flat, preset = -1, bass = 0, virt = 0, loudness = 0, reverb = 0)
        applyAll()
    }

    fun release() {
        try {
            eq?.release()
            bassBoost?.release()
            virtualizer?.release()
            loud?.release()
            reverbFx?.release()
        } catch (_: Throwable) {
        }
        eq = null
        bassBoost = null
        virtualizer = null
        loud = null
        reverbFx = null
    }
}
