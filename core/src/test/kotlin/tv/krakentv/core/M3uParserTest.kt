package tv.krakentv.core

import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class M3uParserTest {

    private fun parse(text: String): Triple<List<M3uEntry>, ParseStats, M3uHeader?> {
        val list = ArrayList<M3uEntry>()
        var header: M3uHeader? = null
        val stats = M3uParser.parse(StringReader(text), { header = it }) { list.add(it) }
        return Triple(list, stats, header)
    }

    @Test
    fun readsAttributesAndName() {
        val (e, stats, header) = parse(
            """
            #EXTM3U url-tvg="http://epg.example.invalid/guide.xml.gz,http://b.example.invalid/g.xml"
            #EXTINF:-1 tvg-id="news.one" tvg-name="News One HD" tvg-logo="http://img.example.invalid/n1.png" group-title="News" tvg-chno="12" catchup-days="7",News One
            http://tv.example.invalid:8080/live/u/p/101.ts
            """.trimIndent()
        )
        assertEquals(1, e.size)
        val c = e[0]
        assertEquals("News One", c.name)
        assertEquals("news.one", c.tvgId)
        assertEquals("News One HD", c.tvgName)
        assertEquals("http://img.example.invalid/n1.png", c.logoUrl)
        assertEquals("News", c.group)
        assertEquals(12, c.number)
        assertEquals(7, c.catchupDays)
        assertEquals("http://tv.example.invalid:8080/live/u/p/101.ts", c.url)
        assertEquals(EntryKind.LIVE, c.kind)
        assertTrue(stats.hadHeader)
        assertEquals(1, stats.entries)
        assertEquals(0, stats.skipped)
        assertEquals(listOf("http://epg.example.invalid/guide.xml.gz", "http://b.example.invalid/g.xml"), header!!.epgUrls)
    }

    @Test
    fun commaInsideQuotedAttributeDoesNotSplitTheName() {
        val (e) = parse(
            """
            #EXTINF:-1 group-title="News, Weather" tvg-name="A, B",Channel, Two
            http://h.example.invalid/1
            """.trimIndent()
        )
        assertEquals("News, Weather", e[0].group)
        assertEquals("A, B", e[0].tvgName)
        assertEquals("Channel, Two", e[0].name) // only the FIRST comma outside quotes splits
    }

    @Test
    fun handlesBomAndCrlfAndBlankLines() {
        val text = "﻿#EXTM3U\r\n\r\n#EXTINF:-1,One\r\nhttp://h.example.invalid/1\r\n\r\n#EXTINF:-1,Two\r\nhttp://h.example.invalid/2\r\n"
        val (e, stats) = parse(text)
        assertEquals(listOf("One", "Two"), e.map { it.name })
        assertTrue(stats.hadHeader)
    }

    @Test
    fun extGrpIsUsedWhenThereIsNoGroupTitle() {
        val (e) = parse("#EXTINF:-1,A\n#EXTGRP:Sports\nhttp://h.example.invalid/a\n#EXTINF:-1 group-title=\"Kids\",B\n#EXTGRP:Ignored\nhttp://h.example.invalid/b\n")
        assertEquals("Sports", e[0].group)
        assertEquals("Kids", e[1].group) // group-title wins
    }

    @Test
    fun extraDirectiveLinesAreIgnored() {
        val (e) = parse("#EXTINF:-1,A\n#EXTVLCOPT:http-user-agent=Foo\n#KODIPROP:inputstream=x\nhttp://h.example.invalid/a\n")
        assertEquals(1, e.size)
        assertEquals("http://h.example.invalid/a", e[0].url)
    }

    @Test
    fun bareUrlWithoutExtinfIsKeptAndNamedFromThePath() {
        val (e) = parse("http://h.example.invalid/streams/cool-channel.m3u8?x=1\nhttp://h.example.invalid/\n")
        assertEquals("cool-channel.m3u8", e[0].name)
        assertEquals("h.example.invalid", e[1].name)
        assertEquals(null, e[0].group)
    }

    @Test
    fun emptyDisplayNameFallsBackToTvgNameThenUrl() {
        val (e) = parse("#EXTINF:-1 tvg-name=\"From Attr\",\nhttp://h.example.invalid/a\n#EXTINF:-1,\nhttp://h.example.invalid/b.ts\n")
        assertEquals("From Attr", e[0].name)
        assertEquals("b.ts", e[1].name)
    }

    @Test
    fun extinfWithoutUrlIsCountedAsSkipped() {
        val (e, stats) = parse("#EXTINF:-1,Lonely\n#EXTINF:-1,Real\nhttp://h.example.invalid/r\n#EXTINF:-1,Trailing\n")
        assertEquals(listOf("Real"), e.map { it.name })
        assertEquals(2, stats.skipped)
    }

    @Test
    fun kindIsGuessedFromXtreamPaths() {
        val (e) = parse(
            "#EXTINF:-1,L\nhttp://h.example.invalid/live/u/p/1.ts\n" +
                "#EXTINF:-1,M\nhttp://h.example.invalid/movie/u/p/2.mkv\n" +
                "#EXTINF:-1,S\nhttp://h.example.invalid/series/u/p/3.mp4\n" +
                "#EXTINF:-1,Q\nhttp://h.example.invalid/play?path=/movie/x\n"
        )
        assertEquals(listOf(EntryKind.LIVE, EntryKind.MOVIE, EntryKind.SERIES, EntryKind.LIVE), e.map { it.kind })
    }

    @Test
    fun catchupDaysAreClampedAndAlternativeNamesWork() {
        val (e) = parse(
            "#EXTINF:-1 tvg-rec=\"3\",A\nhttp://h.example.invalid/a\n" +
                "#EXTINF:-1 catchup-days=\"9999\",B\nhttp://h.example.invalid/b\n" +
                "#EXTINF:-1 catchup-days=\"abc\",C\nhttp://h.example.invalid/c\n"
        )
        assertEquals(listOf(3, 365, 0), e.map { it.catchupDays })
    }

    @Test
    fun singleQuotedAndUnquotedAttributesAreRead() {
        val (e) = parse("#EXTINF:-1 tvg-id='x.y' group-title=Movies tvg-chno=5,N\nhttp://h.example.invalid/a\n")
        assertEquals("x.y", e[0].tvgId)
        assertEquals("Movies", e[0].group)
        assertEquals(5, e[0].number)
    }

    @Test
    fun accentsAndSymbolsInNamesSurvive() {
        val (e) = parse("#EXTINF:-1 group-title=\"Películas ✓\",Canal Ñandú — HD\nhttp://h.example.invalid/a\n")
        assertEquals("Canal Ñandú — HD", e[0].name)
        assertEquals("Películas ✓", e[0].group)
    }

    @Test
    fun emptyAndGarbageInputGiveNoEntries() {
        assertEquals(0, parse("").second.entries)
        val (e, stats, header) = parse("#EXTM3U\n")
        assertEquals(0, e.size)
        assertTrue(stats.hadHeader)
        assertEquals(emptyList(), header!!.epgUrls)
        assertFalse(parse("\n\n   \n").second.hadHeader)
    }

    @Test
    fun streamsALargePlaylistWithoutKeepingIt() {
        val n = 200_000
        val reader = object : java.io.Reader() {
            private var i = 0
            private var buf = ""
            private var pos = 0
            override fun read(cbuf: CharArray, off: Int, len: Int): Int {
                if (pos >= buf.length) {
                    if (i >= n) return -1
                    buf = "#EXTINF:-1 tvg-id=\"id.$i\" group-title=\"G${i % 50}\",Channel $i\nhttp://h.example.invalid/live/u/p/$i.ts\n"
                    pos = 0
                    i++
                }
                val k = minOf(len, buf.length - pos)
                buf.toCharArray(pos, pos + k).copyInto(cbuf, off)
                pos += k
                return k
            }
            override fun close() {}
        }
        var count = 0
        var last: M3uEntry? = null
        val stats = M3uParser.parse(reader) { count++; last = it }
        assertEquals(n, count)
        assertEquals(n, stats.entries)
        assertEquals("Channel ${n - 1}", last!!.name)
    }
}

