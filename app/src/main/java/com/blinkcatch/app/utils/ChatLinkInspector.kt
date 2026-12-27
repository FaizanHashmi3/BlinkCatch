package com.blinkcatch.app.utils

import java.net.URI

/**
 * Result of validating a link typed into the chat composer.
 */
sealed class LinkCheck {
    data class Valid(
        val cleanUrl: String,
        val platform: String,
        val isPinterest: Boolean,
        val isDirectImage: Boolean
    ) : LinkCheck()

    data class Invalid(val title: String, val message: String) : LinkCheck()

    data class Blocked(val platform: String, val message: String) : LinkCheck()
}

data class OpenGraphPreview(
    val title: String?,
    val description: String?,
    val imageUrl: String?,
    val siteName: String?
)

/**
 * Pure link validation + DRM/paid-platform detection shared by the chat UI.
 * Keeping this free of Android APIs makes every rule unit-testable.
 */
object ChatLinkInspector {

    private const val MAX_URL_LENGTH = 2048

    private val HTTP_SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)

    private val DOMAIN_LIKE = Regex(
        """^[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?(?:\.[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?)+(?:[/:?#].*)?$"""
    )

    private val PRIVATE_HOST = Regex(
        """^(?:localhost|127\.\d{1,3}\.\d{1,3}\.\d{1,3}|0\.0\.0\.0|10\.\d{1,3}\.\d{1,3}\.\d{1,3}|192\.168\.\d{1,3}\.\d{1,3}|172\.(?:1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3}|\[?::1\]?)$""",
        RegexOption.IGNORE_CASE
    )

    private val LOCAL_DOMAIN = Regex(
        """(?:^|\.)(?:local|internal|localhost|lan|home|corp)$""",
        RegexOption.IGNORE_CASE
    )

    private val UNSUPPORTED_SCHEME = listOf(
        "javascript:",
        "data:",
        "file:",
        "content:",
        "intent:",
        "mailto:",
        "tel:",
        "blob:",
        "ftp:"
    )

    private val DRM_MESSAGE_TAIL =
        "Try a public link from YouTube, Instagram, Pinterest, TikTok, Reddit, X, Facebook, Threads, or LinkedIn."

    fun inspect(raw: String): LinkCheck {
        val text = raw.trim()
        if (text.isBlank()) {
            return LinkCheck.Invalid(
                title = "Nothing to send",
                message = "Paste a public video, pin, reel, or post link and I'll get it ready."
            )
        }
        if (text.length > MAX_URL_LENGTH) {
            return LinkCheck.Invalid(
                title = "That link is too long",
                message = "Please send a shorter public link (under 2,000 characters)."
            )
        }

        val lower = text.lowercase()
        if (UNSUPPORTED_SCHEME.any { lower.startsWith(it) }) {
            return LinkCheck.Invalid(
                title = "Unsupported link",
                message = "LANV AI only works with public http:// or https:// links."
            )
        }

        val candidate = normalizeCandidate(text)
        val extracted = UrlExtractor.extractUrl(candidate)
        if (extracted.isNullOrBlank()) {
            return LinkCheck.Invalid(
                title = "That doesn't look like a link",
                message = "Paste a full link like https://youtube.com/watch?v=... or https://pin.it/..."
            )
        }

        val uri = try {
            URI(extracted)
        } catch (_: Exception) {
            null
        }
        if (uri == null) {
            return LinkCheck.Invalid(
                title = "That link isn't valid",
                message = "Check the link for typos and send it again."
            )
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return LinkCheck.Invalid(
                title = "Unsupported link",
                message = "LANV AI only works with public http:// or https:// links."
            )
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return LinkCheck.Invalid(
                title = "That link isn't safe",
                message = "Links with embedded usernames or passwords aren't supported."
            )
        }

        val host = uri.host?.lowercase()?.removePrefix("www.").orEmpty()
        if (host.isBlank() || !host.contains('.')) {
            return LinkCheck.Invalid(
                title = "That link isn't valid",
                message = "Check the link for typos and send it again."
            )
        }
        if (PRIVATE_HOST.matches(host) || LOCAL_DOMAIN.containsMatchIn(host)) {
            return LinkCheck.Invalid(
                title = "Local links aren't supported",
                message = "LANV AI only downloads from public websites. Use a public link instead."
            )
        }

        val path = uri.path.orEmpty()
        blockedPlatform(host, path)?.let { platform ->
            return LinkCheck.Blocked(
                platform = platform,
                message = "$platform protects its content with DRM or a paid login, so LANV AI can't download from it. $DRM_MESSAGE_TAIL"
            )
        }

        return LinkCheck.Valid(
            cleanUrl = extracted,
            platform = UrlExtractor.getPlatformName(extracted),
            isPinterest = UrlExtractor.isPinterestUrl(extracted),
            isDirectImage = isDirectImageUrl(extracted)
        )
    }

    fun isDirectImageUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".jpg") ||
            path.endsWith(".jpeg") ||
            path.endsWith(".png") ||
            path.endsWith(".webp") ||
            path.endsWith(".gif")
    }

    private fun normalizeCandidate(text: String): String {
        if (HTTP_SCHEME.containsMatchIn(text)) return text
        if (text.startsWith("//")) return "https:$text"
        if (DOMAIN_LIKE.matches(text)) return "https://$text"
        return text
    }

    private fun blockedPlatform(host: String, path: String): String? {
        return when {
            hostMatches(host, "netflix.com") -> "Netflix"

            hostMatches(host, "primevideo.com") -> "Prime Video"
            (host == "amazon.com" || host.startsWith("amazon.")) &&
                (path.contains("/gp/video") || path.contains("/prime-video")) -> "Prime Video"

            hostMatches(host, "disneyplus.com") || hostMatches(host, "disney.go.com") -> "Disney+"
            hostMatches(host, "hotstar.com") || hostMatches(host, "jiohotstar.com") -> "Disney+ Hotstar"
            hostMatches(host, "hulu.com") -> "Hulu"
            hostMatches(host, "max.com") || hostMatches(host, "hbomax.com") -> "Max"
            hostMatches(host, "peacocktv.com") -> "Peacock"
            hostMatches(host, "paramountplus.com") -> "Paramount+"
            host == "tv.apple.com" -> "Apple TV+"

            hostMatches(host, "spotify.com") || host == "spotify.link" -> "Spotify"
            host == "music.apple.com" -> "Apple Music"
            hostMatches(host, "audible.com") || hostMatches(host, "audible.in") -> "Audible"

            hostMatches(host, "crunchyroll.com") -> "Crunchyroll"
            hostMatches(host, "sonyliv.com") -> "SonyLIV"
            hostMatches(host, "zee5.com") -> "ZEE5"
            hostMatches(host, "jiocinema.com") -> "JioCinema"
            host == "aha.video" -> "Aha"

            hostMatches(host, "onlyfans.com") -> "OnlyFans"
            hostMatches(host, "patreon.com") -> "Patreon"

            hostMatches(host, "udemy.com") -> "Udemy"
            hostMatches(host, "coursera.org") -> "Coursera"
            hostMatches(host, "skillshare.com") -> "Skillshare"
            hostMatches(host, "masterclass.com") -> "MasterClass"

            else -> null
        }
    }

    private fun hostMatches(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }
}

