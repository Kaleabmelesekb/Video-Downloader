package dev.vidgrab.app.engine

import dev.vidgrab.app.data.Entry

/** What the person did in the app, kept to suggest more of what they like. [kind] is "download", "search" or "open". */
data class Event(
    val kind: String, val title: String, val uploader: String, val query: String, val at: Long,
    val url: String = "", val thumb: String = "",
)

/** Works out what to suggest from past events. No Android in here, so it can be tested. */
object Reco {
    private val stop = setOf(
        "the", "and", "for", "with", "you", "your", "from", "this", "that", "official", "video", "videos", "music", "lyrics", "lyric",
        "audio", "full", "new", "hd", "4k", "1080p", "720p", "ft", "feat", "featuring", "live", "part", "episode", "ep", "movie",
        "song", "songs", "version", "remix", "how", "what", "who", "why", "are", "was", "not", "all", "best", "top", "its", "his",
        "her", "out", "now", "one", "can", "get", "has", "have", "will", "just", "about", "more", "most", "into", "over",
    )

    private fun weight(kind: String) = when (kind) { "download" -> 3.0; "like" -> 2.5; "search" -> 2.0; else -> 0.6 }

    /** Newer events count a little more than older ones. [events] is oldest first. */
    private fun scored(events: List<Event>): List<Pair<Event, Double>> =
        events.mapIndexed { i, e -> e to weight(e.kind) * (1.0 + i.toDouble() / maxOf(1, events.size)) }

