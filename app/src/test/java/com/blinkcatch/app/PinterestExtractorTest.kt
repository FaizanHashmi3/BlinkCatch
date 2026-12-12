package com.blinkcatch.app

import com.blinkcatch.app.utils.PinterestExtractor
import org.junit.Assert.assertEquals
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
}
