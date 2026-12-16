package dev.vidgrab.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vidgrab.app.data.Category
import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.Downloads
import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.data.Kind
import dev.vidgrab.app.data.Prefs
import dev.vidgrab.app.data.Task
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

    // The search page, the Me page's sub-pages, and what the typed words could be completed to.
    var searchOpen by mutableStateOf(false)
    var meSub by mutableStateOf<String?>(null)
    var suggestions by mutableStateOf<List<String>>(emptyList())
        private set
    private var suggestJob: Job? = null

    /** Called as the person types; asks YouTube for completions after a short pause. */
    fun onQuery(q: String) {
        suggestJob?.cancel()
        if (q.isBlank() || Links.looksLikeUrl(q)) { suggestions = emptyList(); return }
        suggestJob = viewModelScope.launch {
            kotlinx.coroutines.delay(180)
            suggestions = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.vidgrab.app.engine.Innertube.suggest(q.trim()) }.take(10)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    private var job: Job? = null
    private var searchJob: Job? = null

    // ---- Reading a link --------------------------------------------------------------------------------------

    /**
     * Opens the download sheet for [raw]. For a single video it opens at once with the usual qualities (and with
     * [hint]'s title and picture if known) while the engine reads the real details in the background, so nobody
     * waits to start a download.
     */
    /** True when the sheet should start on the Music choices (the MP3 button). */
    var startAudio by mutableStateOf(false)
        private set

    fun analyze(raw: String, hint: Entry? = null, audio: Boolean = false) {
        val url = Links.normalise(raw)
        startAudio = audio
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
        Downloads.enqueue(info.url, info.title, info.thumbnail, info.site, choice, info.durationSec, Downloads.qualityFor(choice, info.heights.firstOrNull() ?: 0))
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
        History.record("open", title = e.title, uploader = e.uploader, url = e.url, thumb = e.thumbnail.orEmpty())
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
                FeedState(items = Engine.search(query, 24).distinctBy { it.url })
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
                val events = History.events()
                val cat = categoryFor(key)
                val personal = key == "foryou" && Reco.queries(events).isNotEmpty()
                val queries = when {
                    // What the person likes, plus a few things they have not seen, so the page is never one artist.
                    key == "foryou" -> Reco.queries(events, 3) + Feed.trending.queries.shuffled().take(if (personal) 3 else 5)
                    else -> cat?.queries.orEmpty()
                }
                val params = if (key == "foryou") (if (personal) null else Feed.trending.params) else cat?.params
                val per = if (key == "foryou") 10 else 14
                val lists = queries.map { q -> async { try { Engine.search(q, per, params) } catch (e: CancellationException) { throw e } catch (_: Throwable) { emptyList() } } }.awaitAll()
                val have = Downloads.tasks.value.filter { it.status == Status.Done }.map { it.url }.toSet()
                val mixed = Reco.mix(lists, exclude = if (key == "foryou") have else emptySet())
                val items = Reco.diversify(if (personal) Reco.rank(mixed, null, events) else mixed, if (key == "foryou") 2 else 3)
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

    // ---- Watching a video before downloading it, and what to watch next -------------------------------------------

    /** The videos opened one after another; the last is on screen. Going back pops it. */
    val detailStack = mutableStateListOf<Entry>()
    val detail: Entry? get() = detailStack.lastOrNull()
    /** What to play for each opened video; absent while still being found. */
    val streams = mutableStateMapOf<String, StreamState>()
    val related = mutableStateMapOf<String, FeedState>()
    /** True while the full audio player is showing. */
    var audioOpen by mutableStateOf(false)

    fun openDetail(e: Entry) {
        History.record("open", title = e.title, uploader = e.uploader, url = e.url, thumb = e.thumbnail.orEmpty())
        detailStack.add(e)
        // The link is read once, and both the preview and the download use that reading.
        viewModelScope.launch {
            try {
                val info = Engine.analyze(e.url)
                val spec = Engine.previewStream(e.url)
                streams[e.url] = if (spec != null) StreamState(spec = spec) else StreamState(error = "A preview isn't available for this one.")
                Downloads.updateMeta(e.url, Links.host(e.url), info.title, info.thumbnail)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                streams[e.url] = StreamState(error = t.message ?: "A preview isn't available for this one.")
            }
        }
        if (related[e.url] == null) {
            related[e.url] = FeedState(loading = true)
            viewModelScope.launch {
                val events = History.events()
                val tags = try {
                    Engine.analyze(e.url)
                    Engine.rawJson(e.url)?.let { Parse.tags(it) }.orEmpty()
                } catch (c: CancellationException) { throw c } catch (_: Throwable) { emptyList() }
                val lists = Reco.relatedQueries(e, events, tags).map { q ->
                    async { try { Engine.search(q, 14) } catch (c: CancellationException) { throw c } catch (_: Throwable) { emptyList() } }
                }.awaitAll()
                val items = Reco.diversify(Reco.rank(Reco.mix(lists, exclude = setOf(e.url)), e, events), 2).take(30)
                related[e.url] = if (items.isEmpty()) FeedState(error = "No suggestions right now.") else FeedState(items = items)
            }
        }
    }

    private val preparing = HashSet<String>()

    /** Gets the address to play for [e] ready without opening a page for it (used by Shorts, a video ahead). */
    fun prepareStream(e: Entry) {
        if (streams[e.url] != null || !preparing.add(e.url)) return
        viewModelScope.launch {
            try {
                Engine.analyze(e.url)
                val spec = Engine.previewStream(e.url)
                streams[e.url] = if (spec != null) StreamState(spec = spec) else StreamState(error = "A preview isn't available for this one.")
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                streams[e.url] = StreamState(error = t.message ?: "A preview isn't available for this one.")
            } finally {
                preparing.remove(e.url)
            }
        }
    }

    /** The preview was refused while playing: ask other YouTube clients for another address. */
    fun retryPreview(e: Entry) {
        streams.remove(e.url)
        viewModelScope.launch {
            val spec = try { Engine.previewStream(e.url, skipFirst = true) } catch (c: CancellationException) { throw c } catch (_: Throwable) { null }
            streams[e.url] = if (spec != null) StreamState(spec = spec, retried = true) else StreamState(error = "The site refuses to stream this one. Download works.", retried = true)
        }
    }

    fun closeDetail() {
        if (detailStack.isNotEmpty()) detailStack.removeAt(detailStack.lastIndex)
    }


    // ---- Comments, likes, following, Shorts -----------------------------------------------------------------------

    val comments = mutableStateMapOf<String, CommentsState>()

    fun loadComments(e: Entry) {
        val id = Parse.youtubeId(e.url) ?: return
        if (comments[e.url] != null) return
        comments[e.url] = CommentsState(loading = true)
        viewModelScope.launch {
            comments[e.url] = try {
                val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.vidgrab.app.engine.Innertube.comments(id) }
                if (list.isEmpty()) CommentsState(error = "No comments to show.") else CommentsState(items = list)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                CommentsState(error = "Couldn't load comments.")
            }
        }
    }

    /** Replies, by the code that asks for them. */
    val replies = mutableStateMapOf<String, CommentsState>()

    fun loadReplies(c: dev.vidgrab.app.data.Comment) {
        val t = c.replyToken ?: return
        if (replies[t] != null) return
        replies[t] = CommentsState(loading = true)
        viewModelScope.launch {
            replies[t] = try {
                val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.vidgrab.app.engine.Innertube.replies(t) }
                if (list.isEmpty()) CommentsState(error = "No replies to show.") else CommentsState(items = list)
            } catch (x: CancellationException) {
                throw x
            } catch (_: Throwable) {
                CommentsState(error = "Couldn't load replies.")
            }
        }
    }

    fun like(e: Entry) {
        val now = dev.vidgrab.app.data.Likes.toggle(e.url)
        if (now) History.record("like", title = e.title, uploader = e.uploader, url = e.url, thumb = e.thumbnail.orEmpty())
    }

    fun follow(e: Entry) {
        val now = dev.vidgrab.app.data.Subs.toggle(e.uploader, e.avatar)
        message = if (now) "Following ${e.uploader}" else "Unfollowed ${e.uploader}"
        if (now) subFeed = FeedState()
    }

    /** The newest videos of the channels followed. */
    var subFeed by mutableStateOf(FeedState())

    fun loadSubFeed(force: Boolean = false) {
        val subs = dev.vidgrab.app.data.Subs.items.value
        if (subs.isEmpty()) { subFeed = FeedState(); return }
        if (subFeed.loading || (subFeed.items.isNotEmpty() && !force)) return
        subFeed = subFeed.copy(loading = true, error = null)
        viewModelScope.launch {
            val lists = subs.take(10).map { sub ->
                async {
                    try { Engine.search(sub.name, 8, "CAI=").filter { it.uploader.equals(sub.name, true) } } catch (c: CancellationException) { throw c } catch (_: Throwable) { emptyList() }
                }
            }.awaitAll()
            val items = lists.flatten().distinctBy { it.url }.sortedBy { Parse.ageHours(it.published) }
            subFeed = if (items.isEmpty()) FeedState(error = "Nothing new from these channels right now.") else FeedState(items = items)
        }
    }

    /** Short videos for the Shorts tab, from what the person watches (or what is popular). */
    var shorts by mutableStateOf(FeedState())

    fun loadShorts(force: Boolean = false) {
        if (shorts.loading || (shorts.items.isNotEmpty() && !force)) return
        shorts = shorts.copy(loading = true, error = null)
        viewModelScope.launch {
            val events = History.events()
            val base = Reco.queries(events, 3)
            val queries = (base.map { "$it shorts" } + listOf("trending shorts", "funny shorts", "music shorts", "viral shorts")).distinct().take(5)
            val lists = queries.map { q ->
                async { try { Engine.search(q, 20, "EgIYAQ==").filter { it.durationSec in 1..75 } } catch (c: CancellationException) { throw c } catch (_: Throwable) { emptyList() } }
            }.awaitAll()
            val items = Reco.mix(lists, limit = 50)
            shorts = if (items.isEmpty()) FeedState(error = "Couldn't load Shorts. Check your connection.") else FeedState(items = items)
        }
    }

    /** Downloads straight from a card, without opening it: the usual quality, no questions. */
    fun quickDownload(e: Entry, audio: Boolean = false) {
        val choice = if (audio) Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 192) else Choice(Kind.Video, height = Prefs.defaultHeight.v)
        Downloads.enqueue(e.url, e.title, e.thumbnail, "YouTube", choice, e.durationSec, Downloads.qualityFor(choice, 0))
        History.record("download", title = e.title, uploader = e.uploader)
        message = "Downloading · ${choice.label}"
    }
}

data class CommentsState(val items: List<dev.vidgrab.app.data.Comment> = emptyList(), val loading: Boolean = false, val error: String? = null)

/** What to play for one video, or why it cannot be played. */
data class StreamState(val spec: Parse.StreamSpec? = null, val error: String? = null, val retried: Boolean = false)