    fun keywords(text: String): List<String> =
        text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length >= 3 && it !in stop && !it.all(Char::isDigit) }

    /** The words that name the artist or channel: the channel's own name and whatever comes before a " - " in the title. */
    private fun artistWords(title: String, uploader: String): Set<String> {
        val out = HashSet<String>(keywords(uploader))
        val dash = Regex("""\s[-–|]\s""").find(title)
        if (dash != null) out.addAll(keywords(title.substring(0, dash.range.first)))
        return out
    }

    /**
     * Up to [max] search phrases for the Home page. A channel only becomes a search after it was watched at least three
     * times, and the topic words leave out artists' names, so seeing one musician does not fill the page with them.
     */
    fun queries(events: List<Event>, max: Int = 5): List<String> {
        if (events.isEmpty()) return emptyList()
        val sc = scored(events)
        val out = LinkedHashMap<String, String>() // lowercase -> as shown

        val channels = HashMap<String, Double>()
        val counts = HashMap<String, Int>()
        for ((e, w) in sc) if (e.uploader.isNotBlank()) { channels.merge(e.uploader.trim(), w, Double::plus); counts.merge(e.uploader.trim(), 1, Int::plus) }
        channels.entries.filter { (counts[it.key] ?: 0) >= 3 }.sortedByDescending { it.value }.take(1).forEach { out.putIfAbsent(it.key.lowercase(), it.key) }

        val searches = HashMap<String, Double>()
        for ((e, w) in sc) if (e.kind == "search" && e.query.isNotBlank()) searches.merge(e.query.trim(), w, Double::plus)
        searches.entries.sortedByDescending { it.value }.take(2).forEach { out.putIfAbsent(it.key.lowercase(), it.key) }

        val words = HashMap<String, Double>()
        for ((e, w) in sc) if (e.kind != "search") {
            val artist = artistWords(e.title, e.uploader)
            for (k in keywords(e.title)) if (k !in artist) words.merge(k, w, Double::plus)
        }
        val top = words.entries.filter { it.value >= 1.5 }.sortedByDescending { it.value }.take(2).map { it.key }
        if (top.isNotEmpty()) out.putIfAbsent(top.joinToString(" ").lowercase(), top.joinToString(" "))

        return out.values.take(max)
    }

    /**
     * Keeps at most [maxPerUploader] videos from any one channel, in the order given, so a list is a mix of artists.
     * If that leaves fewer than [minKeep], the dropped ones come back to fill it.
     */
    fun diversify(items: List<Entry>, maxPerUploader: Int = 2, minKeep: Int = 8): List<Entry> {
        val count = HashMap<String, Int>()
        val kept = ArrayList<Entry>()
        val spill = ArrayList<Entry>()
        for (e in items) {
            val k = e.uploader.trim().lowercase()
            if (k.isEmpty() || (count[k] ?: 0) < maxPerUploader) { kept.add(e); count.merge(k, 1, Int::plus) } else spill.add(e)
        }
        return if (kept.size >= minKeep) kept else kept + spill.take(minKeep - kept.size)
    }

    /** Mixes lists one item at a time, so no single source fills the page; drops repeats and anything in [exclude]. */
    fun mix(lists: List<List<Entry>>, exclude: Set<String> = emptySet(), limit: Int = 60): List<Entry> {
        val seen = HashSet<String>(exclude)
        val out = ArrayList<Entry>()
        var i = 0
        while (out.size < limit && lists.any { i < it.size }) {
            for (l in lists) {
                val e = l.getOrNull(i) ?: continue
                if (seen.add(e.url)) out.add(e)
            }
            i++
        }
        return out
    }

    /**
     * Searches that find videos like [seed] but by other people: its topic words without the artist's name, and a pair
     * of its own tags. [tags] are what the site lists for the video.
     */
    fun relatedQueries(seed: Entry, events: List<Event>, tags: List<String> = emptyList()): List<String> {
        val out = LinkedHashMap<String, String>()
        val artist = artistWords(seed.title, seed.uploader)
        val words = keywords(seed.title).filter { it !in artist }
        if (words.size >= 2) words.take(3).joinToString(" ").let { out[it.lowercase()] = it }
        val usable = tags.map { it.trim() }.filter { t -> t.length in 3..30 && keywords(t).none { it in artist } }.distinctBy { it.lowercase() }
        usable.chunked(2).take(2).forEach { pair -> pair.joinToString(" ").let { out.putIfAbsent(it.lowercase(), it) } }
        if (out.isEmpty()) {
            val clean = seed.title.replace(Regex("""[(\[].*?[)\]]"""), " ").replace(Regex("""\s+"""), " ").trim().split(" ").take(4).joinToString(" ")
            if (clean.isNotBlank()) out[clean.lowercase()] = clean
        }
        queries(events, 1).firstOrNull()?.let { out.putIfAbsent(it.lowercase(), it) }
        return out.values.take(4)
    }

    /**
     * Orders suggestions best first: the same topic as [seed] counts most, then the same channel, then what the person
     * has liked before, with popularity as a small tie-breaker. The mixed-in order is kept among equals.
     */
    fun rank(items: List<Entry>, seed: Entry?, events: List<Event>): List<Entry> {
        val seedWords = seed?.let { s -> val a = artistWords(s.title, s.uploader); keywords(s.title).filter { it !in a }.toSet() }.orEmpty()
        val liked = HashMap<String, Double>()
        for ((e, w) in scored(events)) {
            if (e.kind == "search") keywords(e.query).forEach { liked.merge(it, w, Double::plus) }
            else keywords(e.title).forEach { liked.merge(it, w, Double::plus) }
            if (e.uploader.isNotBlank()) liked.merge(e.uploader.lowercase(), w, Double::plus)
        }
        val top = liked.values.maxOrNull() ?: 1.0
        fun score(e: Entry): Double {
            val w = keywords(e.title)
            var s = 3.0 * minOf(4, w.count { it in seedWords })
            s += 2.0 * minOf(3.0, w.sumOf { (liked[it] ?: 0.0) / top })
            if (e.uploader.isNotBlank()) s += 0.4 * (liked[e.uploader.lowercase()] ?: 0.0) / top
            s += 0.15 * Math.log(1.0 + e.views)
            return s
        }
        return items.withIndex().sortedWith(compareByDescending<IndexedValue<Entry>> { score(it.value) }.thenBy { it.index }).map { it.value }
    }
}
