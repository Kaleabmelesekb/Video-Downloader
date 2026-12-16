package dev.vidgrab.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class IntPref(private val sp: SharedPreferences, private val key: String, def: Int) {
    private var st by mutableIntStateOf(sp.getInt(key, def))
    var v: Int
        get() = st
        set(x) { st = x; sp.edit().putInt(key, x).apply() }
}

class BoolPref(private val sp: SharedPreferences, private val key: String, def: Boolean) {
    private var st by mutableStateOf(sp.getBoolean(key, def))
    var v: Boolean
        get() = st
        set(x) { st = x; sp.edit().putBoolean(key, x).apply() }
}

class StringPref(private val sp: SharedPreferences, private val key: String, def: String) {
    private var st by mutableStateOf(sp.getString(key, def) ?: def)
    var v: String
        get() = st
        set(x) { st = x; sp.edit().putString(key, x).apply() }
}

/** The settings. Each one is remembered and read by the screens as live state. */
object Prefs {
    private lateinit var sp: SharedPreferences
    lateinit var defaultHeight: IntPref      // 0 = best, otherwise 144..2160
    lateinit var defaultAudio: StringPref    // mp3, m4a, opus, best
    lateinit var maxParallel: IntPref        // 1..3
    lateinit var wifiOnly: BoolPref
    lateinit var embedSubs: BoolPref
    lateinit var watchClipboard: BoolPref
    lateinit var lastEngineUpdate: LongPrefHolder
    lateinit var homeVisited: BoolPref
    lateinit var fastDownloads: BoolPref
    /** 0 follow the phone, 1 light, 2 dark. */
    lateinit var theme: IntPref
    /** SHA-256 of the PIN that opens the Private tab; empty until one is set. */
    lateinit var privatePin: StringPref
    /** The folder the person allowed for reading WhatsApp statuses (a content address), or empty. */
    lateinit var waTree: StringPref

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("vidgrab", Context.MODE_PRIVATE)
        defaultHeight = IntPref(sp, "def_height", 0)
        defaultAudio = StringPref(sp, "def_audio", "mp3")
        maxParallel = IntPref(sp, "parallel", 2)
        wifiOnly = BoolPref(sp, "wifi_only", false)
        embedSubs = BoolPref(sp, "embed_subs", false)
        watchClipboard = BoolPref(sp, "clipboard", true)
        lastEngineUpdate = LongPrefHolder(sp, "engine_update")
        homeVisited = BoolPref(sp, "home_visited", false)
        fastDownloads = BoolPref(sp, "fast", true)
        theme = IntPref(sp, "theme", 0)
        privatePin = StringPref(sp, "private_pin", "")
        waTree = StringPref(sp, "wa_tree", "")
    }
}

class LongPrefHolder(private val sp: SharedPreferences, private val key: String) {
    var v: Long
        get() = sp.getLong(key, 0L)
        set(x) { sp.edit().putLong(key, x).apply() }
}
