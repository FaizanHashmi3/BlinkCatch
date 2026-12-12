package com.blinkcatch.app.utils

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI

data class ExtractedPinterestMedia(
    val canonicalUrl: String,
    val videoUrl: String?,
    val imageUrls: List<String>,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?
) {
    val isVideo: Boolean get() = !videoUrl.isNullOrBlank()
    val isPhoto: Boolean get() = !isVideo && imageUrls.isNotEmpty()
    val primaryUrl: String? get() = videoUrl ?: imageUrls.firstOrNull()
}

/**
 * Resolves pin.it short links and provides an on-device HTML fallback for
 * public Pinterest pins (video and single-photo pins). yt-dlp's Pinterest
 * extractor remains the primary path; this covers pins where its JSON
 * request is blocked or rate-limited (HTTP 403), and image-only pins that
 * yt-dlp cannot extract.
 */
object PinterestExtractor {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val BROWSER_HEADERS = mapOf(
        "User-Agent" to BROWSER_UA,
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    private val PIN_ID_REGEX = Regex("""/pin/(\d+)""", setOf(RegexOption.IGNORE_CASE))

    private val JSON_LD_REGEX = Regex(
        """<script\b[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>([\s\S]*?)</script>""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val META_TAG_REGEX = Regex(
        """<meta\b[^>]+>""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val PINIMG_SIZE_SEGMENT_REGEX = Regex(
        """^(https?://i\.pinimg\.com/)(?:\d+x\d*|originals)(/)""",
        setOf(RegexOption.IGNORE_CASE)
    )

    fun resolveCanonicalUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val host = UrlExtractor.extractHost(trimmed)
        val isShortLink = host == "pin.it" || host.endsWith(".pin.it")
        val resolved = if (isShortLink) {
            HttpFetchUtils.resolveRedirects(trimmed, BROWSER_HEADERS)
        } else {
            trimmed
        }
        return normalizeUrl(resolved)
    }

    /**
     * Converts any Pinterest pin URL (including country domains) to the
     * canonical https://www.pinterest.com/pin/<id>/ form and strips tracking.
     */
    internal fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        PIN_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { pinId ->
            return "https://www.pinterest.com/pin/$pinId/"
        }

        return try {
            val uri = URI(trimmed)
            val scheme = if (uri.scheme.equals("http", ignoreCase = true)) "https" else (uri.scheme ?: "https").lowercase()
            val host = (uri.host ?: "www.pinterest.com").lowercase()
            val path = (uri.path ?: "").trimEnd('/')
            "$scheme://$host$path"
        } catch (_: Exception) {
            trimmed.substringBefore('?').substringBefore('#').trimEnd('/')
        }
    }

    fun extract(rawUrl: String): ExtractedPinterestMedia? {
        val canonical = resolveCanonicalUrl(rawUrl)
        val res = HttpFetchUtils.fetchText(canonical, BROWSER_HEADERS) ?: return null
        if (res.statusCode !in 200..299 || res.body.isEmpty()) return null
        return parseHtml(canonical, res.body)
    }

    internal fun parseHtml(canonical: String, html: String): ExtractedPinterestMedia? {
        val jsonLd = extractJsonLd(html)
        val meta = extractMeta(html)

        val videoUrl = jsonLd.videoUrl ?: meta.ogVideo
        val hasVideoMarker = videoUrl != null || jsonLd.hasVideoObject || meta.ogVideo != null
        val photos = if (hasVideoMarker && videoUrl == null) {
            emptyList()
        } else {
            (jsonLd.imageUrls + listOfNotNull(meta.ogImage))
                .filterNot { isVideoThumbnail(it) }
                .distinct()
        }

        if (videoUrl == null && photos.isEmpty()) return null

        val title = (jsonLd.title ?: meta.ogTitle)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: if (videoUrl != null) "Pinterest Video" else "Pinterest Photo"

        return ExtractedPinterestMedia(
            canonicalUrl = canonical,
            videoUrl = videoUrl,
            imageUrls = photos,
            title = title,
            uploader = jsonLd.uploader?.takeIf { it.isNotBlank() } ?: "Pinterest",
            thumbnailUrl = jsonLd.thumbnailUrl ?: meta.ogImage ?: photos.firstOrNull()
        )
    }

    private data class JsonLdInfo(
        val videoUrl: String?,
        val imageUrls: List<String>,
        val title: String?,
        val uploader: String?,
        val thumbnailUrl: String?,
        val hasVideoObject: Boolean
    )

