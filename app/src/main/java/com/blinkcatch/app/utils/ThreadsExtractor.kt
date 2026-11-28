package com.blinkcatch.app.utils

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI

data class ExtractedThreadsMedia(
    val videoUrl: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val shortcode: String?
)

/**
 * On-device Meta Threads (threads.net / threads.com) video & metadata extractor.
 * yt-dlp lacks native Threads support, so we parse embedded Relay/SJS JSON payloads
 * and OpenGraph / embed HTML tags directly on the user's device.
 */
object ThreadsExtractor {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private const val CRAWLER_UA =
        "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"

    private val SCRIPT_JSON_REGEX = Regex(
        """<script\b[^>]*?(?:data-sjs|type\s*=\s*["']application/json["'])[^>]*>([\s\S]*?)</script>""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val META_TAG_REGEX = Regex(
        """<meta\b[^>]+>""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val VIDEO_TAG_SRC_REGEX = Regex(
        """<(?:video|source)\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val JSON_VIDEO_URL_REGEX = Regex(
        """"video_versions"\s*:\s*\[([^\]]+)\]""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val RAW_MP4_IN_VIDEO_VERSIONS_REGEX = Regex(
        """"url"\s*:\s*"((?:https?:\\?/\\?/[^"]+?))"""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val SHORTCODE_REGEX = Regex("""/(?:post|t)/([A-Za-z0-9_-]+)""")
    private val USERNAME_REGEX = Regex("""/@([A-Za-z0-9._]+)""")

    fun extract(rawUrl: String): ExtractedThreadsMedia? {
        val cleanUrl = normalizeUrl(rawUrl)
        val shortcode = SHORTCODE_REGEX.find(cleanUrl)?.groupValues?.getOrNull(1)
        val urlUsername = USERNAME_REGEX.find(cleanUrl)?.groupValues?.getOrNull(1)

        val candidates = buildCandidateUrls(cleanUrl)
        val browserHeaders = mapOf(
            "User-Agent" to BROWSER_UA,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none"
        )
        val crawlerHeaders = mapOf(
            "User-Agent" to CRAWLER_UA,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9"
        )

        var fallbackMeta: HtmlMetaFallback? = null

        // Pass 1: Browser fetch against post URLs and /embed URLs
        for (candidate in candidates) {
            val res = HttpFetchUtils.fetchText(candidate, browserHeaders)
            if (res != null && res.statusCode in 200..299 && res.body.isNotEmpty()) {
                val parsed = parseHtml(res.body, shortcode, urlUsername)
                if (parsed != null) return parsed
                if (fallbackMeta == null) {
                    fallbackMeta = extractMetaFallback(res.body)
                }
            }
        }

        // Pass 2: Meta link-preview crawler UA often receives SSR og:video tags
        for (candidate in candidates.take(2)) {
            val res = HttpFetchUtils.fetchText(candidate, crawlerHeaders)
            if (res != null && res.statusCode in 200..299 && res.body.isNotEmpty()) {
                val parsed = parseHtml(res.body, shortcode, urlUsername, fallbackMeta)
                if (parsed != null) return parsed
            }
        }

        return null
    }

    internal fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return try {
            val uri = URI(trimmed)
            val scheme = if (uri.scheme.equals("http", ignoreCase = true)) "https" else (uri.scheme ?: "https")
            val host = uri.host ?: "www.threads.com"
            val path = (uri.path ?: "").trimEnd('/')
            "$scheme://$host$path"
        } catch (_: Exception) {
            trimmed.substringBefore('?').substringBefore('#').trimEnd('/')
        }
    }

    private fun buildCandidateUrls(cleanUrl: String): List<String> {
        val urls = linkedSetOf<String>()
        urls.add(cleanUrl)

        val altDomainUrl = when {
            cleanUrl.contains("threads.net", ignoreCase = true) ->
                cleanUrl.replace("threads.net", "threads.com", ignoreCase = true)
            cleanUrl.contains("threads.com", ignoreCase = true) ->
                cleanUrl.replace("threads.com", "threads.net", ignoreCase = true)
            else -> null
        }

        if (altDomainUrl != null) {
            urls.add(altDomainUrl)
        }

        if (!cleanUrl.endsWith("/embed", ignoreCase = true)) {
            urls.add("$cleanUrl/embed")
            if (altDomainUrl != null) {
                urls.add("$altDomainUrl/embed")
            }
        }

        return urls.toList()
    }

    private data class HtmlMetaFallback(
        val ogVideo: String?,
        val ogImage: String?,
        val ogTitle: String?,
        val ogDescription: String?
    )

    private data class JsonPostCandidate(
        val matchedShortcode: Boolean,
        val videoUrl: String,
        val caption: String?,
        val username: String?,
        val thumbnailUrl: String?
    )

    private fun parseHtml(
        html: String,
        shortcode: String?,
        urlUsername: String?,
        previousMeta: HtmlMetaFallback? = null
    ): ExtractedThreadsMedia? {
        val meta = extractMetaFallback(html)
        val mergedTitle = meta.ogTitle ?: meta.ogDescription ?: previousMeta?.ogTitle ?: previousMeta?.ogDescription
        val mergedThumb = meta.ogImage ?: previousMeta?.ogImage

        // 1. Parse embedded JSON blocks (<script data-sjs> / application/json)
        val candidates = mutableListOf<JsonPostCandidate>()
        for (match in SCRIPT_JSON_REGEX.findAll(html)) {
            val jsonText = match.groupValues[1].trim()
            if (!jsonText.contains("video_versions") && !jsonText.contains("video_url")) continue
            try {
                val root = JSONTokener(jsonText).nextValue()
                collectJsonCandidates(root, shortcode, candidates)
            } catch (_: Exception) {
                // Ignore malformed script chunks and continue
            }
        }

        val bestCandidate = candidates.firstOrNull { it.matchedShortcode } ?: candidates.firstOrNull()
        if (bestCandidate != null && isValidMediaUrl(bestCandidate.videoUrl)) {
            val author = bestCandidate.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                ?: urlUsername?.let { "@$it" }
                ?: "Threads"
            val title = bestCandidate.caption?.takeIf { it.isNotBlank() }
                ?: mergedTitle?.takeIf { it.isNotBlank() }
                ?: buildDefaultTitle(author, shortcode)

            return ExtractedThreadsMedia(
                videoUrl = bestCandidate.videoUrl,
                title = title,
                uploader = author,
                thumbnailUrl = bestCandidate.thumbnailUrl ?: mergedThumb,
                shortcode = shortcode
            )
        }

        // 2. Regex fallback on video_versions blocks inside HTML
        for (blockMatch in JSON_VIDEO_URL_REGEX.findAll(html)) {
            val urlMatch = RAW_MP4_IN_VIDEO_VERSIONS_REGEX.find(blockMatch.groupValues[1])
            val decoded = urlMatch?.groupValues?.getOrNull(1)?.let { HttpFetchUtils.unescapeUrl(it) }
            if (decoded != null && isValidMediaUrl(decoded)) {
                val author = urlUsername?.let { "@$it" } ?: "Threads"
                return ExtractedThreadsMedia(
                    videoUrl = decoded,
                    title = mergedTitle?.takeIf { it.isNotBlank() } ?: buildDefaultTitle(author, shortcode),
                    uploader = author,
                    thumbnailUrl = mergedThumb,
                    shortcode = shortcode
                )
            }
        }

        // 3. OpenGraph / <video> tag fallback
        val directHtmlVideo = meta.ogVideo ?: extractVideoTagUrl(html)
        if (directHtmlVideo != null && isValidMediaUrl(directHtmlVideo)) {
            val author = urlUsername?.let { "@$it" } ?: "Threads"
            return ExtractedThreadsMedia(
                videoUrl = directHtmlVideo,
                title = mergedTitle?.takeIf { it.isNotBlank() } ?: buildDefaultTitle(author, shortcode),
                uploader = author,
                thumbnailUrl = mergedThumb,
                shortcode = shortcode
            )
        }

        return null
    }

    private fun collectJsonCandidates(
        node: Any?,
        targetShortcode: String?,
        out: MutableList<JsonPostCandidate>
    ) {
        when (node) {
            is JSONObject -> {
                val nodeCode = node.optString("code", "")
                val matchesTarget = !targetShortcode.isNullOrBlank() && nodeCode == targetShortcode

                val directVideo = extractBestVideoVersion(node.optJSONArray("video_versions"))
                    ?: node.optString("video_url", "").takeIf { isValidMediaUrl(it) }
                        ?.let { HttpFetchUtils.unescapeUrl(it) }

                val carouselVideo = if (directVideo == null) {
                    extractFirstCarouselVideo(node.optJSONArray("carousel_media"))
                } else null

                val resolvedVideo = directVideo ?: carouselVideo
                if (resolvedVideo != null) {
                    val captionText = node.optJSONObject("caption")?.optString("text", "")
                        ?.takeIf { it.isNotBlank() }
                    val username = node.optJSONObject("user")?.optString("username", "")
                        ?.takeIf { it.isNotBlank() }
                    val thumb = extractBestImageVersion(node.optJSONObject("image_versions2")?.optJSONArray("candidates"))

                    out.add(
                        JsonPostCandidate(
                            matchedShortcode = matchesTarget,
                            videoUrl = resolvedVideo,
                            caption = captionText,
                            username = username,
                            thumbnailUrl = thumb
                        )
                    )
                }

                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    collectJsonCandidates(node.opt(key), targetShortcode, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectJsonCandidates(node.opt(i), targetShortcode, out)
                }
            }
        }
    }

    private fun extractFirstCarouselVideo(carousel: JSONArray?): String? {
        if (carousel == null) return null
        for (i in 0 until carousel.length()) {
            val item = carousel.optJSONObject(i) ?: continue
            val url = extractBestVideoVersion(item.optJSONArray("video_versions"))
                ?: item.optString("video_url", "").takeIf { isValidMediaUrl(it) }
                    ?.let { HttpFetchUtils.unescapeUrl(it) }
            if (url != null) return url
        }
        return null
    }

    private fun extractBestVideoVersion(versions: JSONArray?): String? {
        if (versions == null || versions.length() == 0) return null
        var bestUrl: String? = null
        var bestScore = -1L

        for (i in 0 until versions.length()) {
            val item = versions.optJSONObject(i) ?: continue
            val rawUrl = item.optString("url", "")
            val decoded = HttpFetchUtils.unescapeUrl(rawUrl)
            if (!isValidMediaUrl(decoded)) continue

            val w = item.optLong("width", 0L)
            val h = item.optLong("height", 0L)
            val score = if (w > 0 && h > 0) w * h else (versions.length() - i).toLong()
            if (score > bestScore) {
                bestScore = score
                bestUrl = decoded
            }
        }
        return bestUrl
    }

    private fun extractBestImageVersion(candidates: JSONArray?): String? {
        if (candidates == null || candidates.length() == 0) return null
        val first = candidates.optJSONObject(0) ?: return null
        val decoded = HttpFetchUtils.unescapeUrl(first.optString("url", ""))
        return decoded.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    private fun extractMetaFallback(html: String): HtmlMetaFallback {
        var ogVideo: String? = null
        var ogImage: String? = null
        var ogTitle: String? = null
        var ogDescription: String? = null

        for (tagMatch in META_TAG_REGEX.findAll(html)) {
            val tag = tagMatch.value
            val key = extractAttribute(tag, "property") ?: extractAttribute(tag, "name") ?: continue
            val content = extractAttribute(tag, "content")?.let { HttpFetchUtils.unescapeUrl(it) } ?: continue

            when (key.lowercase()) {
                "og:video:secure_url", "og:video", "twitter:player:stream" -> {
                    if (ogVideo == null && isValidMediaUrl(content)) {
                        ogVideo = content
                    }
                }
                "og:image", "twitter:image" -> {
                    if (ogImage == null && (content.startsWith("http://") || content.startsWith("https://"))) {
                        ogImage = content
                    }
                }
                "og:title" -> if (ogTitle == null) ogTitle = content
                "og:description", "description" -> if (ogDescription == null) ogDescription = content
            }
        }

        return HtmlMetaFallback(ogVideo, ogImage, ogTitle, ogDescription)
    }

    private fun extractVideoTagUrl(html: String): String? {
        for (match in VIDEO_TAG_SRC_REGEX.findAll(html)) {
            val url = HttpFetchUtils.unescapeUrl(match.groupValues[1])
            if (isValidMediaUrl(url)) return url
        }
        return null
    }

    private fun extractAttribute(tag: String, attrName: String): String? {
        val regex = Regex("""\b$attrName\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val match = regex.find(tag) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }.takeIf { it.isNotBlank() }
    }

    private fun isValidMediaUrl(url: String): Boolean {
        val lower = url.lowercase()
        return (lower.startsWith("https://") || lower.startsWith("http://")) &&
            !lower.endsWith(".html") &&
            !lower.contains("threads.net/@") &&
            !lower.contains("threads.com/@")
    }

    private fun buildDefaultTitle(author: String, shortcode: String?): String {
        return when {
            !shortcode.isNullOrBlank() -> "Threads $author ($shortcode)"
            else -> "Threads Video ($author)"
        }
    }
}
