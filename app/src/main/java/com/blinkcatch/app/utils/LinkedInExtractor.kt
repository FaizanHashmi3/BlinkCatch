package com.blinkcatch.app.utils

import org.json.JSONArray
import org.json.JSONTokener
import java.net.URI

data class ExtractedLinkedInMedia(
    val canonicalUrl: String,
    val videoUrl: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?
)

/**
 * Resolves lnkd.in shortlinks, cleans LinkedIn tracking parameters,
 * and provides an on-device HTML/data-sources fallback for public LinkedIn video posts.
 */
object LinkedInExtractor {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val TRACKING_PARAMS = setOf("utm_source", "utm_medium", "utm_campaign", "utm_content", "utm_term", "rcm", "trk")

    private val DATA_SOURCES_REGEX = Regex(
        """\bdata-sources\s*=\s*(?:"([^"]+)"|'([^']+)')""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val DMS_VIDEO_URL_REGEX = Regex(
        """https?:(?:\\/|/){2}dms\.licdn\.com/[^"'\s<>\\]+""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val META_TAG_REGEX = Regex("""<meta\b[^>]+>""", setOf(RegexOption.IGNORE_CASE))

    fun resolveCanonicalUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val host = UrlExtractor.extractHost(trimmed)
        val resolved = if (host == "lnkd.in") {
            HttpFetchUtils.resolveRedirects(
                trimmed,
                headers = mapOf("User-Agent" to BROWSER_UA)
            )
        } else {
            trimmed
        }
        return stripTrackingParams(resolved)
    }

    fun extract(rawUrl: String): ExtractedLinkedInMedia? {
        val canonical = resolveCanonicalUrl(rawUrl)
        val headers = mapOf(
            "User-Agent" to BROWSER_UA,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9"
        )
        val res = HttpFetchUtils.fetchText(canonical, headers) ?: return null
        if (res.statusCode !in 200..299 || res.body.isEmpty()) return null

        val html = res.body
        val meta = extractMeta(html)
        val videoUrl = extractFromDataSources(html)
            ?: meta.ogVideo
            ?: extractDmsVideoUrl(html)
            ?: return null

        return ExtractedLinkedInMedia(
            canonicalUrl = canonical,
            videoUrl = videoUrl,
            title = meta.ogTitle?.takeIf { it.isNotBlank() } ?: "LinkedIn Video",
            uploader = "LinkedIn",
            thumbnailUrl = meta.ogImage
        )
    }

    private fun stripTrackingParams(url: String): String {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme ?: return url
            val authority = uri.authority ?: return url
            val query = uri.rawQuery
            val base = "$scheme://$authority${uri.rawPath ?: ""}"
            if (query.isNullOrBlank()) {
                base
            } else {
                val filtered = query.split("&").filter { param ->
                    val key = param.substringBefore("=").lowercase()
                    key.isNotEmpty() && key !in TRACKING_PARAMS
                }
                if (filtered.isEmpty()) base else "$base?${filtered.joinToString("&")}"
            }
        } catch (_: Exception) {
            url
        }
    }

    private fun extractFromDataSources(html: String): String? {
        var bestUrl: String? = null
        var bestBitrate = -1L

        for (match in DATA_SOURCES_REGEX.findAll(html)) {
            val rawAttr = match.groupValues[1].ifEmpty { match.groupValues[2] }
            val decodedJson = HttpFetchUtils.unescapeUrl(rawAttr)
            try {
                val parsed = JSONTokener(decodedJson).nextValue()
                if (parsed is JSONArray) {
                    for (i in 0 until parsed.length()) {
                        val obj = parsed.optJSONObject(i) ?: continue
                        val src = HttpFetchUtils.unescapeUrl(obj.optString("src", ""))
                        if (!src.startsWith("http://") && !src.startsWith("https://")) continue
                        val bitrate = obj.optLong("data-bitrate", 0L)
                        if (bitrate > bestBitrate || bestUrl == null) {
                            bestBitrate = bitrate
                            bestUrl = src
                        }
                    }
                }
            } catch (_: Exception) {
                // Ignore malformed data-sources attribute
            }
        }
        return bestUrl
    }

    private fun extractDmsVideoUrl(html: String): String? {
        for (match in DMS_VIDEO_URL_REGEX.findAll(html)) {
            val candidate = HttpFetchUtils.unescapeUrl(match.value)
            val lower = candidate.lowercase()
            if (lower.contains(".mp4") || lower.contains(".m3u8") || lower.contains("playlist") || lower.contains("mp4")) {
                return candidate
            }
        }
        return null
    }

    private data class MetaInfo(
        val ogVideo: String?,
        val ogImage: String?,
        val ogTitle: String?
    )

    private fun extractMeta(html: String): MetaInfo {
        var ogVideo: String? = null
        var ogImage: String? = null
        var ogTitle: String? = null

        for (tagMatch in META_TAG_REGEX.findAll(html)) {
            val tag = tagMatch.value
            val key = extractAttribute(tag, "property") ?: extractAttribute(tag, "name") ?: continue
            val content = extractAttribute(tag, "content")?.let { HttpFetchUtils.unescapeUrl(it) } ?: continue

            when (key.lowercase()) {
                "og:video:secure_url", "og:video" -> {
                    if (ogVideo == null && (content.startsWith("http://") || content.startsWith("https://"))) {
                        ogVideo = content
                    }
                }
                "og:image" -> {
                    if (ogImage == null && (content.startsWith("http://") || content.startsWith("https://"))) {
                        ogImage = content
                    }
                }
                "og:title" -> if (ogTitle == null) ogTitle = content
            }
        }
        return MetaInfo(ogVideo, ogImage, ogTitle)
    }

    private fun extractAttribute(tag: String, attrName: String): String? {
        val regex = Regex("""\b$attrName\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val match = regex.find(tag) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }.takeIf { it.isNotBlank() }
    }
}