class ItemKeyTest {
    private fun entry(name: String, group: String? = null, tvgId: String? = null) =
        M3uEntry(name, "http://h.example.invalid/x", tvgId, null, null, group, null, 0, EntryKind.LIVE)

    @Test
    fun tvgIdIsTheKeyWhenPresent() {
        assertEquals("t:news.one", ItemKeyAllocator().next(entry("News One", "News", "news.one")))
    }

    @Test
    fun withoutTvgIdTheKeyIsAHashOfGroupAndName() {
        val k1 = ItemKeyAllocator().next(entry("Sport", "Live"))
        val k2 = ItemKeyAllocator().next(entry("Sport", "Live"))
        val other = ItemKeyAllocator().next(entry("Sport", "Other"))
        assertEquals(k1, k2)
        assertTrue(k1.startsWith("n:") && k1.length == 18)
        assertTrue(k1 != other)
    }

    @Test
    fun duplicatesGetNumberedInOrderAndAreStableAcrossRuns() {
        fun run(): List<String> {
            val a = ItemKeyAllocator()
            return listOf(entry("HD", tvgId = "x"), entry("SD", tvgId = "x"), entry("4K", tvgId = "x"), entry("Other", tvgId = "y")).map { a.next(it) }
        }
        assertEquals(listOf("t:x", "t:x#2", "t:x#3", "t:y"), run())
        assertEquals(run(), run())
    }

