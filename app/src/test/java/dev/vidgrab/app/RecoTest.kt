package dev.vidgrab.app

import dev.vidgrab.app.data.Entry
import dev.vidgrab.app.engine.Event
import dev.vidgrab.app.engine.Reco
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoTest {
    private fun ev(kind: String, title: String = "", up: String = "", q: String = "") = Event(kind, title, up, q, 0)

    @Test
    fun nothingKnownMeansNoQueries() = assertTrue(Reco.queries(emptyList()).isEmpty())

    @Test
    fun favouriteChannelAndSearchesComeFirst() {
        val events = listOf(
            ev("open", "a", "Chan A"), ev("download", "b", "Chan A"), ev("open", "c", "Chan B"),
            ev("search", q = "lofi beats"), ev("search", q = "lofi beats"), ev("search", q = "cats"),
        )
        val q = Reco.queries(events)
        assertEquals("Chan A", q[0])
        assertTrue(q.contains("lofi beats"))
        assertEquals(q.size, q.map { it.lowercase() }.toSet().size)
    }

    @Test
    fun commonTitleWordsBecomeAQuery() {
        val events = listOf(
            ev("download", "Amharic cooking recipe injera"), ev("download", "Injera cooking tips"), ev("open", "Cooking injera at home"),
        )
        val q = Reco.queries(events)
        assertTrue(q.any { it.contains("injera") && it.contains("cooking") })
    }

    @Test
    fun keywordsDropFillerWords() {
        assertEquals(listOf("sunrise", "melody"), Reco.keywords("Sunrise Melody (Official Video) HD 2020"))
    }

    @Test
    fun mixInterleavesDedupesAndExcludes() {
        fun e(u: String) = Entry(u, u, null, 0)
        val a = listOf(e("a1"), e("a2"), e("x"))
        val b = listOf(e("b1"), e("x"), e("b3"))
        val out = Reco.mix(listOf(a, b), exclude = setOf("a2")).map { it.url }
        assertEquals(listOf("a1", "b1", "x", "b3"), out)
    }

    @Test
    fun relatedQueriesUseTitleWordsAndChannel() {
        val seed = Entry("Injera recipe at home (4K)", "u", null, 0, uploader = "Cook Channel")
        val q = Reco.relatedQueries(seed, emptyList())
        assertTrue(q.any { it.contains("injera") })
        assertTrue(q.contains("Cook Channel"))
        assertTrue(q.size <= 4)
    }

    @Test
    fun rankPutsSameTopicAndChannelFirst() {
        val seed = Entry("Injera recipe", "s", null, 0, uploader = "Cook")
        val other = Entry("Football goals", "o", null, 0, uploader = "Sport", views = 5_000_000)
        val same = Entry("Easy injera at home", "a", null, 0, uploader = "Other", views = 10)
        val chan = Entry("Something else", "c", null, 0, uploader = "Cook", views = 10)
        val r = Reco.rank(listOf(other, chan, same), seed, emptyList()).map { it.url }
        assertEquals(listOf("a", "c", "o"), r)
    }

    @Test
    fun rankFavoursWhatThePersonLikes() {
        val events = listOf(ev("download", "Jazz piano night", "Smooth"), ev("search", q = "jazz piano"))
        val jazz = Entry("Late jazz piano", "j", null, 0)
        val other = Entry("Random vlog", "r", null, 0)
        assertEquals("j", Reco.rank(listOf(other, jazz), null, events).first().url)
    }
}
