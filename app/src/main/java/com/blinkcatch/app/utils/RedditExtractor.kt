package com.blinkcatch.app.utils

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI

data class ExtractedRedditMedia(
    val canonicalUrl: String,
    val hlsUrl: String?,
    val dashUrl: String?,
    val fallbackUrl: String?,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val durationSeconds: Int
) {
    val bestStreamUrl: String?
        get() = hlsUrl ?: dashUrl ?: fallbackUrl

    val isAdaptivePlaylist: Boolean
        get() = !hlsUrl.isNullOrBlank() || !dashUrl.isNullOrBlank()
}

/**
 * Resolves Reddit mobile share URLs (/s/..., redd.it/..., bare v.redd.it/...)
 * and provides a JSON API fallback when yt-dlp encounters HTTP 403 or redirect issues.
 */
object RedditExtractor {

    private const val REDDIT_UA = "android:com.blinkcatch.app:v1.0.0 (by /u/fyez_ai_app)"

    private val TRACKING_PARAMS = setOf("utm_source", "utm_medium", "utm_name", "utm_term", "utm_content", "share_id", "rdt", "ref", "ref_source")

    /**
     * Expands shortened /s/, redd.it, and bare v.redd.it links to canonical /comments/<id>/... URLs.
     */
    fun resolveCanonicalUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val host = UrlExtractor.extractHost(trimmed)
        val needsRedirectResolution = trimmed.contains("/s/", ignoreCase = true) ||
            host == "redd.it" ||
            (host == "v.redd.it" && !trimmed.contains(".mp4") && !trimmed.contains(".m3u8") && !trimmed.contains(".mpd"))

        val resolved = if (needsRedirectResolution) {
            HttpFetchUtils.resolveRedirects(
                trimmed,
                headers = mapOf(
                    "User-Agent" to REDDIT_UA,
                    "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                )
            )
        } else {
            trimmed
        }

        return stripTrackingParams(resolved)
    }

    fun extract(rawUrl: String): ExtractedRedditMedia? {
        val canonical = resolveCanonicalUrl(rawUrl)
        val jsonCandidates = buildJsonEndpoints(canonical)
        val headers = mapOf(
            "User-Agent" to REDDIT_UA,
            "Accept" to "application/json"
        )

        for (endpoint in jsonCandidates) {
            val res = HttpFetchUtils.fetchText(endpoint, headers)
            if (res != null && res.statusCode in 200..299 && res.body.isNotEmpty()) {
                val parsed = parsePostJson(res.body, canonical)
                if (parsed != null && parsed.bestStreamUrl != null) {
                    return parsed
                }
            }
        }
        return null
    }

    private fun stripTrackingParams(url: String): String {
        return try {
            val uri = URI(url)
            val query = uri.rawQuery
            if (query.isNullOrBlank()) {
                url
            } else {
                val filtered = query.split("&").filter { param ->
                    val key = param.substringBefore("=").lowercase()
                    key.isNotEmpty() && key !in TRACKING_PARAMS
                }
                val scheme = uri.scheme ?: return url
                val authority = uri.authority ?: return url
                val base = "$scheme://$authority${uri.rawPath ?: ""}"
                if (filtered.isEmpty()) base else "$base?${filtered.joinToString("&")}"
            }
        } catch (_: Exception) {
            url
        }
    }

    private fun buildJsonEndpoints(canonicalUrl: String): List<String> {
        val base = canonicalUrl.substringBefore('?').substringBefore('#').trimEnd('/')
        if (!base.contains("reddit.com", ignoreCase = true)) {
            return emptyList()
        }

        val endpoints = linkedSetOf<String>()
        endpoints.add("$base.json?raw_json=1")

        val oldRedditBase = try {
            val uri = URI(base)
            "https://old.reddit.com${uri.rawPath ?: ""}"
        } catch (_: Exception) {
            null
        }
        if (oldRedditBase != null && oldRedditBase != base) {
            endpoints.add("$oldRedditBase.json?raw_json=1")
        }

        return endpoints.toList()
    }

