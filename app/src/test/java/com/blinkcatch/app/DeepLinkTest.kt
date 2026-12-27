package com.blinkcatch.app

import com.blinkcatch.app.utils.DeepLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URLEncoder

class DeepLinkTest {

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    @Test
    fun parse_readsUrlAndQualityFromWebsiteHandOff() {
        val link = "https://www.instagram.com/reel/C9xyz123/?igsh=abc&x=1"
        val request = DeepLink.parse("lanvai://download?url=${enc(link)}&quality=720p")!!
        assertEquals(link, request.url)
        assertEquals("720p", request.quality)
    }

    @Test
    fun parse_acceptsMissingOrUnknownQuality() {
        val link = "https://youtu.be/dQw4w9WgXcQ"
        assertNull(DeepLink.parse("lanvai://download?url=${enc(link)}")!!.quality)
        assertNull(DeepLink.parse("lanvai://download?url=${enc(link)}&quality=8k")!!.quality)
        assertEquals("audio", DeepLink.parse("lanvai://download?url=${enc(link)}&quality=AUDIO")!!.quality)
    }

    @Test
    fun parse_rejectsForeignSchemesHostsAndEmptyLinks() {
        assertNull(DeepLink.parse(null))
        assertNull(DeepLink.parse(""))
        assertNull(DeepLink.parse("https://download?url=x"))
        assertNull(DeepLink.parse("lanvai://other?url=https%3A%2F%2Fyoutu.be%2Fx"))
        assertNull(DeepLink.parse("lanvai://download?quality=720p"))
        assertNull(DeepLink.parse("lanvai://download?url="))
        assertNull(DeepLink.parse("not a uri at all %%%"))
    }
}
