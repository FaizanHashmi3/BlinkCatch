package com.blinkcatch.app

import com.blinkcatch.app.utils.PinterestExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinterestExtractorTest {

    @Test
    fun normalizeUrl_canonicalizesPinUrlsAndStripsTracking() {
        assertEquals(
            "https://www.pinterest.com/pin/664281013778109217/",
            PinterestExtractor.normalizeUrl("https://www.pinterest.com/pin/664281013778109217/?utm_source=share")
        )
        assertEquals(
            "https://www.pinterest.com/pin/123456789/",
            PinterestExtractor.normalizeUrl("https://in.pinterest.com/pin/123456789/")
        )
        assertEquals(
            "https://www.pinterest.com/pin/123456789/",
            PinterestExtractor.normalizeUrl("https://www.pinterest.co.uk/pin/123456789/sent/")
        )
        assertEquals(
            "https://www.pinterest.com/pin/123456789/",
            PinterestExtractor.normalizeUrl("http://pinterest.com/pin/123456789/")
        )
    }

    @Test
    fun normalizeUrl_keepsShortLinksAndBoardPaths() {
        assertEquals(
            "https://pin.it/4CVodSq",
            PinterestExtractor.normalizeUrl("https://pin.it/4CVodSq")
        )
        assertEquals(
            "https://www.pinterest.com/someuser/board-name",
            PinterestExtractor.normalizeUrl("https://www.pinterest.com/someuser/board-name/?utm_source=share")
        )
    }

    @Test
    fun parseHtml_extractsPhotoPinAtOriginalResolution() {
        val html = """
            <meta property="og:title" content="Nature &amp; Travel">
            <meta property="og:image" content="https://i.pinimg.com/736x/ab/cd/ef/abcdef.jpg">
        """.trimIndent()

        val media = PinterestExtractor.parseHtml("https://www.pinterest.com/pin/123/", html)

        assertTrue(media?.isPhoto == true)
        assertFalse(media?.isVideo ?: true)
        assertEquals("Nature & Travel", media?.title)
        assertEquals(
            "https://i.pinimg.com/originals/ab/cd/ef/abcdef.jpg",
            media?.imageUrls?.firstOrNull()
        )
    }

    @Test
    fun parseHtml_extractsVideoPinAndKeepsThumbnail() {
        val html = """
            <meta property="og:title" content="Origami Clip">
            <meta property="og:video" content="https://v1.pinimg.com/videos/mc/720p/ab.mp4">
            <meta property="og:image" content="https://i.pinimg.com/videos/thumbnails/originals/ab.jpg">
        """.trimIndent()

        val media = PinterestExtractor.parseHtml("https://www.pinterest.com/pin/123/", html)

        assertTrue(media?.isVideo == true)
        assertFalse(media?.isPhoto ?: true)
        assertEquals("https://v1.pinimg.com/videos/mc/720p/ab.mp4", media?.videoUrl)
        assertEquals(
            "https://i.pinimg.com/videos/thumbnails/originals/ab.jpg",
            media?.thumbnailUrl
        )
    }

    @Test
    fun parseHtml_doesNotTreatLoneVideoThumbnailAsPhoto() {
        val html = """
            <meta property="og:image" content="https://i.pinimg.com/videos/thumbnails/originals/ab.jpg">
        """.trimIndent()

        assertNull(PinterestExtractor.parseHtml("https://www.pinterest.com/pin/123/", html))
    }
}
