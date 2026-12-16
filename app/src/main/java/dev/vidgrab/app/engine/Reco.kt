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

    private fun weight(kind: String) = when (kind) { "download" -> 3.0; "like" -> 2.5; "search" -> 2.0; else -> 1.0 }

    /** Newer events count a little more than older ones. [events] is oldest first. */
    private fun scored(events: List<Event>): List<Pair<Event, Double>> =
        events.mapIndexed { i, e -> e to weight(e.kind) * (1.0 + i.toDouble() / maxOf(1, events.size)) }

    fun keywords(text: String): List<String> =
        text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length >= 3 && it !in stop && !it.all(Char::isDigit) }

    /** Up to [max] search phrases (channels, things searched for, common words in what was downloaded), best first. */
    fun queries(events: List<Event>, max: Int = 5): List<String> {
        if (events.isEmpty()) return emptyList()
        val sc = scored(events)
        val out = LinkedHashMap<String, String>() // lowercase -> as shown

        val channels = HashMap<String, Double>()
        for ((e, w) in sc) if (e.uploader.isNotBlank()) channels.merge(e.uploader.trim(), w, Double::plus)
        channels.entries.sortedByDescending { it.value }.take(2).forEach { out.putIfAbsent(it.key.lowercase(), it.key) }

        val searches = HashMap<String, Double>()
        for ((e, w) in sc) if (e.kind == "search" && e.query.isNotBlank()) searches.merge(e.query.trim(), w, Double::plus)
        searches.entries.sortedByDescending { it.value }.take(2).forEach { out.putIfAbsent(it.key.lowercase(), it.key) }

        val words = HashMap<String, Double>()
        for ((e, w) in sc) if (e.kind != "search") for (k in keywords(e.title)) words.merge(k, w, Double::plus)
        val top = words.entries.filter { it.value >= 2.0 }.sortedByDescending { it.value }.take(3).map { it.key }
        if (top.size >= 2) out.putIfAbsent(top.joinToString(" ").lowercase(), top.joinToString(" "))

        return out.values.take(max)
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

    /** Searches that find videos like [seed]: its channel, its main words, and the start of its title. */
    fun relatedQueries(seed: Entry, events: List<Event>): List<String> {
        val out = LinkedHashMap<String, String>()
        val words = keywords(seed.title)
        if (words.size >= 2) words.take(4).joinToString(" ").let { out[it.lowercase()] = it }
        if (seed.uploader.isNotBlank()) out.putIfAbsent(seed.uploader.lowercase(), seed.uploader)
        val clean = seed.title.replace(Regex("""[(\[].*?[)\]]"""), " ").replace(Regex("""\s+"""), " ").trim().split(" ").take(5).joinToString(" ")
        if (clean.isNotBlank()) out.putIfAbsent(clean.lowercase(), clean)
        queries(events, 1).firstOrNull()?.let { out.putIfAbsent(it.lowercase(), it) }
        return out.values.take(4)
    }

    /**
     * Orders suggestions best first: the same topic as [seed] counts most, then the same channel, then what the person
     * has liked before, with popularity as a small tie-breaker. The mixed-in order is kept among equals.
     */
    fun rank(items: List<Entry>, seed: Entry?, events: List<Event>): List<Entry> {
        val seedWords = seed?.let { keywords(it.title).toSet() }.orEmpty()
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
            if (seed != null && seed.uploader.isNotBlank() && e.uploader.equals(seed.uploader, true)) s += 2.0
            s += 2.0 * minOf(3.0, w.sumOf { (liked[it] ?: 0.0) / top })
            if (e.uploader.isNotBlank()) s += (liked[e.uploader.lowercase()] ?: 0.0) / top
            s += 0.15 * Math.log(1.0 + e.views)
            return s
        }
        return items.withIndex().sortedWith(compareByDescending<IndexedValue<Entry>> { score(it.value) }.thenBy { it.index }).map { it.value }
    }
}
