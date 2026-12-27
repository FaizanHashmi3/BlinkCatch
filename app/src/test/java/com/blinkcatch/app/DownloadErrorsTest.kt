package com.blinkcatch.app

import com.blinkcatch.app.utils.DownloadErrors
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadErrorsTest {

    private fun assertMentions(raw: String?, expected: String) {
        val message = DownloadErrors.friendly(raw, "Instagram")
        assertTrue("'$message' should mention '$expected'", message.contains(expected, ignoreCase = true))
        assertTrue("message must be a single short line: $message", !message.contains('\n') && message.length < 160)
    }

    @Test
    fun mapsCommonYtDlpFailuresToPlainLanguage() {
        assertMentions("ERROR: [Instagram] C9x: Requested content is not available, rate-limit reached or login required", "private")
        assertMentions("ERROR: [youtube] abc: Sign in to confirm you're not a bot", "sign-in check")
        assertMentions("ERROR: Unsupported URL: https://example.com/page", "isn't supported")
        assertMentions("ERROR: [youtube] abc: Video unavailable", "unavailable")
        assertMentions("ERROR: [instagram] There's no video in this post", "photo")
        assertMentions("HTTP Error 429: Too Many Requests", "limiting")
        assertMentions("java.net.UnknownHostException: Unable to resolve host \"www.youtube.com\"", "internet")
        assertMentions("OSError: [Errno 28] No space left on device", "storage")
    }

    @Test
    fun fallsBackToGenericMessageWithoutLeakingTracebacks() {
        val message = DownloadErrors.friendly("Traceback (most recent call last):\n  File \"x.py\" line 1\nKeyError: 'foo'", "TikTok")
        assertTrue(message.contains("TikTok"))
        assertTrue(!message.contains("Traceback"))
        assertTrue(DownloadErrors.friendly(null).isNotBlank())
    }
}
