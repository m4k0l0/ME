package tv.krakentv.core

/**
 * Removes credentials from a URL before it is logged, shown in an error message or sent in a
 * crash report. Playlist URLs and Xtream stream URLs routinely carry the user name and password.
 *
 * Masks: user:password@host, query values named username, password, token and similar, and the
 * two path segments after /live/, /movie/, /series/ or /timeshift/ (Xtream stream URLs).
 */
object UrlRedactor {
    private const val MASK = "***"

    private val SENSITIVE_PARAMS = setOf(
        "username", "user", "login", "password", "pass", "pwd", "token", "key", "apikey",
        "api_key", "auth", "secret", "signature", "sig", "session",
    )

    private val USER_INFO = Regex("""(?<=://)[^/?#@\s]+@""")
    private val XTREAM_PATH = Regex("""(/(?:live|movie|series|timeshift)/)[^/?#]+/[^/?#]+(?=/)""", RegexOption.IGNORE_CASE)
    private val QUERY_PARAM = Regex("""([?&])([^=&#\s]+)=([^&#\s]*)""")

    fun redact(url: String): String {
        var out = USER_INFO.replace(url, "$MASK@")
        out = XTREAM_PATH.replace(out) { m -> m.groupValues[1] + "$MASK/$MASK" }
        out = QUERY_PARAM.replace(out) { m ->
            if (m.groupValues[2].lowercase() in SENSITIVE_PARAMS) {
                m.groupValues[1] + m.groupValues[2] + "=" + MASK
            } else {
                m.value
            }
        }
        return out
    }

    /** Replaces every URL found inside free text, such as an exception message. */
    fun redactText(text: String): String =
        Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).replace(text) { redact(it.value) }
}