    @Test
    fun keysAreAllUniqueInABigPlaylist() {
        val a = ItemKeyAllocator()
        val keys = HashSet<String>()
        for (i in 0 until 50_000) keys.add(a.next(entry("Same name", "Same group"))) // worst case: every entry identical
        assertEquals(50_000, keys.size)
    }
}

class UrlRedactorTest {
    @Test
    fun masksQueryCredentials() {
        assertEquals(
            "http://h.example.invalid/get.php?username=***&password=***&type=m3u_plus",
            UrlRedactor.redact("http://h.example.invalid/get.php?username=bob&password=s3cret&type=m3u_plus"),
        )
    }

    @Test
    fun masksXtreamStreamPaths() {
        assertEquals("http://h.example.invalid:8080/live/***/***/101.ts", UrlRedactor.redact("http://h.example.invalid:8080/live/bob/s3cret/101.ts"))
        assertEquals("http://h.example.invalid/timeshift/***/***/60/2026-12-04:10-00/9.ts", UrlRedactor.redact("http://h.example.invalid/timeshift/bob/s3cret/60/2026-12-04:10-00/9.ts"))
    }

    @Test
    fun masksUserInfoAndKeepsTheRest() {
        assertEquals("https://***@h.example.invalid/list.m3u?lang=es", UrlRedactor.redact("https://bob:s3cret@h.example.invalid/list.m3u?lang=es"))
    }

    @Test
    fun leavesHarmlessUrlsAlone() {
        val u = "https://h.example.invalid/channels/list.m3u8?lang=es&page=2"
        assertEquals(u, UrlRedactor.redact(u))
    }

    @Test
    fun caseInsensitiveParamNames() {
        assertEquals("http://h.example.invalid/a?Token=***", UrlRedactor.redact("http://h.example.invalid/a?Token=abc"))
    }

    @Test
    fun redactsUrlsInsideAnErrorMessage() {
        val msg = "Unable to resolve host \"h.example.invalid\": http://h.example.invalid/get.php?username=bob&password=pw failed"
        val out = UrlRedactor.redactText(msg)
        assertFalse("bob" in out || "pw failed" in out && "password=pw" in out)
        assertTrue("password=***" in out)
    }
}

class UrlInputTest {
    @Test
    fun acceptsHttpAndHttpsAndTrims() {
        assertEquals(UrlCheck.Ok("https://h.example.invalid/a.m3u", true), UrlInput.check("  https://h.example.invalid/a.m3u \n"))
        assertEquals(UrlCheck.Ok("http://1.2.3.4:8080/get.php?x=1", false), UrlInput.check("http://1.2.3.4:8080/get.php?x=1"))
    }

    @Test
    fun stripsInvisibleCharactersFromPastedText() {
        assertEquals(UrlCheck.Ok("http://h.example.invalid/a", false), UrlInput.check("​http://h.example.invalid/a﻿"))
    }

    @Test
    fun rejectsTheRest() {
        assertEquals(UrlCheck.Empty, UrlInput.check("   "))
        assertEquals(UrlCheck.NotHttp, UrlInput.check("ftp://h.example.invalid/a"))
        assertEquals(UrlCheck.NotHttp, UrlInput.check("h.example.invalid/a.m3u"))
        assertEquals(UrlCheck.NoHost, UrlInput.check("http://"))
        assertEquals(UrlCheck.NoHost, UrlInput.check("http://localhostish/a"))
        assertEquals(UrlCheck.NoHost, UrlInput.check("http://h.example.invalid/a b"))
    }
}
