package dev.vidgrab.app

import android.app.Application
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.Feed
import dev.vidgrab.app.data.History
import dev.vidgrab.app.data.Saved
import dev.vidgrab.app.data.Prefs
import dev.vidgrab.app.engine.Engine

class VidgrabApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Downloads.init(this)
        History.init(this)
        Feed.init(this)
        Saved.init(this)
        dev.vidgrab.app.data.Likes.init(this)
        dev.vidgrab.app.data.Subs.init(this)
        Engine.init(this)
    }
}