    private fun extractJsonLd(html: String): JsonLdInfo {
        var videoUrl: String? = null
        var title: String? = null
        var uploader: String? = null
        var thumbnailUrl: String? = null
        var hasVideoObject = false
        val imageUrls = LinkedHashSet<String>()

        for (match in JSON_LD_REGEX.findAll(html)) {
            val root = try {
                JSONTokener(match.groupValues[1]).nextValue()
            } catch (_: Exception) {
                continue
            }

            val objects = mutableListOf<JSONObject>()
            collectJsonObjects(root, objects)

            for (obj in objects) {
                val type = obj.optString("@type", "")
                val isVideoObject = type.contains("VideoObject", ignoreCase = true)
                val isSocialPost = type.contains("SocialMediaPosting", ignoreCase = true)

                if (isVideoObject) {
                    hasVideoObject = true
                    if (videoUrl == null) {
                        val candidate = HttpFetchUtils.unescapeUrl(obj.optString("contentUrl", ""))
                        if (isVideoUrl(candidate)) {
                            videoUrl = candidate
                        }
                    }
                    if (title == null) {
                        title = obj.optString("name", "").takeIf { it.isNotBlank() }
                    }
                    if (thumbnailUrl == null) {
                        thumbnailUrl = cleanImageUrl(obj.optString("thumbnailUrl", ""))
                    }
                    collectImageUrls(obj.opt("image"), imageUrls)
                }

                if (isSocialPost) {
                    if (title == null) {
                        title = obj.optString("headline", "").takeIf { it.isNotBlank() }
                    }
                    if (uploader == null) {
                        uploader = extractAuthor(obj)
                    }
                    collectImageUrls(obj.opt("image"), imageUrls)
                    if (thumbnailUrl == null) {
                        thumbnailUrl = imageUrls.firstOrNull()
                    }
                }
            }
        }

        return JsonLdInfo(
            videoUrl = videoUrl,
            imageUrls = imageUrls.toList(),
            title = title?.let { HttpFetchUtils.unescapeUrl(it) },
            uploader = uploader,
            thumbnailUrl = thumbnailUrl ?: imageUrls.firstOrNull(),
            hasVideoObject = hasVideoObject
        )
    }

    private fun collectJsonObjects(node: Any?, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                out.add(node)
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectJsonObjects(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectJsonObjects(node.opt(i), out)
                }
            }
        }
    }

    private fun collectImageUrls(node: Any?, out: MutableSet<String>) {
        when (node) {
            is String -> cleanImageUrl(node)?.let { out.add(it) }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectImageUrls(node.opt(i), out)
                }
            }
            is JSONObject -> {
                val candidate = node.optString("url", "")
                    .ifBlank { node.optString("contentUrl", "") }
                    .ifBlank { node.optString("thumbnailUrl", "") }
                cleanImageUrl(candidate)?.let { out.add(it) }
            }
        }
    }

    private fun extractAuthor(node: JSONObject): String? {
        return when (val author = node.opt("author")) {
            is JSONObject -> author.optString("name", "").takeIf { it.isNotBlank() }
            is JSONArray -> (0 until author.length()).firstNotNullOfOrNull { index ->
                (author.opt(index) as? JSONObject)
                    ?.optString("name", "")
                    ?.takeIf { it.isNotBlank() }
            }
            is String -> author.takeIf { it.isNotBlank() }
            else -> null
        }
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
                "og:video:secure_url", "og:video", "twitter:player:stream" -> {
                    if (ogVideo == null && isVideoUrl(content)) {
                        ogVideo = content
                    }
                }
                "og:image", "twitter:image" -> {
                    if (ogImage == null) {
                        ogImage = cleanImageUrl(content)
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

    private fun cleanImageUrl(raw: String): String? {
        val decoded = HttpFetchUtils.unescapeUrl(raw)
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        if (!decoded.startsWith("http://") && !decoded.startsWith("https://")) return null
        if (isVideoMediaUrl(decoded)) return null
        return PINIMG_SIZE_SEGMENT_REGEX.replace(decoded) { match ->
            "${match.groupValues[1]}originals${match.groupValues[2]}"
        }
    }

    private fun isVideoMediaUrl(url: String): Boolean {
        val lower = url.substringBefore('?').substringBefore('#').lowercase()
        return lower.endsWith(".mp4") ||
            lower.endsWith(".m3u8") ||
            lower.endsWith(".mpd") ||
            (lower.contains("pinimg.com/videos/") && !lower.contains("/thumbnails/"))
    }

    private fun isVideoThumbnail(url: String): Boolean {
        return url.contains("pinimg.com/videos/thumbnails/", ignoreCase = true)
    }

    private fun isVideoUrl(url: String): Boolean {
        val lower = url.lowercase()
        return (lower.startsWith("https://") || lower.startsWith("http://")) &&
            !lower.endsWith(".html") &&
            (
                lower.contains(".mp4") ||
                    lower.contains(".m3u8") ||
                    lower.contains(".mpd") ||
                    lower.contains("pinimg.com/videos/")
                )
    }
}
