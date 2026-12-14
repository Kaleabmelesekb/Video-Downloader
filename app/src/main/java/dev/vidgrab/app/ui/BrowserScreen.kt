package dev.vidgrab.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** Sets a WebView up as the in-app browser and reports what it is showing to [vm]. */
@SuppressLint("SetJavaScriptEnabled")
fun configureWeb(web: WebView, vm: AppVm) {
    web.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = true
        setSupportMultipleWindows(false)
        mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        builtInZoomControls = true
        displayZoomControls = false
        useWideViewPort = true
        loadWithOverviewMode = true
    }
    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
    web.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val scheme = request.url.scheme?.lowercase()
            return !(scheme == "http" || scheme == "https") // keep app links (intent://, market://) from leaving the browser
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            vm.pageUrl = url.orEmpty()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            vm.pageUrl = url.orEmpty()
        }

        override fun onPageFinished(view: WebView, url: String?) {
            vm.pageUrl = url.orEmpty()
            vm.pageTitle = view.title.orEmpty()
        }
    }
    web.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            vm.pageProgress = newProgress
        }
    }
    // A direct link to a media file is sent to the downloader instead.
    web.setDownloadListener { url, _, _, _, _ -> vm.analyze(url) }
}

@Composable
fun BrowserScreen(vm: AppVm, web: WebView) {
    val focus = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf("") }

    LaunchedEffect(vm.browserUrl) {
        vm.browserUrl?.let {
            web.loadUrl(it)
            vm.browserUrl = null
        }
    }
    LaunchedEffect(Unit) {
        if (web.url == null && vm.browserUrl == null) web.loadUrl("https://m.youtube.com")
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (web.canGoBack()) web.goBack() else vm.tab = 0 }) { Icon(Icons.Rounded.ArrowBack, "Back") }
            OutlinedTextField(
                value = if (editing) field else vm.pageUrl,
                onValueChange = { field = it },
                modifier = Modifier.weight(1f).onFocusChanged {
                    if (it.isFocused && !editing) { editing = true; field = vm.pageUrl } else if (!it.isFocused) editing = false
                },
                singleLine = true,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    val t = field.trim()
                    if (t.isNotEmpty()) web.loadUrl(if (Links.looksLikeUrl(t)) Links.normalise(t) else Links.searchUrl(t))
                    focus.clearFocus()
                }),
            )
            IconButton(onClick = { if (vm.pageProgress < 100) web.stopLoading() else web.reload() }) {
                Icon(if (vm.pageProgress < 100) Icons.Rounded.Close else Icons.Rounded.Refresh, "Reload")
            }
        }
        if (vm.pageProgress < 100) LinearProgressIndicator(progress = { vm.pageProgress / 100f }, modifier = Modifier.fillMaxWidth())
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = {
                    (web.parent as? ViewGroup)?.removeView(web)
                    web
                },
                modifier = Modifier.fillMaxSize(),
            )
            ExtendedFloatingActionButton(
                onClick = { if (vm.pageUrl.isNotBlank()) vm.analyze(vm.pageUrl) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Rounded.Download, null, Modifier.size(22.dp)) },
                text = { Text("Download") },
            )
        }
    }
}
