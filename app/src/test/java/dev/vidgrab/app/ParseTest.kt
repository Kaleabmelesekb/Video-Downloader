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

    @Test
    fun viewsAndDurations() {
        assertEquals(1_200_000L, Parse.parseViews("1.2M views"))
        assertEquals(12_345L, Parse.parseViews("12,345 views"))
        assertEquals(45_000L, Parse.parseViews("45K views"))
        assertEquals(0L, Parse.parseViews("No views"))
        assertEquals(3723, Parse.parseDuration("1:02:03"))
        assertEquals(245, Parse.parseDuration("4:05"))
        assertEquals(0, Parse.parseDuration(""))
    }

    @Test
    fun youtubeSearchAnswer() {
        val json = """{"contents":{"twoColumnSearchResultsRenderer":{"primaryContents":{"sectionListRenderer":{"contents":[
          {"itemSectionRenderer":{"contents":[
            {"videoRenderer":{"videoId":"abcdefghijk","title":{"runs":[{"text":"Hello "},{"text":"world"}]},
              "lengthText":{"simpleText":"3:21"},"viewCountText":{"simpleText":"1,234 views"},"ownerText":{"runs":[{"text":"Some Channel"}]}}},
            {"adSlotRenderer":{}},
            {"videoRenderer":{"videoId":"abcdefghijk","title":{"simpleText":"duplicate"}}},
            {"videoRenderer":{"videoId":"zzzzzzzzzzz","title":{"simpleText":"Second"},"shortViewCountText":{"simpleText":"2.5M views"}}}
          ]}}]}}}}}"""
        val r = Parse.searchResults(json)
        assertEquals(2, r.size)
        assertEquals("Hello world", r[0].title)
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", r[0].url)
        assertEquals(201, r[0].durationSec)
        assertEquals(1234L, r[0].views)
        assertEquals("Some Channel", r[0].uploader)
        assertEquals(2_500_000L, r[1].views)
    }

    private val formats = """{"title":"t","formats":[
        {"url":"https://v/18","protocol":"https","vcodec":"avc1","acodec":"mp4a","height":360,"ext":"mp4"},
        {"url":"https://v/136","protocol":"https","vcodec":"avc1","acodec":"none","height":720,"ext":"mp4"},
        {"url":"https://v/137","protocol":"https","vcodec":"avc1","acodec":"none","height":1080,"ext":"mp4"},
        {"url":"https://v/140","protocol":"https","vcodec":"none","acodec":"mp4a","abr":128,"ext":"m4a"},
        {"url":"https://v/251","protocol":"https","vcodec":"none","acodec":"opus","abr":160,"ext":"webm"}]}"""

    @Test
    fun previewPrefersJoiningPictureAndSoundOverTinyReadyFile() {
        // 720 picture + sound is better than the 360 ready-made file; 1080 is above the preview limit
        val s = Parse.pickStream(formats)!!
        assertEquals("https://v/136", s.url)
        assertEquals("https://v/140", s.audioUrl)
    }

    @Test
    fun previewUsesReadyFileWhenItIsTheBest() {
        val s = Parse.pickStream("""{"formats":[{"url":"https://v/a","protocol":"https","vcodec":"avc1","acodec":"mp4a","height":720,"ext":"mp4","http_headers":{"User-Agent":"x"}}]}""")!!
        assertEquals("https://v/a", s.url)
        assertNull(s.audioUrl)
        assertEquals("x", s.headers["User-Agent"])
    }

    @Test
    fun previewFallsBackToTheTopAddress() {
        assertEquals("https://x/y.mp4", Parse.pickStream("""{"url":"https://x/y.mp4","formats":[]}""")!!.url)
        assertNull(Parse.pickStream("""{"formats":[]}"""))
    }

    @Test
    fun startsFromTheSavedAnswer() {
        val o = Parse.options(Choice(Kind.Video, 0), "/d/x", false, infoFile = "/d/info.json").toMap()
        assertEquals("/d/info.json", o["--load-info-json"])
    }

    @Test
    fun shortensHowLongAgo() {
        assertEquals("1mo ago", Parse.shortAgo("1 month ago"))
        assertEquals("3d ago", Parse.shortAgo("Streamed 3 days ago"))
        assertEquals("2y ago", Parse.shortAgo("2 years ago"))
    }

    @Test
    fun readsSearchSuggestions() {
        val body = """window.google.ac.h(["lofi",[["lofi hip hop",0],["lofi girl",0]],{"k":1}])"""
        assertEquals(listOf("lofi hip hop", "lofi girl"), Parse.suggestions(body))
        assertTrue(Parse.suggestions("nothing").isEmpty())
    }

    @Test
    fun badgeTextForQuality() {
        assertEquals("4K HD", dev.vidgrab.app.data.Downloads.qualityFor(Choice(Kind.Video, 2160), 0))
        assertEquals("1080P HD", dev.vidgrab.app.data.Downloads.qualityFor(Choice(Kind.Video, 0), 1080))
        assertEquals("480P", dev.vidgrab.app.data.Downloads.qualityFor(Choice(Kind.Video, 480), 0))
        assertEquals("192K", dev.vidgrab.app.data.Downloads.qualityFor(Choice(Kind.Audio, audioFormat = "mp3", audioKbps = 192), 0))
    }

    @Test
    fun findsCommentsInBothShapes() {
        val next = """{"engagementPanels":[{"engagementPanelSectionListRenderer":{"targetId":"engagement-panel-comments-section","content":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"TOKEN1"}}}}]}}]}}}}]}"""
        assertEquals("TOKEN1", Parse.commentToken(next))
        val modern = """{"frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"payload":{"commentEntityPayload":{"properties":{"content":{"content":"Nice one"},"publishedTime":"2 days ago"},"author":{"displayName":"@ann","avatarThumbnailUrl":"https://i/a.jpg"},"toolbar":{"likeCountNotliked":"12"}}}}]}}}"""
        val a = Parse.comments(modern)
        assertEquals(1, a.size)
        assertEquals("Nice one", a[0].text)
        assertEquals("@ann", a[0].author)
        assertEquals("12", a[0].likes)
        val old = """{"x":[{"commentThreadRenderer":{"comment":{"commentRenderer":{"contentText":{"runs":[{"text":"Hello "},{"text":"there"}]},"authorText":{"simpleText":"Bob"},"publishedTimeText":{"runs":[{"text":"1 year ago"}]},"voteCount":{"simpleText":"3"}}}}}]}"""
        assertEquals("Hello there", Parse.comments(old)[0].text)
        assertTrue(Parse.comments("not json").isEmpty())
    }

    @Test
    fun ordersByAgeAndReadsSubtitleFlag() {
        assertTrue(Parse.ageHours("3d ago") < Parse.ageHours("1mo ago"))
        assertTrue(Parse.ageHours("5h ago") < Parse.ageHours("2d ago"))
        assertTrue(Parse.ageHours("10min ago") < Parse.ageHours("1h ago"))
        assertTrue(Parse.hasSubtitles("""{"subtitles":{"en":[{"ext":"vtt"}]}}"""))
        assertFalse(Parse.hasSubtitles("""{"subtitles":{}}"""))
        assertEquals(1500L, Parse.likeCount("""{"like_count":1500}"""))
    }

    @Test
    fun commentsKeepTheirReplyCode() {
        val json = """{"onResponseReceivedEndpoints":[{"items":[{"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{"commentId":"c1"}},"replies":{"commentRepliesRenderer":{"contents":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"REPLYTOK"}}}}]}}}}]}],"frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"payload":{"commentEntityPayload":{"properties":{"commentId":"c1","content":{"content":"Top"},"publishedTime":"1d"},"author":{"displayName":"x"},"toolbar":{"replyCount":"4"}}}}]}}}"""
        val c = Parse.comments(json)
        assertEquals(1, c.size)
        assertEquals("REPLYTOK", c[0].replyToken)
        assertEquals("4", c[0].replyCount)
    }

    @Test
    fun readsYouTubePlayerAnswerLikeTheEngine() {
        val r = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"T","author":"A","lengthSeconds":"95","viewCount":"10","channelId":"c","keywords":["k1"]},"streamingData":{"formats":[{"itag":18,"url":"https://r1.googlevideo.com/a","mimeType":"video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"","width":360,"height":360,"contentLength":"1000"}],"adaptiveFormats":[{"itag":137,"url":"https://r1.googlevideo.com/b","mimeType":"video/mp4; codecs=\"avc1.640028\"","width":1920,"height":1080,"contentLength":"9000"},{"itag":140,"url":"https://r1.googlevideo.com/c","mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","contentLength":"500","averageBitrate":128000}]}}"""
        val json = Parse.infoFromPlayer(r, "abc12345678", "UA")
        val info = Parse.info(json, "https://www.youtube.com/watch?v=abc12345678")
        assertEquals("T", info.title)
        assertEquals(1080, info.heights.first())
        assertEquals(9500L, info.sizeByHeight[1080])
        assertEquals(listOf("k1"), Parse.tags(json))
        val spec = Parse.pickStream(json)!!
        assertEquals("UA", spec.headers["User-Agent"])
    }
}
