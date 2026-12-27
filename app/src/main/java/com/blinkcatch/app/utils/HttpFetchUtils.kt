package com.blinkcatch.app.utils

import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class HttpFetchResult(
    val finalUrl: String,
    val statusCode: Int,
    val body: String
)

object HttpFetchUtils {

    private const val DEFAULT_TIMEOUT_MS = 15_000
    private const val MAX_BODY_BYTES = 8 * 1024 * 1024 // 8 MB safety cap for HTML/JSON

    /**
     * Resolves HTTP 3xx redirects (including cross-protocol http -> https) and returns the final URL.
     */
    fun resolveRedirects(
        startUrl: String,
        headers: Map<String, String> = emptyMap(),
        maxRedirects: Int = 6
    ): String {
        var currentUrl = startUrl
        repeat(maxRedirects) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = DEFAULT_TIMEOUT_MS
                    readTimeout = DEFAULT_TIMEOUT_MS
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location") ?: return currentUrl
                    val nextUrl = URL(URL(currentUrl), location).toString()
                    if (nextUrl == currentUrl) return currentUrl
                    currentUrl = nextUrl
                } else {
                    return currentUrl
                }
            } catch (_: Exception) {
                return currentUrl
            } finally {
                connection?.disconnect()
            }
        }
        return currentUrl
    }

    /**
     * Fetches text content (HTML or JSON) following redirects manually so cross-scheme redirects succeed.
     */
    fun fetchText(
        startUrl: String,
        headers: Map<String, String> = emptyMap(),
        maxRedirects: Int = 6
    ): HttpFetchResult? {
        var currentUrl = startUrl
        repeat(maxRedirects + 1) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = DEFAULT_TIMEOUT_MS
                    readTimeout = DEFAULT_TIMEOUT_MS
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }

                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location") ?: return null
                    currentUrl = URL(URL(currentUrl), location).toString()
                } else if (code in 200..299) {
                    val body = connection.inputStream.buffered().use { input ->
                        val buffer = ByteArray(8192)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            total += read
                            if (total > MAX_BODY_BYTES) break
                            out.write(buffer, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                    return HttpFetchResult(currentUrl, code, body)
                } else {
                    return HttpFetchResult(currentUrl, code, "")
                }
            } catch (_: Exception) {
                return null
            } finally {
                connection?.disconnect()
            }
        }
        return null
    }

    /**
     * Streams a binary media file directly to [destinationFile] with percentage progress callbacks.
     */
    fun downloadBinaryFile(
        fileUrl: String,
        destinationFile: File,
        headers: Map<String, String> = emptyMap(),
        isCancelled: () -> Boolean = { false },
        onProgress: (Int) -> Unit
    ): Boolean {
        val partFile = File(destinationFile.parentFile, destinationFile.name + ".part")
        var currentUrl = fileUrl
        repeat(6) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location") ?: return false
                    currentUrl = URL(URL(currentUrl), location).toString()
                    return@repeat
                }
                if (code !in 200..299) {
                    return false
                }

                val totalBytes = connection.contentLengthLong
                var downloaded = 0L
                var lastPct = -1

                connection.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            if (isCancelled()) throw InterruptedException("cancelled")
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (partFile.length() <= 0L || (totalBytes > 0 && partFile.length() < totalBytes)) {
                    partFile.delete()
                    return false
                }
                destinationFile.delete()
                return partFile.renameTo(destinationFile)
            } catch (_: Exception) {
                partFile.delete()
                return false
            } finally {
                connection?.disconnect()
            }
        }
        return false
    }

    /**
     * Unescapes common HTML entities and JSON-escaped URL sequences.
     */
    fun unescapeUrl(raw: String): String {
        var result = raw.trim()
        if (result.isEmpty()) return result

        // JSON unicode / slash escapes
        result = result
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .replace("\\u003D", "=")
            .replace("\\u002F", "/")
            .replace("\\u002f", "/")

        // HTML entities
        result = result
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&#x2F;", "/")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

        return result
    }
}
