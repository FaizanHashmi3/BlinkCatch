package com.blinkcatch.app.utils

import java.net.URI
import java.util.regex.Pattern

object UrlExtractor {
    private val URL_REGEX = Pattern.compile(
        "https?://[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(?:/[^\\s]*)?",
        Pattern.CASE_INSENSITIVE
    )

    private val PINTEREST_HOST_REGEX = Regex(
        """^(?:[a-z]{1,4}\.)?pinterest\.[a-z]{2,3}(?:\.[a-z]{2,3})?$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Extracts the first valid HTTP/HTTPS URL found in shared text.
     */
    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val matcher = URL_REGEX.matcher(text)
        if (matcher.find()) {
            var url = matcher.group(0) ?: return null
            // Strip trailing punctuation or enclosing brackets/quotes
            url = url.trimEnd('.', ',', ';', '!', '?', ')', ']', '>', '"', '\'')
            return url
        }
        return null
    }

    /**
     * Extracts the normalized lowercase host (without leading "www.") from a URL.
     */
    fun extractHost(url: String): String {
        val trimmed = url.trim()
        val parsedHost = try {
            URI(trimmed).host
        } catch (_: Exception) {
            null
        }
        val rawHost = parsedHost ?: trimmed
            .substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')

        return rawHost.lowercase().removePrefix("www.")
    }

    private fun hostMatches(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    fun isInstagramUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "instagram.com") || hostMatches(host, "instagr.am")
    }

    fun isRedditUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "reddit.com") ||
            hostMatches(host, "redditmedia.com") ||
            host == "redd.it" ||
            host == "v.redd.it"
    }

    fun isThreadsUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "threads.net") || hostMatches(host, "threads.com")
    }

    fun isLinkedInUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "linkedin.com") || host == "lnkd.in"
    }

    fun isPinterestUrl(url: String): Boolean {
        val host = extractHost(url)
        return hostMatches(host, "pin.it") || PINTEREST_HOST_REGEX.matches(host)
    }

    /**
     * Returns a display-friendly platform name for supported social video sources.
     */
    fun getPlatformName(url: String): String {
        val host = extractHost(url)
        return when {
            hostMatches(host, "youtube.com") || hostMatches(host, "youtu.be") -> "YouTube"
            isInstagramUrl(url) -> "Instagram"
            hostMatches(host, "twitter.com") || hostMatches(host, "x.com") -> "X (Twitter)"
            hostMatches(host, "tiktok.com") -> "TikTok"
            hostMatches(host, "facebook.com") || hostMatches(host, "fb.watch") || hostMatches(host, "fb.com") -> "Facebook"
            isRedditUrl(url) -> "Reddit"
            isThreadsUrl(url) -> "Threads"
            isLinkedInUrl(url) -> "LinkedIn"
            isPinterestUrl(url) -> "Pinterest"
            hostMatches(host, "vimeo.com") -> "Vimeo"
            hostMatches(host, "soundcloud.com") -> "SoundCloud"
            hostMatches(host, "dailymotion.com") || host == "dai.ly" -> "Dailymotion"
            else -> "Web Video"
        }
    }

    /**
     * Produces a filesystem-safe basename capped to [maxLength] characters.
     */
    fun sanitizeFileName(rawTitle: String, fallback: String = "LANV_AI_Media", maxLength: Int = 80): String {
        val cleaned = rawTitle
            .replace(Regex("""[\\/:*?"<>|\r\n\t]+"""), " ")
            .replace(Regex("""[^\p{L}\p{N}._ -]"""), "")
            .replace(Regex("""\s+"""), "_")
            .trim('_', '.', ' ')
            .take(maxLength)
            .trimEnd('_', '.', ' ')

        return cleaned.ifBlank { fallback }
    }
}
