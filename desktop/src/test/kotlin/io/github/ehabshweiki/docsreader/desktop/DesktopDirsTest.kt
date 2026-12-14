package io.github.ehabshweiki.docsreader.desktop

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DesktopDirsTest {
    @Test
    fun windowsUsesLocalAppData() {
        val dir = DesktopDirs.dataDir("Windows 11", mapOf("LOCALAPPDATA" to "C:\\Users\\u\\AppData\\Local", "APPDATA" to "C:\\Users\\u\\AppData\\Roaming"), "C:\\Users\\u")
        assertEquals(File("C:\\Users\\u\\AppData\\Local", "DocsRtlReader"), dir)
    }

    @Test
    fun windowsWithoutLocalAppDataFallsBackUnderHome() {
        val dir = DesktopDirs.dataDir("Windows 10", mapOf("LOCALAPPDATA" to " "), "C:\\Users\\u")
        assertEquals(File("C:\\Users\\u\\AppData\\Local", "DocsRtlReader"), dir)
    }

    @Test
    fun macUsesApplicationSupport() {
        assertEquals(File("/Users/u/Library/Application Support", "DocsRtlReader"), DesktopDirs.dataDir("Mac OS X", emptyMap(), "/Users/u"))
    }

    @Test
    fun linuxFollowsXdgDataHome() {
        assertEquals(File("/data/x", "docs-rtl-reader"), DesktopDirs.dataDir("Linux", mapOf("XDG_DATA_HOME" to "/data/x"), "/home/u"))
        assertEquals(File("/home/u/.local/share", "docs-rtl-reader"), DesktopDirs.dataDir("Linux", emptyMap(), "/home/u"))
    }

    @Test
    fun overrideWinsOnEverySystem() {
        val env = mapOf(DesktopDirs.OVERRIDE to "/portable/data", "LOCALAPPDATA" to "C:\\x", "XDG_DATA_HOME" to "/y")
        for (os in listOf("Windows 11", "Mac OS X", "Linux")) {
            assertEquals(os, File("/portable/data"), DesktopDirs.dataDir(os, env, "/home/u"))
        }
        // فارغ: كأنه غير موجود
        assertEquals(File("/home/u/.local/share", "docs-rtl-reader"), DesktopDirs.dataDir("Linux", mapOf(DesktopDirs.OVERRIDE to ""), "/home/u"))
    }

    @Test
    fun chromiumFilesLiveInsideTheDataDir() {
        val base = File("/d")
        assertEquals(File("/d/chromium"), DesktopDirs.chromium(base))
        assertEquals(File("/d/chromium-cache"), DesktopDirs.chromiumCache(base))
    }
}
