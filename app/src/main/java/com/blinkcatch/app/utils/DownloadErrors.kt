package com.blinkcatch.app.utils

/**
 * Turns raw yt-dlp / network errors (often multi-line tracebacks) into one short sentence a
 * regular user can act on.
 */
object DownloadErrors {

    fun friendly(raw: String?, platform: String? = null): String {
        val text = raw.orEmpty()
        val lower = text.lowercase()
        val where = platform?.takeIf { it.isNotBlank() && it != "Web Video" }?.let { " on $it" } ?: ""

        return when {
            lower.contains("sign in to confirm") || lower.contains("not a bot") ->
                "YouTube is asking for a sign-in check right now. Try again in a few minutes or try another video."
            lower.contains("private") || lower.contains("login required") || lower.contains("log in") ||
                lower.contains("login_required") || lower.contains("requires authentication") ||
                lower.contains("cookies") ->
                "This post is private or needs a login$where, so it can't be downloaded."
            lower.contains("age") && (lower.contains("restricted") || lower.contains("confirm your age")) ->
                "This video is age-restricted and can't be downloaded without signing in."
            lower.contains("unsupported url") ->
                "This link isn't supported. Try a direct link to a video, reel, pin or post."
            lower.contains("video unavailable") || lower.contains("has been removed") ||
                lower.contains("does not exist") || lower.contains("404") || lower.contains("not found") ->
                "This media is unavailable — it may have been deleted or made private."
            lower.contains("no video") || lower.contains("no media") || lower.contains("there's no video") ->
                "There's no downloadable video in this post. If it's a photo, choose the Photo option."
            lower.contains("drm") ->
                "This media is DRM-protected and can't be downloaded."
            lower.contains("geo") && lower.contains("restrict") || lower.contains("not available in your country") ->
                "This media isn't available in your country."
            lower.contains("live event") || lower.contains("is live") || lower.contains("premieres in") ->
                "Live streams and upcoming premieres can't be downloaded until they finish."
            lower.contains("429") || lower.contains("too many requests") || lower.contains("rate limit") ->
                "The site is limiting requests right now. Wait a minute and try again."
            lower.contains("unable to resolve host") || lower.contains("timed out") || lower.contains("timeout") ||
                lower.contains("network is unreachable") || lower.contains("connection reset") ||
                lower.contains("failed to resolve") || lower.contains("getaddrinfo") ||
                lower.contains("unknownhost") ->
                "Network problem. Check your internet connection and try again."
            lower.contains("no space left") || lower.contains("enospc") ->
                "Your phone is out of storage. Free up some space and try again."
            lower.contains("permission denied") || lower.contains("eacces") ->
                "Lanv AI couldn't save to your Downloads folder. Allow storage access and try again."
            else ->
                "Couldn't download this link$where. It may be private or removed — try again or use another link."
        }
    }
}
