package dev.vidgrab.app

import dev.vidgrab.app.data.Choice
import dev.vidgrab.app.data.Kind
import dev.vidgrab.app.engine.Parse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParseTest {
    private val single = """
        {"title":"A song","thumbnail":"https://i/x.jpg","duration":212.0,"uploader":"Someone","extractor_key":"Youtube","height":1080,
         "formats":[
          {"format_id":"140","vcodec":"none","acodec":"mp4a","filesize":3400000,"height":null},
          {"format_id":"251","vcodec":"none","acodec":"opus","filesize_approx":3000000},
          {"format_id":"137","vcodec":"avc1","acodec":"none","height":1080,"filesize":50000000},
          {"format_id":"136","vcodec":"avc1","acodec":"none","height":720,"filesize":25000000},
          {"format_id":"18","vcodec":"avc1","acodec":"mp4a","height":360,"filesize":9000000},
          {"format_id":"sb0","vcodec":"none","acodec":"none","height":null}
         ]}
    """.trimIndent()

    @Test
    fun readsASingleVideo() {
        val i = Parse.info(single, "https://youtu.be/x")
        assertEquals("A song", i.title)
        assertEquals(212, i.durationSec)
        assertEquals("Youtube", i.site)
        assertEquals(listOf(1080, 720, 360), i.heights)
        assertFalse(i.isPlaylist)
        // video-only picture sizes include the biggest sound file; a combined file does not
        assertEquals(50_000_000L + 3_400_000L, i.sizeByHeight[1080])
        assertEquals(9_000_000L, i.sizeByHeight[360])
        assertEquals(3_400_000L, i.audioSize)
    }

    @Test
    fun readsAPlaylist() {
        val json = """{"_type":"playlist","title":"Mix","entries":[
            {"id":"a1","title":"One","url":"https://www.youtube.com/watch?v=a1","duration":60},
            {"id":"b2","title":"Two","ie_key":"Youtube","url":"b2"},
            null,
            {"id":"c3","title":"Three","url":"https://example.com/c3","thumbnails":[{"url":"https://t/1.jpg"},{"url":"https://t/2.jpg"}]}]}"""
        val i = Parse.info(json, "https://www.youtube.com/playlist?list=1")
        assertTrue(i.isPlaylist)
        assertEquals(3, i.entries.size)
        assertEquals("https://www.youtube.com/watch?v=b2", i.entries[1].url)
        assertEquals("https://t/2.jpg", i.entries[2].thumbnail)
        assertEquals(60, i.entries[0].durationSec)
    }

    @Test
    fun nullFieldsDoNotBecomeTheWordNull() {
        val i = Parse.info("""{"title":"T","uploader":null,"thumbnail":null,"formats":[]}""", "u")
        assertEquals("", i.uploader)
        assertNull(i.thumbnail)
    }

    @Test
    fun aLinkWithAVideoAndAPlaylistMeansTheVideo() {
        assertTrue(Parse.needsNoPlaylist("https://www.youtube.com/watch?v=abc&list=PL1"))
        assertTrue(Parse.needsNoPlaylist("https://youtu.be/abc?list=PL1"))
        assertFalse(Parse.needsNoPlaylist("https://www.youtube.com/playlist?list=PL1"))
        assertFalse(Parse.needsNoPlaylist("https://vimeo.com/123"))
    }

    private fun opts(c: Choice, subs: Boolean = false) = Parse.options(c, "/d/%(title)s.%(ext)s", subs).toMap()

    @Test
    fun videoOptions() {
        val o = opts(Choice(Kind.Video, height = 720))
        assertEquals("bv*[height<=720]+ba/b[height<=720]", o["-f"])
        assertEquals("mp4", o["--merge-output-format"])
        assertTrue(o.containsKey("--no-playlist"))
        assertFalse(o.containsKey("--embed-subs"))
        assertEquals("bv*+ba/b", opts(Choice(Kind.Video, 0))["-f"])
        assertTrue(opts(Choice(Kind.Video, 0), subs = true).containsKey("--embed-subs"))
    }

    @Test
    fun audioOptions() {
        val mp3 = opts(Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 192))
        assertEquals("mp3", mp3["--audio-format"])
        assertEquals("192K", mp3["--audio-quality"])
        assertTrue(mp3.containsKey("-x"))
        assertTrue(mp3.containsKey("--embed-thumbnail"))
        assertEquals("0", opts(Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 0))["--audio-quality"])
        assertFalse(opts(Choice(Kind.Audio, audioFormat = "m4a")).containsKey("--audio-quality"))
        assertEquals("best", opts(Choice(Kind.Audio, audioFormat = "best"))["--audio-format"])
    }

    @Test
    fun progressLines() {
        val p = Parse.progress("[download]  45.3% of   50.00MiB at    2.10MiB/s ETA 00:12")
        assertNotNull(p)
        assertEquals("50.00MiB", p!!.total)
        assertEquals("2.10MiB/s", p.speed)
        val frag = Parse.progress("[download]  10.0% of ~ 100.00MiB at  1.00MiB/s ETA 01:30 (frag 5/50)")
        assertEquals("100.00MiB", frag!!.total)
        assertEquals("", Parse.progress("[download]   0.0% of 10.00MiB at Unknown B/s ETA Unknown")!!.speed)
        assertNull(Parse.progress("[info] Writing video metadata"))
    }

    @Test
    fun phases() {
        assertEquals("Joining video and sound", Parse.phase("[Merger] Merging formats into \"x.mp4\""))
        assertEquals("Making the sound file", Parse.phase("[ExtractAudio] Destination: x.mp3"))
        assertNull(Parse.phase("[download] 10% of 5MiB"))
    }

    @Test
    fun friendlyErrors() {
        assertTrue(Parse.friendlyError("blah\nERROR: [generic] Unsupported URL: https://x").contains("isn't supported"))
        assertTrue(Parse.friendlyError("ERROR: Sign in to confirm you're not a bot").contains("bot"))
        assertTrue(Parse.friendlyError("ERROR: HTTP Error 429: Too Many Requests").contains("Too many"))
        assertEquals("Something went wrong.", Parse.friendlyError(null))
    }

    @Test
    fun safeNames() {
        assertEquals("a_b_c", Parse.safeName("a/b:c"))
        assertEquals("download", Parse.safeName("   "))
    }

    @Test
    fun ariaProgressLine() {
        val p = Parse.progress("[#a1b2c3 12MiB/48MiB(25%) CN:16 DL:3.1MiB ETA:1m12s]")
        assertNotNull(p)
        assertEquals("48MiB", p!!.total)
        assertEquals("3.1MiB/s", p.speed)
        assertEquals(25f, p.percent, 0.01f)
        assertEquals(72L, p.etaSec)
        assertEquals(9L, Parse.progress("[#a1 1MiB/2MiB(50%) CN:4 DL:100KiB ETA:9s]")!!.etaSec)
        assertEquals(3720L, Parse.progress("[#a1 1GiB/2GiB(50%) CN:4 DL:1MiB ETA:1h2m]")!!.etaSec)
    }

    @Test
    fun fastOptionsUseAria() {
        val on = Parse.options(Choice(Kind.Video, 0), "/d/x", false, fast = true).toMap()
        assertEquals("libaria2c.so", on["--downloader"])
        assertFalse(Parse.options(Choice(Kind.Video, 0), "/d/x", false).toMap().containsKey("--downloader"))
    }

    @Test
    fun playlistLinks() {
        assertTrue(Parse.looksLikePlaylist("https://www.youtube.com/playlist?list=PL1"))
        assertTrue(Parse.looksLikePlaylist("https://www.youtube.com/@someone"))
        assertFalse(Parse.looksLikePlaylist("https://www.youtube.com/watch?v=abcdefghijk&list=PL1"))
        assertFalse(Parse.looksLikePlaylist("https://vimeo.com/123"))
    }

    @Test
    fun searchResultsKeepChannelViewsAndPicture() {
        val json = """{"_type":"playlist","entries":[{"id":"abcdefghijk","title":"T","url":"https://www.youtube.com/watch?v=abcdefghijk","channel":"Chan","view_count":1234,"duration":90}]}"""
        val e = Parse.info(json, "q").entries.single()
        assertEquals("Chan", e.uploader)
        assertEquals(1234L, e.views)
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg", e.thumbnail)
    }
}
