package tv.krakentv.core

import java.security.MessageDigest

/**
 * Gives every entry a key that survives a re-import, so favorites and parental locks (which
 * point at the key, not at a database row id) are never lost when a playlist is refreshed.
 *
 * Key = the playlist's own tvg-id when there is one, otherwise a short hash of group + name.
 * When two entries in the same playlist end up with the same key (an HD and an SD channel that
 * share a tvg-id is common), the second gets "#2", the third "#3", and so on, in playlist order.
 * The same playlist always gives the same keys. If the provider reorders two entries that
 * share a key, those two can swap: that is the cost of having no stable id in plain M3U.
 *
 * Use one allocator per source and per import run. It holds one small string per distinct key.
 */
class ItemKeyAllocator {
    private val seen = HashMap<String, Int>()

    fun next(entry: M3uEntry): String {
        val base = baseKey(entry)
        val count = (seen[base] ?: 0) + 1
        seen[base] = count
        return if (count == 1) base else "$base#$count"
    }

    companion object {
        fun baseKey(entry: M3uEntry): String {
            val id = entry.tvgId
            if (id != null) return "t:$id"
            return "n:" + sha1Hex(entry.group.orEmpty() + "\u0000" + entry.name).take(16)
        }

        private fun sha1Hex(text: String): String {
            val bytes = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xff
                sb.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0f])
            }
            return sb.toString()
        }
    }
}
