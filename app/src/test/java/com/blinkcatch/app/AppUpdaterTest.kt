package com.blinkcatch.app

import com.blinkcatch.app.utils.AppUpdater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun isNewer_comparesVersionsNumerically() {
        assertTrue(AppUpdater.isNewer("1.2.0", "1.1.1"))
        assertTrue(AppUpdater.isNewer("v1.10.0", "1.9.9"))
        assertTrue(AppUpdater.isNewer("2.0", "1.99.99"))
        assertTrue(AppUpdater.isNewer("1.2.1", "1.2"))
    }

    @Test
    fun isNewer_isFalseForSameOrOlder() {
        assertFalse(AppUpdater.isNewer("1.2.0", "1.2.0"))
        assertFalse(AppUpdater.isNewer("v1.2.0", "1.2"))
        assertFalse(AppUpdater.isNewer("1.1.9", "1.2.0"))
        assertFalse(AppUpdater.isNewer("garbage", "1.0.0"))
    }
}
