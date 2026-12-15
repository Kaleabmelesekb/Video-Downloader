package dev.vidgrab.app.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** YouTube's own player, for a preview when the video itself cannot be streamed. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YoutubeEmbed(videoId: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val web = remember(videoId) {
        WebView(ctx).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = !request.url.toString().contains("/embed/")
            }
            loadUrl(
                "https://www.youtube.com/embed/$videoId?autoplay=1&playsinline=1&rel=0&fs=0&modestbranding=1",
                mapOf("Referer" to "https://www.youtube.com/"),
            )
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, web) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) web.onPause()
            if (e == Lifecycle.Event.ON_RESUME) web.onResume()
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o); web.destroy() }
    }
    AndroidView(factory = { web }, modifier = modifier.background(Color.Black))
}
