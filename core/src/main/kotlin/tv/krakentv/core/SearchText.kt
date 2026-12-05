package tv.krakentv.core

/** Helpers for the channel search box. */
object SearchText {
    /** What the user typed, without the spaces a keyboard's autocomplete adds. */
    fun clean(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")

    /**
     * Makes [text] safe to put inside a SQL LIKE pattern used with ESCAPE '\\', so that a search for
     * "50%" or "a_b" finds those characters instead of acting as wildcards.
     */
    fun escapeLike(text: String): String =
        text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
