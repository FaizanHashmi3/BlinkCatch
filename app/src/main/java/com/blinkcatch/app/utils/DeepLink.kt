package com.blinkcatch.app.utils

import java.net.URI
import java.net.URLDecoder

data class DeepLinkRequest(val url: String, val quality: String?)

/**
 * Parses links the website hands to the app: lanvai://download?url=<encoded link>&quality=720p
 */
object DeepLink {

    const val SCHEME = "lanvai"
    const val HOST = "download"

    private val QUALITIES = setOf("1080p", "720p", "480p", "audio", "photo")

    fun parse(raw: String?): DeepLinkRequest? {
        if (raw.isNullOrBlank()) return null
        val uri = try {
            URI(raw.trim())
        } catch (_: Exception) {
            return null
        }
        if (!uri.scheme.equals(SCHEME, ignoreCase = true) || !uri.host.equals(HOST, ignoreCase = true)) {
            return null
        }

        val params = uri.rawQuery.orEmpty()
            .split('&')
            .mapNotNull { pair ->
                val key = pair.substringBefore('=', "")
                if (key.isBlank()) return@mapNotNull null
                val value = pair.substringAfter('=', "")
                key to runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
            }
            .toMap()

        val url = params["url"]?.trim()?.takeIf { it.isNotBlank() && it.length <= 4096 } ?: return null
        val quality = params["quality"]?.lowercase()?.takeIf { it in QUALITIES }
        return DeepLinkRequest(url, quality)
    }
}
