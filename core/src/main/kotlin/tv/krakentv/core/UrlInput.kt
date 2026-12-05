package tv.krakentv.core

/** The result of checking what the user typed into the "playlist URL" box. */
sealed interface UrlCheck {
    /** [url] is trimmed and safe to hand to the HTTP client. [encrypted] is false for plain http. */
    data class Ok(val url: String, val encrypted: Boolean) : UrlCheck

    data object Empty : UrlCheck
    data object NotHttp : UrlCheck
    data object NoHost : UrlCheck
}

object UrlInput {
    fun check(raw: String): UrlCheck {
        // Pasted URLs often arrive with a trailing space, a line break or zero-width characters.
        val text = raw.trim().filter { it != '​' && it != '﻿' }
        if (text.isEmpty()) return UrlCheck.Empty

        val lower = text.lowercase()
        val encrypted = when {
            lower.startsWith("https://") -> true
            lower.startsWith("http://") -> false
            else -> return UrlCheck.NotHttp
        }
        val host = text.substringAfter("://").substringBefore('/').substringBefore('?')
            .substringAfter('@').substringBefore(':')
        if (host.isBlank() || ' ' in text || '.' !in host && host != "localhost") return UrlCheck.NoHost
        return UrlCheck.Ok(text, encrypted)
    }
}
