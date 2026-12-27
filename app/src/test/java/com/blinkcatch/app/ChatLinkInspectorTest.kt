package com.blinkcatch.app

import com.blinkcatch.app.utils.ChatLinkInspector
import com.blinkcatch.app.utils.LinkCheck
import com.blinkcatch.app.utils.OpenGraphParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLinkInspectorTest {

    @Test
    fun inspect_acceptsHttpsAndSchemeLessLinks() {
        val withScheme = ChatLinkInspector.inspect("https://www.youtube.com/watch?v=abc123")
        val validWithScheme = withScheme as LinkCheck.Valid
        assertEquals("YouTube", validWithScheme.platform)
        assertEquals("https://www.youtube.com/watch?v=abc123", validWithScheme.cleanUrl)

        val schemeLess = ChatLinkInspector.inspect("youtube.com/watch?v=abc123")
        assertTrue(schemeLess is LinkCheck.Valid)
        assertEquals("https://youtube.com/watch?v=abc123", (schemeLess as LinkCheck.Valid).cleanUrl)
    }

    @Test
    fun inspect_detectsPinterestAndDirectImages() {
        val pinterest = ChatLinkInspector.inspect("https://in.pinterest.com/pin/502010689730735142/")
        assertTrue(pinterest is LinkCheck.Valid)
        val validPinterest = pinterest as LinkCheck.Valid
        assertTrue(validPinterest.isPinterest)
        assertFalse(validPinterest.isDirectImage)

        val image = ChatLinkInspector.inspect("https://example.com/photo.JPG?x=1")
        assertTrue(image is LinkCheck.Valid)
        assertTrue((image as LinkCheck.Valid).isDirectImage)
    }

    @Test
    fun inspect_rejectsBlankGarbageAndUnsafeSchemes() {
        assertTrue(ChatLinkInspector.inspect("   ") is LinkCheck.Invalid)
        assertTrue(ChatLinkInspector.inspect("no link here") is LinkCheck.Invalid)
        assertTrue(ChatLinkInspector.inspect("javascript:alert(1)") is LinkCheck.Invalid)
        assertTrue(ChatLinkInspector.inspect("file:///sdcard/secret.mp4") is LinkCheck.Invalid)
        assertTrue(ChatLinkInspector.inspect("https://user:pass@youtube.com/watch?v=x") is LinkCheck.Invalid)
    }

    @Test
    fun inspect_blocksDrmAndPaidPlatforms() {
        val netflix = ChatLinkInspector.inspect("https://www.netflix.com/watch/80100172")
        assertTrue(netflix is LinkCheck.Blocked)
        val blockedNetflix = netflix as LinkCheck.Blocked
        assertEquals("Netflix", blockedNetflix.platform)
        assertTrue(blockedNetflix.message.contains("DRM"))

        assertTrue(ChatLinkInspector.inspect("https://www.primevideo.com/detail/abc") is LinkCheck.Blocked)
        assertTrue(ChatLinkInspector.inspect("https://www.hotstar.com/in/movies/x/123") is LinkCheck.Blocked)
        assertTrue(ChatLinkInspector.inspect("https://open.spotify.com/track/abc") is LinkCheck.Blocked)
        assertTrue(ChatLinkInspector.inspect("https://music.apple.com/us/album/x/1") is LinkCheck.Blocked)
        assertTrue(ChatLinkInspector.inspect("https://www.udemy.com/course/x") is LinkCheck.Blocked)
    }

    @Test
    fun inspect_doesNotBlockRegularAmazonOrYoutube() {
        assertTrue(ChatLinkInspector.inspect("https://www.amazon.com/dp/B012345") is LinkCheck.Valid)
        assertTrue(ChatLinkInspector.inspect("https://www.youtube.com/watch?v=abc") is LinkCheck.Valid)
        assertTrue(ChatLinkInspector.inspect("https://www.instagram.com/reel/abc") is LinkCheck.Valid)
    }

    @Test
    fun inspect_extractsLinkFromAWholeShareMessage() {
        val shared = "Check out this reel! https://www.instagram.com/reel/C9xyz123/?igsh=abc via Instagram"
        val check = ChatLinkInspector.inspect(shared)
        assertTrue(check is LinkCheck.Valid)
        val valid = check as LinkCheck.Valid
        assertEquals("Instagram", valid.platform)
        assertEquals("https://www.instagram.com/reel/C9xyz123/?igsh=abc", valid.cleanUrl)
    }

    @Test
    fun inspect_rejectsLocalHosts() {
        assertTrue(ChatLinkInspector.inspect("http://localhost:8080/video.mp4") is LinkCheck.Invalid)
        assertTrue(ChatLinkInspector.inspect("http://192.168.1.5/media.mp4") is LinkCheck.Invalid)
        assertTrue(ChatLinkInspector.inspect("http://router.local/file.mp4") is LinkCheck.Invalid)
    }

    @Test
    fun openGraphParser_readsTitleImageAndSiteName() {
        val html = """
            <html><head>
              <title>Fallback title</title>
              <meta property="og:title" content="Real &amp; Nice Title">
              <meta property="og:image" content="/cover.jpg">
              <meta property="og:site_name" content="Example">
              <meta name="description" content="A description">
            </head></html>
        """.trimIndent()

        val preview = OpenGraphParser.parse(html, "https://example.com/watch/1")
        assertEquals("Real & Nice Title", preview.title)
        assertEquals("https://example.com/cover.jpg", preview.imageUrl)
        assertEquals("Example", preview.siteName)
        assertEquals("A description", preview.description)
    }

    @Test
    fun openGraphParser_fallsBackToDocumentTitle() {
        val preview = OpenGraphParser.parse("<html><head><title>  Plain   Title </title></head></html>")
        assertEquals("Plain Title", preview.title)
        assertNull(preview.imageUrl)
    }

    @Test
    fun openGraphParser_dropsSiteSuffixesAndPlaceholderTitles() {
        assertNull(OpenGraphParser.parse("<title>- YouTube</title>").title)
        assertNull(OpenGraphParser.parse("""<meta property="og:title" content="Instagram">""").title)
        assertEquals("Me at the zoo", OpenGraphParser.parse("<title>Me at the zoo - YouTube</title>").title)
        assertEquals("Cute cat", OpenGraphParser.parse("""<meta property="og:title" content="Cute cat | Pinterest">""").title)
    }

    @Test
    fun openGraphParser_ignoresDataUriImages() {
        val preview = OpenGraphParser.parse(
            """<meta property="og:image" content="data:image/png;base64,abc">"""
        )
        assertNull(preview.imageUrl)
    }
}
