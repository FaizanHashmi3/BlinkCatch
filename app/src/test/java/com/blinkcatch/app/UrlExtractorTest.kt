package com.blinkcatch.app

import com.blinkcatch.app.utils.UrlExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlExtractorTest {

    @Test
    fun extractUrl_stripsTrailingPunctuationAndSurroundingText() {
        val text = "Look at this post https://www.reddit.com/r/videos/s/AbC123XyZ! Amazing"
        assertEquals("https://www.reddit.com/r/videos/s/AbC123XyZ", UrlExtractor.extractUrl(text))
    }

    @Test
    fun extractUrl_handlesThreadsQueryParams() {
        val text = "https://www.threads.com/@zuck/post/DLxyz123?xmt=AQF0abc_123"
        assertEquals(text, UrlExtractor.extractUrl(text))
    }

    @Test
    fun extractUrl_returnsNullOnBlankOrInvalidText() {
        assertNull(UrlExtractor.extractUrl("no url here"))
        assertNull(UrlExtractor.extractUrl("   "))
        assertNull(UrlExtractor.extractUrl(null))
    }

    @Test
    fun getPlatformName_identifiesRedditAndThreadsVariants() {
        assertEquals("Reddit", UrlExtractor.getPlatformName("https://www.reddit.com/r/kotlin/s/12345"))
        assertEquals("Reddit", UrlExtractor.getPlatformName("https://old.reddit.com/r/videos/comments/abc123/test/"))
        assertEquals("Reddit", UrlExtractor.getPlatformName("https://redd.it/abc123"))
        assertEquals("Reddit", UrlExtractor.getPlatformName("https://v.redd.it/xyz789"))

        assertEquals("Threads", UrlExtractor.getPlatformName("https://www.threads.net/@user/post/C9abc"))
        assertEquals("Threads", UrlExtractor.getPlatformName("https://www.threads.com/@user/post/D1xyz?xmt=123"))
        assertEquals("Threads", UrlExtractor.getPlatformName("https://threads.net/t/C9abc"))

        assertEquals("LinkedIn", UrlExtractor.getPlatformName("https://www.linkedin.com/posts/user_activity-123456"))
        assertEquals("LinkedIn", UrlExtractor.getPlatformName("https://www.linkedin.com/feed/update/urn:li:activity:123456"))
        assertEquals("LinkedIn", UrlExtractor.getPlatformName("https://lnkd.in/abc123"))
    }

    @Test
    fun getPlatformName_identifiesPinterestVariants() {
        assertEquals("Pinterest", UrlExtractor.getPlatformName("https://www.pinterest.com/pin/664281013778109217/"))
        assertEquals("Pinterest", UrlExtractor.getPlatformName("https://in.pinterest.com/pin/123456789/"))
        assertEquals("Pinterest", UrlExtractor.getPlatformName("https://www.pinterest.co.uk/pin/123456789/"))
        assertEquals("Pinterest", UrlExtractor.getPlatformName("https://pin.it/4CVodSq"))

        assertTrue(UrlExtractor.isPinterestUrl("https://pinterest.com/pin/123"))
        assertFalse(UrlExtractor.isPinterestUrl("https://example.com/pinterest.com"))
        assertFalse(UrlExtractor.isPinterestUrl("https://notpinterest.com/pin/123"))
    }

    @Test
    fun getPlatformName_preservesExistingPlatformsAndDoesNotFalsePositive() {
        assertEquals("YouTube", UrlExtractor.getPlatformName("https://youtu.be/abc123"))
        assertEquals("Instagram", UrlExtractor.getPlatformName("https://www.instagram.com/reel/xyz/"))
        assertEquals("X (Twitter)", UrlExtractor.getPlatformName("https://x.com/user/status/123"))
        assertEquals("TikTok", UrlExtractor.getPlatformName("https://www.tiktok.com/@user/video/123"))
        assertEquals("Facebook", UrlExtractor.getPlatformName("https://fb.watch/abc/"))
        assertEquals("Web Video", UrlExtractor.getPlatformName("https://example.com/reddit/threads/video.mp4"))

        assertFalse(UrlExtractor.isRedditUrl("https://example.com/reddit.com"))
        assertFalse(UrlExtractor.isThreadsUrl("https://example.com/threads.net"))
        assertTrue(UrlExtractor.isThreadsUrl("https://www.threads.com/@meta/post/123"))
    }

    @Test
    fun sanitizeFileName_cleansUnsafeCharacters() {
        val clean = UrlExtractor.sanitizeFileName("Cool/Video: #1? *Test* | 2026")
        assertFalse(clean.contains("/"))
        assertFalse(clean.contains(":"))
        assertFalse(clean.contains("*"))
        assertFalse(clean.contains("?"))
        assertTrue(clean.isNotBlank())
    }
}
