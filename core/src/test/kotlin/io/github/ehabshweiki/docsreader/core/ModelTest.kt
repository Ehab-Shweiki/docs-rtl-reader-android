package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ModelTest {
    private val a = Location.File("r", "a.md")
    private val b = Location.File("r", "b.md")
    private val c = Location.Dir("r", "docs")

    @Test
    fun tabHistoryBehavesLikeBrowser() {
        var t = Tab.new("t1", Location.Home).push(a).push(b)
        assertEquals(b, t.location)
        assertTrue(t.canGoBack)
        t = t.withScroll(420)
        t = t.back()!!
        assertEquals(a, t.location)
        assertTrue(t.canGoForward)
        t = t.forward()!!
        assertEquals(420, t.current.scrollY)
        t = t.back()!!.push(c)
        assertEquals(listOf(Location.Home, a, c), t.entries.map { it.location })
        assertFalse(t.canGoForward)
        assertEquals(t, t.push(c)) // نفس الموضع لا يُكرَّر
        assertNull(Tab.new("x", a).back())
    }

    @Test
    fun workspaceTabs() {
        var w = Workspace().open(Tab.new("1", a))
        w = w.open(Tab.new("2", b))
        assertEquals("2", w.activeTab!!.id)
        w = w.open(Tab.new("3", c), activate = false)
        assertEquals(listOf("1", "2", "3"), w.tabs.map { it.id })
        assertEquals("2", w.activeTab!!.id)
        w = w.close("2")
        assertEquals("3", w.activeTab!!.id)
        w = w.select("1").close("3")
        assertEquals("1", w.activeTab!!.id)
        w = w.close("1")
        assertNull(w.activeTab)
    }

    @Test
    fun remoteIdentity() {
        assertEquals(RemoteIdentity("github.com", "owner", "repo"), RemoteIdentity.parse("https://github.com/owner/repo.git"))
        assertEquals(RemoteIdentity("github.com", "owner", "repo"), RemoteIdentity.parse("git@github.com:owner/repo.git"))
        assertEquals(RemoteIdentity("gitlab.com", "group/sub", "proj"), RemoteIdentity.parse("https://gitlab.com/group/sub/proj"))
        assertTrue(RemoteIdentity.parse("https://github.com/o/r")!!.isGitHub)
    }

    @Test
    fun stateRoundTrip() {
        val dir = Files.createTempDirectory("state").toFile()
        try {
            val store = StateStore(File(dir, "state.json"))
            val state = AppState(
                repos = listOf(RepoEntry("r", "repo", "https://github.com/o/r", "main", "r", addedAt = 1, remote = RemoteIdentity.parse("https://github.com/o/r"))),
                workspace = Workspace().open(Tab.new("t", Location.Home).push(a).push(Location.Diff("r", "a.md", baseRev = "abc"))),
                readMarks = mapOf(AppState.fileKey("r", "a.md") to ReadMark("c", "b", 5)),
                directions = mapOf(AppState.fileKey("r", "a.md") to TextDirection.RTL),
            )
            store.save(state)
            assertEquals(state, store.load())
            File(dir, "state.json").writeText("{broken")
            assertEquals(AppState(), store.load())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun fileKinds() {
        assertEquals(FileKind.MARKDOWN, FileKinds.kind("docs/A.MD") { true })
        assertEquals(FileKind.IMAGE, FileKinds.kind("x.svg") { false })
        assertEquals(FileKind.BINARY, FileKinds.kind("x.bin") { true })
        assertEquals(FileKind.CODE, FileKinds.kind("Makefile") { false })
        assertEquals("image/svg+xml", FileKinds.mimeType("a/b.svg"))
    }

    @Test
    fun repositoryUrlsAreNormalized() {
        assertEquals("https://github.com/owner/name", normalizeRepoUrl(" github.com/owner/name/ "))
        assertEquals("https://github.com/owner/name", normalizeRepoUrl("https://github.com/owner/name.git"))
        assertEquals("https://github.com/owner/name", normalizeRepoUrl("https://github.com/owner/name/tree/main/docs"))
        assertEquals("https://github.com/owner/name", normalizeRepoUrl("https://github.com/owner/name/blob/main/README.md#L3"))
        // صيغة SSH من GitHub تصير https ليعمل رمز الوصول
        assertEquals("https://github.com/owner/name", normalizeRepoUrl("git@github.com:owner/name.git"))
        assertEquals("https://github.com/owner/name", normalizeRepoUrl("ssh://git@github.com/owner/name"))
        // خوادم أخرى تبقى كما هي
        assertEquals("git@gitlab.com:group/sub/name.git", normalizeRepoUrl("git@gitlab.com:group/sub/name.git"))
        assertEquals("https://gitlab.com/group/sub/name", normalizeRepoUrl("gitlab.com/group/sub/name"))
        assertEquals("git://10.0.2.2/sample.git", normalizeRepoUrl("git://10.0.2.2/sample.git"))
        assertEquals("http://10.0.2.2:8099/team/handbook.git", normalizeRepoUrl("http://10.0.2.2:8099/team/handbook.git"))
    }
}
