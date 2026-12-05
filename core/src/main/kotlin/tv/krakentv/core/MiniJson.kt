package tv.krakentv.core

import java.io.Reader

/**
 * A small streaming reader for the one JSON shape Xtream servers send: a top level array of flat
 * objects. It exists so `core` needs no library, and so a 100,000 entry list is never held in memory.
 *
 * Values become strings: numbers keep their text, true/false become "true"/"false", null stays null.
 * Nested arrays and objects are skipped (their key is left out). Any other top-level shape, such as
 * the object a server sends for a wrong password, returns 0 and calls nothing.
 *
 * Malformed JSON throws [JsonFormatException].
 */
object MiniJson {
    class JsonFormatException(message: String) : RuntimeException(message)

    /** Returns how many objects were read. */
    fun readObjects(reader: Reader, onObject: (Map<String, String?>) -> Unit): Int {
        val r = Source(reader)
        r.skipWs()
        if (r.peek() != '['.code) return 0
        r.next()
        var count = 0
        r.skipWs()
        if (r.peek() == ']'.code) return 0
        while (true) {
            r.skipWs()
            when (r.peek()) {
                '{'.code -> {
                    onObject(readObject(r))
                    count++
                }
                else -> skipValue(r) // a stray scalar inside the array: ignore it
            }
            r.skipWs()
            when (r.next()) {
                ','.code -> continue
                ']'.code -> return count
                else -> throw JsonFormatException("expected , or ] at ${r.pos}")
            }
        }
    }

    private class Source(private val reader: Reader) {
        private var buf = CharArray(8192)
        private var len = 0
        private var idx = 0
        var pos = 0L
            private set

        fun peek(): Int {
            if (idx >= len) {
                len = reader.read(buf, 0, buf.size)
                idx = 0
                if (len <= 0) {
                    len = 0
                    return -1
                }
            }
            return buf[idx].code
        }

        fun next(): Int {
            val c = peek()
            if (c >= 0) {
                idx++
                pos++
            }
            return c
        }

        fun skipWs() {
            while (true) {
                val c = peek()
                if (c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code || c == 0xFEFF) next() else return
            }
        }
    }

    private fun readObject(r: Source): Map<String, String?> {
        r.next() // {
        val map = LinkedHashMap<String, String?>()
        r.skipWs()
        if (r.peek() == '}'.code) {
            r.next()
            return map
        }
        while (true) {
            r.skipWs()
            if (r.peek() != '"'.code) throw JsonFormatException("expected key at ${r.pos}")
            val key = readString(r)
            r.skipWs()
            if (r.next() != ':'.code) throw JsonFormatException("expected : at ${r.pos}")
            r.skipWs()
            when (val c = r.peek()) {
                '"'.code -> map[key] = readString(r)
                '{'.code, '['.code -> skipValue(r)
                else -> {
                    val word = readWord(r)
                    if (word.isEmpty()) throw JsonFormatException("bad value at ${r.pos} ($c)")
                    map[key] = if (word == "null") null else word
                }
            }
            r.skipWs()
            when (r.next()) {
                ','.code -> continue
                '}'.code -> return map
                else -> throw JsonFormatException("expected , or } at ${r.pos}")
            }
        }
    }

    private fun readWord(r: Source): String {
        val sb = StringBuilder()
        while (true) {
            val c = r.peek()
            if (c < 0 || c == ','.code || c == '}'.code || c == ']'.code || c == ' '.code ||
                c == '\n'.code || c == '\r'.code || c == '\t'.code
            ) break
            sb.append(r.next().toChar())
        }
        return sb.toString()
    }

    private fun readString(r: Source): String {
        r.next() // opening quote
        val sb = StringBuilder()
        while (true) {
            val c = r.next()
            when (c) {
                -1 -> throw JsonFormatException("unterminated string")
                '"'.code -> return sb.toString()
                '\\'.code -> when (val e = r.next()) {
                    'n'.code -> sb.append('\n')
                    't'.code -> sb.append('\t')
                    'r'.code -> sb.append('\r')
                    'b'.code -> sb.append('\b')
                    'f'.code -> sb.append('\u000C')
                    '/'.code, '\\'.code, '"'.code -> sb.append(e.toChar())
                    'u'.code -> {
                        var v = 0
                        repeat(4) {
                            val h = Character.digit(r.next(), 16)
                            if (h < 0) throw JsonFormatException("bad \\u escape at ${r.pos}")
                            v = v * 16 + h
                        }
                        sb.append(v.toChar())
                    }
                    else -> throw JsonFormatException("bad escape at ${r.pos}")
                }
                else -> sb.append(c.toChar())
            }
        }
    }

    /** Skips one value of any kind, including nested structures. */
    private fun skipValue(r: Source) {
        r.skipWs()
        when (r.peek()) {
            '"'.code -> readString(r)
            '{'.code, '['.code -> {
                var depth = 0
                while (true) {
                    when (val c = r.peek()) {
                        -1 -> throw JsonFormatException("unterminated value")
                        '"'.code -> {
                            readString(r)
                            continue
                        }
                        '{'.code, '['.code -> depth++
                        '}'.code, ']'.code -> depth--
                    }
                    r.next()
                    if (depth == 0) return
                }
            }
            else -> readWord(r)
        }
    }
}
