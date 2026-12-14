package io.github.ehabshweiki.docsreader.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChromiumTest {
    @Test
    fun linuxDrawsOffscreenOthersInANativeWindow() {
        assertEquals(true, Chromium.offscreen("Linux", null))
        assertEquals(false, Chromium.offscreen("Windows 11", null))
        assertEquals(false, Chromium.offscreen("Mac OS X", null))
    }

    @Test
    fun overrideWinsAndNonsenseIsIgnored() {
        assertEquals(true, Chromium.offscreen("Windows 11", "true"))
        assertEquals(true, Chromium.offscreen("Windows 11", " TRUE "))
        assertEquals(false, Chromium.offscreen("Linux", "false"))
        assertEquals(true, Chromium.offscreen("Linux", "yes"))
        assertEquals(false, Chromium.offscreen("Windows 11", ""))
    }

    @Test
    fun firstRunIsAlwaysSkipped() {
        // بدونه يعلق Chromium 152 أو يخرج في أول تشغيل (ADR-0009)
        assertTrue("--no-first-run" in Chromium.SWITCHES)
        assertTrue("--disable-background-networking" in Chromium.SWITCHES)
    }
}
