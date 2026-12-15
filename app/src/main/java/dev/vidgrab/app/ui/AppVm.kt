package dev.vidgrab.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vidgrab.app.data.Category
import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.Feed
import dev.vidgrab.app.data.History
import dev.vidgrab.app.data.MediaInfo
import dev.vidgrab.app.data.Status
import dev.vidgrab.app.engine.Engine
import dev.vidgrab.app.engine.Parse
import dev.vidgrab.app.engine.Reco
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

sealed interface AnalyzeState {
    data object Idle : AnalyzeState
    data class Loading(val url: String) : AnalyzeState
    /** [note] is set when the engine could not read the link but a download can still be tried. */
    data class Ready(val info: MediaInfo, val note: String? = null) : AnalyzeState
    data class Error(val url: String, val message: String) : AnalyzeState
}

/** One list on the Home page. */
data class FeedState(val items: List<Entry> = emptyList(), val loading: Boolean = false, val error: String? = null)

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

    // The Home page.
    var feedKey by mutableStateOf("foryou")
    val feeds = mutableStateMapOf<String, FeedState>()
    var searchQuery by mutableStateOf<String?>(null)
        private set
    var searchState by mutableStateOf(FeedState())
        private set

    private var job: Job? = null
    private var searchJob: Job? = null

    // ---- Reading a link --------------------------------------------------------------------------------------

    /**
     * Opens the download sheet for [raw]. For a single video it opens at once with the usual qualities (and with
     * [hint]'s title and picture if known) while the engine reads the real details in the background, so nobody
     * waits to start a download.
     */
    fun analyze(raw: String, hint: Entry? = null) {
        val url = Links.normalise(raw)
        job?.cancel()
        Engine.cachedInfo(url)?.let { analyze = AnalyzeState.Ready(it); return }
        analyze = if (Parse.looksLikePlaylist(url)) AnalyzeState.Loading(url) else AnalyzeState.Ready(stub(url, hint))
        job = viewModelScope.launch {
            try {
                val info = Engine.analyze(url)
                val cur = analyze
                val stillHere = (cur is AnalyzeState.Ready && cur.info.url == url) || (cur is AnalyzeState.Loading && cur.url == url)
                if (stillHere) analyze = AnalyzeState.Ready(info)
                Downloads.updateMeta(url, Links.host(url), info.title, info.thumbnail)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = t.message ?: "Something went wrong."
                val cur = analyze
                analyze = when {
                    cur is AnalyzeState.Ready && cur.info.url == url -> AnalyzeState.Ready(cur.info, msg)
                    cur is AnalyzeState.Loading && cur.url == url -> AnalyzeState.Error(url, msg)
                    else -> cur
                }
            }
        }
    }

    private fun stub(url: String, hint: Entry?): MediaInfo {
        val yt = Parse.youtubeId(url)
        return MediaInfo(
            url = url, title = hint?.title?.ifBlank { null } ?: Links.host(url),
            thumbnail = hint?.thumbnail ?: yt?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" },
            durationSec = hint?.durationSec ?: 0, uploader = hint?.uploader.orEmpty(), site = "",
            heights = emptyList(), sizeByHeight = emptyMap(), audioSize = 0, entries = emptyList(), exact = false,
        )
    }

    fun dismissAnalyze() {
        job?.cancel()
        analyze = AnalyzeState.Idle
    }

    fun download(info: MediaInfo, choice: Choice) {
        Downloads.enqueue(info.url, info.title, info.thumbnail, info.site, choice)
        History.record("download", title = info.title, uploader = info.uploader)
        message = "Added to downloads"
        val stubTitle = Links.host(info.url)
        dismissAnalyze()
        if (!info.exact && info.title == stubTitle) {
            // The title is still a guess: fill in the real one when the link has been read.
            viewModelScope.launch {
                try {
                    val real = Engine.analyze(info.url)
                    Downloads.updateMeta(info.url, stubTitle, real.title, real.thumbnail)
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun downloadEntries(info: MediaInfo, entries: List<Entry>, choice: Choice) {
        if (entries.isEmpty()) return
        Downloads.enqueueAll(entries, info.site, choice)
        History.record("download", title = entries.first().title, uploader = info.uploader)
        message = "${entries.size} added to downloads"
        dismissAnalyze()
    }

    fun openInBrowser(url: String) {
        browserUrl = Links.normalise(url)
        tab = 1
    }

    // ---- Home page ---------------------------------------------------------------------------------------------

    /** A card was tapped: remember it as an interest, and open the download sheet. */
    fun openEntry(e: Entry) {
        History.record("open", title = e.title, uploader = e.uploader)
        analyze(e.url, e)
    }

    fun search(q: String) {
        val query = q.trim()
        if (query.isEmpty()) return
        History.record("search", query = query)
        searchQuery = query
        searchState = FeedState(loading = true)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            searchState = try {
                FeedState(items = Engine.search(query, 24))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                FeedState(error = t.message ?: "The search failed.")
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchQuery = null
    }

    private fun categoryFor(key: String): Category? = Feed.categories.firstOrNull { it.key == key }

    /** Makes sure the list for [key] is on screen: the saved one at once, then a fresh one if it is old. */
    fun loadFeed(key: String, force: Boolean = false) {
        val ttl = if (key == "foryou") 60 * 60_000L else 3 * 3600_000L
        var at = 0L
        if (feeds[key] == null || feeds[key]!!.items.isEmpty()) {
            Feed.cached(key)?.let { c ->
                feeds[key] = FeedState(items = c.items)
                at = c.at
            }
        } else at = System.currentTimeMillis()
        val fresh = at > 0 && System.currentTimeMillis() - at < ttl
        if (fresh && !force) return
        if (feeds[key]?.loading == true) return
        feeds[key] = (feeds[key] ?: FeedState()).copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val queries = if (key == "foryou") {
                    Reco.queries(History.events()).ifEmpty { Feed.trending.queries }
                } else categoryFor(key)?.queries.orEmpty()
                val per = if (key == "foryou") 8 else 12
                val lists = queries.map { q -> async { try { Engine.search(q, per) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() } } }.awaitAll()
                val have = Downloads.tasks.value.filter { it.status == Status.Done }.map { it.url }.toSet()
                val items = Reco.mix(lists, exclude = if (key == "foryou") have else emptySet())
                if (items.isNotEmpty()) {
                    Feed.store(key, items)
                    feeds[key] = FeedState(items = items)
                } else {
                    feeds[key] = (feeds[key] ?: FeedState()).copy(loading = false, error = "Couldn't load suggestions. Check your connection.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                feeds[key] = (feeds[key] ?: FeedState()).copy(loading = false, error = t.message)
            }
        }
    }
}
