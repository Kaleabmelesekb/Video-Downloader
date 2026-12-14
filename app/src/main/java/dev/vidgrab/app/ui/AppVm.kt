package dev.vidgrab.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.MediaInfo
import dev.vidgrab.app.engine.Engine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface AnalyzeState {
    data object Idle : AnalyzeState
    data class Loading(val url: String) : AnalyzeState
    data class Ready(val info: MediaInfo) : AnalyzeState
    data class Error(val url: String, val message: String) : AnalyzeState
}

class AppVm : ViewModel() {
    var tab by mutableIntStateOf(0)
    var analyze by mutableStateOf<AnalyzeState>(AnalyzeState.Idle)
        private set
    /** An address the browser tab should open next. */
    var browserUrl by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    // What the browser is showing now.
    var pageUrl by mutableStateOf("")
    var pageTitle by mutableStateOf("")
    var pageProgress by mutableIntStateOf(100)

    private var job: Job? = null

    fun analyze(raw: String) {
        val url = Links.normalise(raw)
        job?.cancel()
        analyze = AnalyzeState.Loading(url)
        job = viewModelScope.launch {
            try {
                analyze = AnalyzeState.Ready(Engine.analyze(url))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                analyze = AnalyzeState.Error(url, t.message ?: "Something went wrong.")
            }
        }
    }

    fun dismissAnalyze() {
        job?.cancel()
        analyze = AnalyzeState.Idle
    }

    fun download(info: MediaInfo, choice: Choice) {
        Downloads.enqueue(info.url, info.title, info.thumbnail, info.site, choice)
        message = "Added to downloads"
        dismissAnalyze()
    }

    fun downloadEntries(info: MediaInfo, entries: List<Entry>, choice: Choice) {
        if (entries.isEmpty()) return
        Downloads.enqueueAll(entries, info.site, choice)
        message = "${entries.size} added to downloads"
        dismissAnalyze()
    }

    fun openInBrowser(url: String) {
        browserUrl = Links.normalise(url)
        tab = 1
    }
}
