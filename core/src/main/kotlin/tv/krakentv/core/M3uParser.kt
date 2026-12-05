package tv.krakentv.core

import java.io.BufferedReader
import java.io.Reader

/**
 * Reads an M3U / M3U8 playlist as a stream: one line at a time, one callback per entry,
 * so a playlist with 200,000 channels never has to fit in memory.
 *
 * Handles: a byte order mark, CRLF or LF line endings, attributes in "double" or 'single'
 * quotes or unquoted, commas inside quoted attributes, #EXTGRP, and extra #EXT... lines
 * (such as #EXTVLCOPT), which are ignored. A bare URL with no #EXTINF is kept, named after
 * the last part of its path.
 *
 * Known limit: a comma inside a *single*-quoted attribute value is read as the start of the
 * display name. Double quotes are what real playlists use.
 */
object M3uParser {

    private val ATTRIBUTE = Regex("""([A-Za-z0-9_\-]+)=(?:"([^"]*)"|'([^']*)'|([^\s",]+))""")

    private class Pending(
        val attrs: Map<String, String>,
        val displayName: String,
        var extGroup: String? = null,
    )

    fun parse(
        reader: Reader,
        onHeader: (M3uHeader) -> Unit = {},
        onEntry: (M3uEntry) -> Unit,
    ): ParseStats {
        val input = if (reader is BufferedReader) reader else BufferedReader(reader, 64 * 1024)
        var entries = 0
        var skipped = 0
        var hadHeader = false
        var pending: Pending? = null
        var firstLine = true

        while (true) {
            var line = input.readLine() ?: break
            if (firstLine) {
                firstLine = false
                if (line.startsWith("﻿")) line = line.substring(1)
            }
            line = line.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    hadHeader = true
                    val attrs = parseAttributes(line.substring("#EXTM3U".length))
                    val epg = (attrs["url-tvg"] ?: attrs["x-tvg-url"] ?: attrs["tvg-url"]).orEmpty()
                        .split(',')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    onHeader(M3uHeader(epg))
                }

                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    if (pending != null) skipped++ // the previous #EXTINF never got a URL
                    pending = parseExtInf(line.substring("#EXTINF:".length))
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pending?.extGroup = line.substring("#EXTGRP:".length).trim().ifEmpty { null }
                }

                line.startsWith("#") -> Unit // #EXTVLCOPT, #KODIPROP, comments: not needed

                else -> {
                    onEntry(buildEntry(pending, line))
                    entries++
                    pending = null
                }
            }
        }
        if (pending != null) skipped++
        return ParseStats(entries, skipped, hadHeader)
    }

    private fun parseExtInf(body: String): Pending {
        val comma = firstCommaOutsideQuotes(body)
        val head = if (comma >= 0) body.substring(0, comma) else body
        val display = if (comma >= 0) body.substring(comma + 1).trim() else ""
        return Pending(parseAttributes(head), display)
    }

    private fun firstCommaOutsideQuotes(text: String): Int {
        var inQuotes = false
        for (i in text.indices) {
            val c = text[i]
            if (c == '"') inQuotes = !inQuotes
            else if (c == ',' && !inQuotes) return i
        }
        return -1
    }

    private fun parseAttributes(text: String): Map<String, String> {
        val map = HashMap<String, String>()
        for (m in ATTRIBUTE.findAll(text)) {
            val value = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
            map[m.groupValues[1].lowercase()] = value.trim()
        }
        return map
    }

    private fun buildEntry(pending: Pending?, url: String): M3uEntry {
        val attrs = pending?.attrs ?: emptyMap()
        val tvgName = attrs["tvg-name"].blankToNull()
        val name = pending?.displayName.blankToNull() ?: tvgName ?: nameFromUrl(url)
        val group = attrs["group-title"].blankToNull() ?: pending?.extGroup.blankToNull()
        val catchup = (attrs["catchup-days"] ?: attrs["tvg-rec"] ?: attrs["timeshift"])
            ?.toIntOrNull()?.coerceIn(0, 365) ?: 0
        return M3uEntry(
            name = name,
            url = url,
            tvgId = attrs["tvg-id"].blankToNull(),
            tvgName = tvgName,
            logoUrl = (attrs["tvg-logo"] ?: attrs["logo"]).blankToNull(),
            group = group,
            number = (attrs["tvg-chno"] ?: attrs["channel-number"])?.toIntOrNull(),
            catchupDays = catchup,
            kind = guessKind(url),
        )
    }

    /** Xtream-style stream URLs say what they are in the path. Everything else is treated as live. */
    internal fun guessKind(url: String): EntryKind {
        val path = url.substringBefore('?').lowercase()
        return when {
            "/movie/" in path -> EntryKind.MOVIE
            "/series/" in path -> EntryKind.SERIES
            else -> EntryKind.LIVE
        }
    }

    private fun nameFromUrl(url: String): String {
        val path = url.substringBefore('?').trimEnd('/')
        val last = path.substringAfterLast('/')
        return last.ifEmpty { path.substringAfter("://").substringBefore('/') }.ifEmpty { url }
    }

    private fun String?.blankToNull(): String? = this?.trim()?.ifEmpty { null }
}
