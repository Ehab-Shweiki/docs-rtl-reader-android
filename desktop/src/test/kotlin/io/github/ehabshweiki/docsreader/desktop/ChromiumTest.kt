package io.github.ehabshweiki.docsreader.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

    @Test
    fun startupRequestsToGoogleAreTurnedOff() {
        // ما ظهر في سجلّ شبكة Chromium عند بدئه: الساعة، وقاموس الإملاء (يمنعه أحد خيارات الخدمات)
        assertTrue("--disable-features=NetworkTimeServiceQuerying" in Chromium.SWITCHES)
        for (s in listOf("--disable-component-update", "--disable-sync", "--disable-default-apps", "--disable-field-trial-config")) {
            assertTrue(s, s in Chromium.SWITCHES)
        }
        // خيار واحد لكل اسم: Chromium يأخذ آخر قيمة لـ --disable-features فقط
        assertEquals(1, Chromium.SWITCHES.count { it.startsWith("--disable-features=") })
    }

    @Test
    fun textOutsideTheBasicPlaneCrossesToThePageAsEscapesWithTheSameMeaning() {
        // رمز تعبيري في JSON داخل JavaScript: نصفا زوجه \uXXXX، فلا يفسده JNI، ويقرؤه JSON كما هو
        val js = "window.viewer.find({\"q\":\"تحديث 🔄 الآن\"})"
        val safe = ChromiumViewer.bmpOnly(js)
        assertTrue(safe.none { it.isSurrogate() })
        assertEquals("window.viewer.find({\"q\":\"تحديث \\ud83d\\udd04 الآن\"})", safe)
        val json = safe.substringAfter("find(").removeSuffix(")")
        assertEquals("تحديث 🔄 الآن", Json.parseToJsonElement(json).jsonObject["q"]!!.jsonPrimitive.content)
        // بلا محرف خارجه: النص نفسه
        val plain = "open({\"a\":\"عربي\"})"
        assertTrue(ChromiumViewer.bmpOnly(plain) === plain)
    }

    @Test
    fun popupsAreWindowsAboveTheBrowserUnlessChosenOtherwise() {
        val old = System.getProperty(LAYERS_PROPERTY)
        try {
            System.clearProperty(LAYERS_PROPERTY)
            popupsAboveTheBrowser()
            assertEquals("WINDOW", System.getProperty(LAYERS_PROPERTY))
            // من يشغّله بـ -Dcompose.layers.type يبقى خياره
            System.setProperty(LAYERS_PROPERTY, "COMPONENT")
            popupsAboveTheBrowser()
            assertEquals("COMPONENT", System.getProperty(LAYERS_PROPERTY))
        } finally {
            if (old == null) System.clearProperty(LAYERS_PROPERTY) else System.setProperty(LAYERS_PROPERTY, old)
        }
    }
}