/**
 * Tiny, dependency-free OpenGraph reader used to show a preview before download.
 * Falls back to the document title when OpenGraph tags are missing.
 */
object OpenGraphParser {

    private val META_REGEX = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TITLE_REGEX = Regex("""<title\b[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun parse(html: String, baseUrl: String? = null): OpenGraphPreview {
        var ogTitle: String? = null
        var twitterTitle: String? = null
        var ogImage: String? = null
        var twitterImage: String? = null
        var description: String? = null
        var siteName: String? = null

        for (match in META_REGEX.findAll(html)) {
            val tag = match.value
            val key = extractAttribute(tag, "property")
                ?: extractAttribute(tag, "name")
                ?: continue
            val content = extractAttribute(tag, "content") ?: continue

            when (key.lowercase()) {
                "og:title" -> if (ogTitle == null) ogTitle = content
                "twitter:title" -> if (twitterTitle == null) twitterTitle = content
                "og:image:secure_url" -> ogImage = content
                "og:image", "og:image:url" -> if (ogImage == null) ogImage = content
                "twitter:image", "twitter:image:src" -> if (twitterImage == null) twitterImage = content
                "og:description", "twitter:description", "description" -> if (description == null) description = content
                "og:site_name" -> if (siteName == null) siteName = content
            }
        }

        val documentTitle = TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
        val title = cleanTitle(ogTitle)
            ?: cleanTitle(twitterTitle)
            ?: cleanTitle(documentTitle)
        val image = absolutize(cleanText(ogImage) ?: cleanText(twitterImage), baseUrl)
        val site = cleanText(siteName) ?: baseUrl?.let { UrlExtractor.extractHost(it) }

        return OpenGraphPreview(
            title = title,
            description = cleanText(description),
            imageUrl = image,
            siteName = site
        )
    }

    private fun extractAttribute(tag: String, attrName: String): String? {
        val regex = Regex("""\b$attrName\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val match = regex.find(tag) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }.takeIf { it.isNotBlank() }
    }

    private val SITE_SUFFIX = Regex("""\s*[-|•·]\s*(YouTube|Instagram|Facebook|TikTok|Pinterest|Reddit|X|Twitter|Vimeo|LinkedIn|Threads)\s*$""", RegexOption.IGNORE_CASE)
    private val PLACEHOLDER_TITLES = setOf(
        "youtube", "instagram", "facebook", "tiktok", "pinterest", "reddit", "x", "twitter",
        "vimeo", "linkedin", "threads", "login", "log in", "sign in", "log in or sign up to view"
    )

    /** Drops " - YouTube" style suffixes and placeholder titles served to logged-out visitors. */
    private fun cleanTitle(raw: String?): String? {
        val text = cleanText(raw)?.replace(SITE_SUFFIX, "")?.trim() ?: return null
        if (text.isBlank() || text.lowercase() in PLACEHOLDER_TITLES || text.all { !it.isLetterOrDigit() }) return null
        return text
    }

    private fun cleanText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val decoded = HttpFetchUtils.unescapeUrl(raw)
            .replace(TAG_REGEX, " ")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return decoded.takeIf { it.isNotBlank() }?.take(300)
    }

    private fun absolutize(raw: String?, baseUrl: String?): String? {
        if (raw.isNullOrBlank()) return null
        val value = when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http://", ignoreCase = true) ||
                raw.startsWith("https://", ignoreCase = true) -> raw
            raw.startsWith("data:", ignoreCase = true) -> return null
            baseUrl != null -> try {
                URI(baseUrl).resolve(raw).toString()
            } catch (_: Exception) {
                null
            }
            else -> null
        }
        return value?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
    }
}
