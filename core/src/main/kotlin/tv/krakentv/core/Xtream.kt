package tv.krakentv.core

import java.io.Reader
import java.net.URLEncoder

data class XtreamCategory(val id: String, val name: String)

data class XtreamChannel(
    val streamId: String,
    val name: String,
    val number: Int?,
    val logoUrl: String?,
    val categoryId: String?,
    val epgChannelId: String?,
    val catchupDays: Int,
)

/** What the user typed for an Xtream login, after checking. */
sealed interface XtreamInput {
    data class Ok(val server: String, val username: String, val password: String) : XtreamInput
    data object MissingServer : XtreamInput
    data object BadServer : XtreamInput
    data object MissingUser : XtreamInput
    data object MissingPassword : XtreamInput
}

/** URLs and parsing for the Xtream "player_api" protocol (a public, widely documented convention). */
object Xtream {

    fun checkInput(serverRaw: String, user: String, password: String): XtreamInput {
        if (serverRaw.isBlank()) return XtreamInput.MissingServer
        val server = normalizeServer(serverRaw) ?: return XtreamInput.BadServer
        if (user.isBlank()) return XtreamInput.MissingUser
        if (password.isEmpty()) return XtreamInput.MissingPassword
        return XtreamInput.Ok(server, user.trim(), password)
    }

    /**
     * "tv.example.com:8080", "http://tv.example.com:8080/" and a pasted
     * "http://tv.example.com:8080/get.php?username=..." all become "http://tv.example.com:8080".
     * Returns null when there is no usable host. A server typed without a scheme gets http,
     * because most Xtream servers have no certificate.
     */
    fun normalizeServer(raw: String): String? {
        val text = raw.trim().filter { it != '​' && it != '﻿' }
        if (text.isEmpty() || ' ' in text) return null
        val withScheme = if ("://" in text) text else "http://$text"
        when (UrlInput.check(withScheme)) {
            is UrlCheck.Ok -> Unit
            else -> return null
        }
        val scheme = withScheme.substringBefore("://").lowercase()
        val rest = withScheme.substringAfter("://").substringBefore('?').substringBefore('#')
        val hostPort = rest.substringBefore('/')
        var path = rest.substringAfter('/', "")
        // Keep a sub-path (some panels live under /panel) but drop the API script names.
        path = path.trimEnd('/')
        for (script in listOf("player_api.php", "get.php", "xmltv.php", "panel_api.php")) {
            if (path.endsWith(script)) path = path.removeSuffix(script).trimEnd('/')
        }
        return if (path.isEmpty()) "$scheme://$hostPort" else "$scheme://$hostPort/$path"
    }

    fun apiUrl(server: String, user: String, password: String, action: String? = null): String {
        val base = "$server/player_api.php?username=${enc(user)}&password=${enc(password)}"
        return if (action == null) base else "$base&action=$action"
    }

    fun liveStreamUrl(server: String, user: String, password: String, streamId: String, ext: String = "m3u8"): String =
        "$server/live/${enc(user)}/${enc(password)}/${enc(streamId)}.$ext"

    fun xmltvUrl(server: String, user: String, password: String): String =
        "$server/xmltv.php?username=${enc(user)}&password=${enc(password)}"

    /** Returns the categories. An empty list usually means wrong credentials. */
    fun parseCategories(reader: Reader): List<XtreamCategory> {
        val out = ArrayList<XtreamCategory>()
        MiniJson.readObjects(reader) { o ->
            val id = o["category_id"]
            val name = o["category_name"]
            if (!id.isNullOrBlank() && !name.isNullOrBlank()) out.add(XtreamCategory(id, name.trim()))
        }
        return out
    }

    /** Calls [onChannel] for each live stream. Returns the number of objects seen, valid or not. */
    fun parseLiveStreams(reader: Reader, onChannel: (XtreamChannel) -> Unit): Int =
        MiniJson.readObjects(reader) { o ->
            val id = o["stream_id"]
            val name = o["name"]?.trim()
            if (!id.isNullOrBlank() && !name.isNullOrBlank()) {
                onChannel(
                    XtreamChannel(
                        streamId = id,
                        name = name,
                        number = o["num"]?.toIntOrNull()?.takeIf { it > 0 },
                        logoUrl = o["stream_icon"]?.takeIf { it.startsWith("http", ignoreCase = true) },
                        categoryId = o["category_id"]?.takeIf { it.isNotBlank() },
                        epgChannelId = o["epg_channel_id"]?.takeIf { it.isNotBlank() },
                        catchupDays = if (o["tv_archive"] == "1") o["tv_archive_duration"]?.toIntOrNull() ?: 0 else 0,
                    ),
                )
            }
        }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