    private fun parsePostJson(jsonText: String, canonicalUrl: String): ExtractedRedditMedia? {
        return try {
            val root = JSONTokener(jsonText).nextValue()
            val listing = when (root) {
                is JSONArray -> root.optJSONObject(0)
                is JSONObject -> root
                else -> null
            } ?: return null

            val postData = listing.optJSONObject("data")
                ?.optJSONArray("children")
                ?.optJSONObject(0)
                ?.optJSONObject("data")
                ?: return null

            val title = postData.optString("title", "Reddit Video").ifBlank { "Reddit Video" }
            val author = postData.optString("author", "")
            val subreddit = postData.optString("subreddit_name_prefixed", "")
            val uploader = listOfNotNull(
                author.takeIf { it.isNotBlank() && it != "[deleted]" }?.let { "u/$it" },
                subreddit.takeIf { it.isNotBlank() }
            ).joinToString(" • ").ifBlank { "Reddit" }

            val thumbnail = extractThumbnail(postData)

            val redditVideo = findRedditVideoObject(postData)
            if (redditVideo != null) {
                val hls = HttpFetchUtils.unescapeUrl(redditVideo.optString("hls_url", "")).takeIf { it.startsWith("http") }
                val dash = HttpFetchUtils.unescapeUrl(redditVideo.optString("dash_url", "")).takeIf { it.startsWith("http") }
                val fallback = HttpFetchUtils.unescapeUrl(redditVideo.optString("fallback_url", "")).takeIf { it.startsWith("http") }
                val duration = redditVideo.optInt("duration", 0)

                return ExtractedRedditMedia(
                    canonicalUrl = canonicalUrl,
                    hlsUrl = hls,
                    dashUrl = dash,
                    fallbackUrl = fallback,
                    title = title,
                    uploader = uploader,
                    thumbnailUrl = thumbnail,
                    durationSeconds = duration
                )
            }

            // Fallback for direct mp4/gifv links attached to Reddit posts
            val destUrl = postData.optString("url_overridden_by_dest", "")
                .ifBlank { postData.optString("url", "") }
            val directVideoUrl = when {
                destUrl.endsWith(".mp4", ignoreCase = true) -> destUrl
                destUrl.endsWith(".gifv", ignoreCase = true) -> destUrl.dropLast(5) + ".mp4"
                else -> null
            }

            if (directVideoUrl != null) {
                return ExtractedRedditMedia(
                    canonicalUrl = canonicalUrl,
                    hlsUrl = null,
                    dashUrl = null,
                    fallbackUrl = directVideoUrl,
                    title = title,
                    uploader = uploader,
                    thumbnailUrl = thumbnail,
                    durationSeconds = 0
                )
            }

            null
        } catch (_: Exception) {
            null
        }
    }

    private fun findRedditVideoObject(postData: JSONObject): JSONObject? {
        postData.optJSONObject("secure_media")?.optJSONObject("reddit_video")?.let { return it }
        postData.optJSONObject("media")?.optJSONObject("reddit_video")?.let { return it }

        val crossposts = postData.optJSONArray("crosspost_parent_list")
        if (crossposts != null && crossposts.length() > 0) {
            val parent = crossposts.optJSONObject(0)
            parent?.optJSONObject("secure_media")?.optJSONObject("reddit_video")?.let { return it }
            parent?.optJSONObject("media")?.optJSONObject("reddit_video")?.let { return it }
        }

        postData.optJSONObject("preview")?.optJSONObject("reddit_video_preview")?.let { return it }
        return null
    }

    private fun extractThumbnail(postData: JSONObject): String? {
        val previewThumb = postData.optJSONObject("preview")
            ?.optJSONArray("images")
            ?.optJSONObject(0)
            ?.optJSONObject("source")
            ?.optString("url", "")
            ?.let { HttpFetchUtils.unescapeUrl(it) }
            ?.takeIf { it.startsWith("http") }

        if (previewThumb != null) return previewThumb

        val thumb = postData.optString("thumbnail", "")
        return thumb.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }
}
