package tv.krakentv.core

/** What an entry in a playlist is. M3U has no field for this, so it is guessed from the stream URL. */
enum class EntryKind { LIVE, MOVIE, SERIES }

/** One channel (or movie, or episode) read from an M3U playlist. */
data class M3uEntry(
    val name: String,
    val url: String,
    val tvgId: String?,
    val tvgName: String?,
    val logoUrl: String?,
    val group: String?,
    val number: Int?,
    val catchupDays: Int,
    val kind: EntryKind,
)

/** Playlist-level data from the #EXTM3U line. */
data class M3uHeader(val epgUrls: List<String>)

/** What a parse run saw. [skipped] counts #EXTINF lines that never got a stream URL. */
data class ParseStats(val entries: Int, val skipped: Int, val hadHeader: Boolean)
