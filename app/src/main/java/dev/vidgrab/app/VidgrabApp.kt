package dev.vidgrab.app

import android.app.Application
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.Prefs
import dev.vidgrab.app.engine.Engine

class VidgrabApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Downloads.init(this)
        Engine.init(this)
    }
}
