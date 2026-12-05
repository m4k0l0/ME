package tv.krakentv.core

import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MiniJsonTest {
    private fun read(text: String): Pair<Int, List<Map<String, String?>>> {
        val list = ArrayList<Map<String, String?>>()
        val n = MiniJson.readObjects(StringReader(text)) { list.add(it) }
        return n to list
    }

    @Test
    fun readsFlatObjectsAndScalarTypes() {
        val (n, l) = read("""[{"a":"x","b":12,"c":null,"d":true,"e":1.5},{"a":"y"}]""")
        assertEquals(2, n)
        assertEquals("x", l[0]["a"])
        assertEquals("12", l[0]["b"])
        assertNull(l[0]["c"])
        assertEquals("true", l[0]["d"])
        assertEquals("1.5", l[0]["e"])
        assertEquals("y", l[1]["a"])
    }

    @Test
    fun handlesEscapesUnicodeAndWhitespace() {
        val (_, l) = read("﻿ [ { \"n\" : \"Caf\\u00e9 \\\"TV\\\"\\n2 \\/ \\\\\" } ] ")
        assertEquals("Café \"TV\"\n2 / \\", l[0]["n"])
    }

    @Test
    fun skipsNestedValuesIncludingBracketsInsideStrings() {
        val (_, l) = read("""[{"a":"1","nest":{"x":[1,2,{"y":"}]"}]},"arr":["]","}"],"b":"2"}]""")
        assertEquals("1", l[0]["a"])
        assertEquals("2", l[0]["b"])
        assertTrue("nest" !in l[0] && "arr" !in l[0])
    }

    @Test
    fun otherShapesReturnZero() {
        assertEquals(0, read("""{"user_info":{"auth":0}}""").first)
        assertEquals(0, read("[]").first)
        assertEquals(0, read("").first)
        assertEquals(0, read("  ").first)
    }

    @Test
    fun malformedJsonThrows() {
        assertFailsWith<MiniJson.JsonFormatException> { read("""[{"a":"x"""") }
        assertFailsWith<MiniJson.JsonFormatException> { read("""[{"a" "x"}]""") }
        assertFailsWith<MiniJson.JsonFormatException> { read("""[{"a":"\q"}]""") }
    }

    @Test
    fun readsALargeArrayAcrossBufferBoundaries() {
        val sb = StringBuilder("[")
        for (i in 0 until 5000) {
            if (i > 0) sb.append(',')
            sb.append("""{"stream_id":$i,"name":"Channel number $i with some padding text"}""")
        }
        sb.append(']')
        val (n, l) = read(sb.toString())
        assertEquals(5000, n)
        assertEquals("Channel number 4999 with some padding text", l[4999]["name"])
    }
}

class XtreamTest {
    @Test
    fun normalizesServerInput() {
        assertEquals("http://tv.example.com:8080", Xtream.normalizeServer("tv.example.com:8080"))
        assertEquals("http://tv.example.com:8080", Xtream.normalizeServer(" http://tv.example.com:8080/ "))
        assertEquals("https://tv.example.com", Xtream.normalizeServer("HTTPS://tv.example.com/"))
        assertEquals(
            "http://tv.example.com:8080",
            Xtream.normalizeServer("http://tv.example.com:8080/get.php?username=u&password=p&type=m3u"),
        )
        assertEquals("http://tv.example.com/panel", Xtream.normalizeServer("http://tv.example.com/panel/player_api.php"))
        assertNull(Xtream.normalizeServer("ftp://x.example.com"))
        assertNull(Xtream.normalizeServer("not a host"))
        assertNull(Xtream.normalizeServer("http://"))
    }

    @Test
    fun checksLoginFields() {
        assertEquals(XtreamInput.MissingServer, Xtream.checkInput(" ", "u", "p"))
        assertEquals(XtreamInput.BadServer, Xtream.checkInput("ftp://a.example.com", "u", "p"))
        assertEquals(XtreamInput.MissingUser, Xtream.checkInput("a.example.com", " ", "p"))
        assertEquals(XtreamInput.MissingPassword, Xtream.checkInput("a.example.com", "u", ""))
        assertEquals(XtreamInput.Ok("http://a.example.com", "u", " p "), Xtream.checkInput("a.example.com", " u ", " p "))
    }

    @Test
    fun buildsUrlsWithEncodedCredentials() {
        assertEquals(
            "http://s.example.com/player_api.php?username=a%20b&password=p%26q%3D&action=get_live_streams",
            Xtream.apiUrl("http://s.example.com", "a b", "p&q=", "get_live_streams"),
        )
        assertEquals("http://s.example.com/live/u/p%2F1/77.m3u8", Xtream.liveStreamUrl("http://s.example.com", "u", "p/1", "77"))
    }

    @Test
    fun builtStreamUrlsAreRedactable() {
        val url = Xtream.liveStreamUrl("http://s.example.com", "alice", "secret", "77")
        val red = UrlRedactor.redact(url)
        assertTrue("alice" !in red && "secret" !in red, red)
        val api = UrlRedactor.redact(Xtream.apiUrl("http://s.example.com", "alice", "secret", "get_live_streams"))
        assertTrue("alice" !in api && "secret" !in api, api)
    }

    @Test
    fun parsesCategories() {
        val json = """[{"category_id":"1","category_name":" News ","parent_id":0},{"category_id":"2","category_name":""},{"category_name":"x"}]"""
        assertEquals(listOf(XtreamCategory("1", "News")), Xtream.parseCategories(StringReader(json)))
        assertEquals(emptyList(), Xtream.parseCategories(StringReader("""{"user_info":{"auth":0}}""")))
    }

    @Test
    fun parsesLiveStreams() {
        val json = """[
          {"num":3,"name":"News One","stream_type":"live","stream_id":101,"stream_icon":"http://i.example.com/1.png",
           "epg_channel_id":"news.one","category_id":"1","tv_archive":1,"tv_archive_duration":"5"},
          {"num":0,"name":"Plain","stream_id":"102","stream_icon":"","epg_channel_id":null,"category_id":null,"tv_archive":0},
          {"name":"","stream_id":103},
          {"name":"NoId"}
        ]"""
        val out = ArrayList<XtreamChannel>()
        val seen = Xtream.parseLiveStreams(StringReader(json)) { out.add(it) }
        assertEquals(4, seen)
        assertEquals(2, out.size)
        assertEquals(XtreamChannel("101", "News One", 3, "http://i.example.com/1.png", "1", "news.one", 5), out[0])
        assertEquals(XtreamChannel("102", "Plain", null, null, null, null, 0), out[1])
    }
}

class SearchTextTest {
    @Test
    fun cleansWhitespace() {
        assertEquals("news one", SearchText.clean("  news \t  one \n"))
        assertEquals("", SearchText.clean("   "))
    }

    @Test
    fun escapesLikeWildcards() {
        assertEquals("50\\%", SearchText.escapeLike("50%"))
        assertEquals("a\\_b", SearchText.escapeLike("a_b"))
        assertEquals("c\\\\d", SearchText.escapeLike("c\\d"))
        assertEquals("plain", SearchText.escapeLike("plain"))
    }
}
