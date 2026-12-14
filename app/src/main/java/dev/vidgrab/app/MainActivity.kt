package dev.vidgrab.app

import android.content.Intent
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.vidgrab.app.ui.AppRoot
import dev.vidgrab.app.ui.AppVm
import dev.vidgrab.app.ui.Links
import dev.vidgrab.app.ui.VidgrabTheme
import dev.vidgrab.app.ui.configureWeb

class MainActivity : ComponentActivity() {
    private val vm: AppVm by viewModels()
    // One browser for the whole run, so switching tabs does not reload the page.
    private val web: WebView by lazy { WebView(this).also { configureWeb(it, vm) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { VidgrabTheme { AppRoot(vm, web) } }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i ?: return
        if (i.hasExtra("tab")) vm.tab = i.getIntExtra("tab", 0).coerceIn(0, 3)
        if (i.action == Intent.ACTION_SEND) {
            val url = Links.extract(i.getStringExtra(Intent.EXTRA_TEXT))
            if (url != null) vm.analyze(url) else vm.message = "No link found in what was shared"
            i.action = null
        }
    }

    override fun onDestroy() {
        if (isFinishing) web.destroy()
        super.onDestroy()
    }
}
