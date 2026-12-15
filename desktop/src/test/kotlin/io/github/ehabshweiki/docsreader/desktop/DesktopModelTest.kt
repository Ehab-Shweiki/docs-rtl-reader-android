package io.github.ehabshweiki.docsreader.desktop

import org.junit.Assert.assertFalse
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import io.github.ehabshweiki.docsreader.core.RepoStorage
import io.github.ehabshweiki.docsreader.core.LocalFiles
import io.github.ehabshweiki.docsreader.core.TreeFile
import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.ReadMark
import io.github.ehabshweiki.docsreader.core.SearchOptions
import io.github.ehabshweiki.docsreader.core.StateStore
import io.github.ehabshweiki.docsreader.core.TreeEntry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset

/**
 * نموذج سطح المكتب دون نافذة ولا Chromium: يستنسخ مستودعاً حقيقياً من القرص، ثم السجلّ والرجوع والتقدّم
 * ومقارنة ملفين و«تغيّر منذ قرأته» كما يطلبها شريط العارض ولوحة السجلّ.
 */
class DesktopModelTest {
    private lateinit var tmp: File
    private lateinit var source: Git
    private lateinit var base: File
    private var time = 1_700_000_000L
    private val commits = mutableListOf<String>()

    @Before
    fun setUp() {
        // تحميل GitRepo يركّب قارئ النظام الآمن، فلا يقرأ JGit إعداد git العام للجهاز (gpg.format مثلاً)
        GitRepo.Companion
        tmp = Files.createTempDirectory("desktop-model").toFile()
        source = Git.init().setDirectory(File(tmp, "src")).setInitialBranch("main").call()
        write("README.md", "# أهلاً\n\nسطر أول.\n")
        write("docs/guide.md", "# دليل\n")
        commit("one")
        write("README.md", "# أهلاً\n\nسطر أول معدّل.\n")
        commit("two")
        write("docs/guide.md", "# دليل\n\nفقرة.\n")
        commit("three")
        base = File(tmp, "data")
    }

    @After
    fun tearDown() {
        source.close()
        tmp.deleteRecursively()
    }

    private fun write(path: String, text: String) {
        File(tmp, "src/$path").apply { parentFile.mkdirs() }.writeText(text)
    }

    private fun commit(message: String) {
        source.add().addFilepattern(".").call()
        val who = PersonIdent("T", "t@example.com", Instant.ofEpochSecond(time++), ZoneOffset.UTC)
        commits += source.commit().setMessage(message).setAuthor(who).setCommitter(who).call().name
    }

    private fun added(): DesktopModel = DesktopModel(base).also { m ->
        // كما في Smoke: file:///C:/… في ويندوز، وfile:///tmp/… في لينكس
        val path = File(tmp, "src").absoluteFile.invariantSeparatorsPath
        runBlocking { m.add("file://" + if (path.startsWith("/")) path else "/$path") }
        assertNull(m.message, m.message)
    }

    @Test
    fun aClonedRepositoryOpensItsReadme() {
        val m = added()
        assertEquals("main", m.selected!!.branch)
        assertEquals(Location.File(m.selectedId!!, "README.md"), m.location)
        assertEquals("README.md", m.shownPath)
        assertEquals(listOf("docs", "README.md"), m.entries.map { it.name })
    }

    @Test
    fun historyChangesComparesWithTheCommitBelowAndBackAndForwardWalkTheTab() {
        val m = added()
        m.toggleHistory()
        // الملف تغيّر في commit واحد بعد إنشائه: السجلّ two ثم one
        assertEquals(listOf(commits[1], commits[0]), m.history.map { it.commit.id })
        m.historyChanges(m.history[0])
        val diff = m.location as Location.Diff
        assertEquals(commits[1], diff.rev)
        assertEquals(commits[0], diff.baseRev)
        assertEquals("README.md", diff.basePath)
        assertEquals(commits[0].take(7), diff.baseLabel)
        // السجلّ يتبع المعروض: سجلّ README من النسخة two
        assertEquals(commits[1], m.history.first().commit.id)

        m.back()
        assertEquals("README.md", (m.location as Location.File).path)
        m.forward()
        assertEquals(diff, m.location)
        m.forward()
        assertEquals(diff, m.location)
    }

    @Test
    fun aScrollMessageIsKeptInTheTabSoBackReturnsToIt() {
        val m = added()
        m.onMessage(buildJsonObject { put("type", "scroll"); put("y", 420) })
        m.open("docs/guide.md")
        assertEquals(0, m.tab!!.current.scrollY)
        m.back()
        assertEquals(420, m.tab!!.current.scrollY)
    }

    @Test
    fun comparingTwoFilesWaitsForTheSecondThenSwaps() {
        val m = added()
        m.startCompare()
        assertNotNull(m.comparing)
        m.enter(TreeEntry("docs", "docs", EntryKind.DIR))
        assertEquals("docs", m.dir)
        // في انتظار الملف الآخر: النقر على ملف يُكمل المقارنة ولا يفتحه
        m.enter(m.entries.single { it.name == "guide.md" })
        assertNull(m.comparing)
        val diff = m.location as Location.Diff
        assertEquals("README.md", diff.path)
        assertEquals("docs/guide.md", diff.basePath)

        m.swap()
        val swapped = m.location as Location.Diff
        assertEquals("docs/guide.md", swapped.path)
        assertEquals("README.md", swapped.basePath)
    }

    @Test
    fun comparingAFileWithItselfIsRefused() {
        val m = added()
        val before = m.location
        m.startCompare()
        m.finishCompare("README.md")
        assertEquals(before, m.location)
        assertTrue(m.message!!.contains("الملف نفسه"))
    }

    @Test
    fun anUpdateRedrawsTheFileAndOffersWhatChangedSinceItWasRead() {
        val m = added()
        val id = m.selectedId!!
        fun spec() = DesktopRequests.build(m.state, m.selected!!, m.repoForId(id)!!, m.location!!)!!
        m.shown(spec())
        assertNull(m.sinceRead)

        runBlocking { m.update() }
        assertEquals("src: المستودع محدَّث.", m.message)
        assertEquals(0, m.revision)

        write("README.md", "# أهلاً\n\nسطر ثالث.\n")
        commit("four")
        runBlocking { m.update() }
        assertEquals("src: تغيّر 1 ملفاً.", m.message)
        assertEquals(1, m.revision)
        assertEquals(commits[3], m.selected!!.lastUpdate!!.toRev)
        // إعادة الرسم بعد التحديث: الملف من رأس الفرع الجديد، وقد قُرئ في two
        val after = spec()
        assertEquals(commits[3], after.commit)
        m.shown(after)
        assertEquals(commits[2], m.sinceRead!!.commit)
    }

    @Test
    fun tabsOpenCloseAndComeBackAfterARestart() {
        val m = added()
        m.openFileInNewTab("docs/guide.md")
        assertEquals(2, m.workspace.tabs.size)
        assertEquals("docs/guide.md", m.shownPath)
        m.stepTab(1)
        assertEquals("README.md", m.shownPath)
        m.stepTab(-1)
        assertEquals("docs/guide.md", m.shownPath)

        // بعد إعادة التشغيل: التبويبات كما كانت، والمعروض آخر تبويب عُرض، والقائمة على مجلده
        val again = DesktopModel(base)
        assertEquals(listOf("README.md", "docs/guide.md"), again.workspace.tabs.map { (it.location as Location.File).path })
        assertEquals("docs/guide.md", again.shownPath)
        assertEquals("docs", again.dir)
        again.closeTab(again.tab!!.id)
        assertEquals("README.md", again.shownPath)

        // حذف المستودع يغلق تبويباته
        again.remove(again.selectedId!!)
        assertTrue(again.workspace.tabs.isEmpty())
        assertNull(again.location)
    }

    @Test
    fun searchFindsNamesAndTextAndATextHitOpensWithTheSearchRunning() {
        val m = added()
        m.query = "guide"
        runBlocking { m.search() }
        assertEquals(listOf("docs/guide.md"), m.pathFound!!.hits.map { it.path })

        m.searchMode = DesktopModel.SearchMode.TEXT
        m.query = "فقرة"
        runBlocking { m.search() }
        val hit = m.textFound!!.hits.single()
        assertEquals("docs/guide.md", hit.path)
        m.openTextHit(hit)
        val loc = m.location as Location.File
        assertEquals("docs/guide.md", loc.path)
        assertEquals(hit.line, loc.line)
        assertEquals("فقرة", loc.find)

        // تعبير نمطي غير صالح: سببه بدل النتائج
        m.updateSettings { it.copy(searchOptions = SearchOptions(regex = true)) }
        m.query = "("
        runBlocking { m.search() }
        assertNotNull(m.searchError)
        assertNull(m.textFound)
    }

    @Test
    fun aFileChangedSinceItWasReadOffersTheChangesOnce() {
        val id = added().selectedId!!
        // قُرئ README في one، ثم تغيّر في two
        val store = StateStore(File(base, "state.json"))
        val oldBlob = source.repository.resolve("${commits[0]}:README.md").name
        store.save(store.load().let { it.copy(readMarks = it.readMarks + (AppState.fileKey(id, "README.md") to ReadMark(commits[0], oldBlob, 1))) })

        val m = DesktopModel(base)
        val spec = DesktopRequests.build(m.state, m.selected!!, m.repoForId(id)!!, m.location!!)!!
        m.shown(spec)
        assertEquals(commits[0], m.sinceRead!!.commit)
        // يُسجَّل مقروءاً بمحتواه الآن، وإعادة الرسم لا تخفي الشريط
        assertEquals(spec.blob, m.state.readMarks[AppState.fileKey(id, "README.md")]!!.blob)
        m.shown(spec)
        assertNotNull(m.sinceRead)

        m.showSinceRead()
        assertNull(m.sinceRead)
        val diff = m.location as Location.Diff
        assertEquals(commits[0], diff.baseRev)
        assertEquals(DesktopModel.LAST_READ, diff.baseLabel)
    }

    @Test
    fun theTreeShowsTheWholeBranchWithTheShownFilesFoldersOpenAndIsKept() {
        val m = added()
        m.setTreeMode(true)
        m.open("docs/guide.md")
        // مجلد الملف المعروض مفتوح، وما سواه مطويّ
        assertEquals(setOf("docs"), m.treeOpen)
        assertEquals(listOf("docs", "docs/guide.md", "README.md"), m.tree!!.rows(m.treeOpen).map { it.path })
        m.collapseAll()
        assertEquals(listOf("docs", "README.md"), m.tree!!.rows(m.treeOpen).map { it.path })
        m.expandAll()
        assertEquals(setOf("docs"), m.treeOpen)
        // ملف من الشجرة يُفتح، والخيار يبقى بعد إعادة التشغيل
        m.openTreeFile(m.tree!!.rows(m.treeOpen).filterIsInstance<TreeFile>().first { it.path == "README.md" })
        assertEquals("README.md", m.shownPath)
        assertTrue(DesktopModel(base).treeMode)
    }

    @Test
    fun aLocalFileIsAddedBesideGitShownAndDeleted() {
        val m = added()
        m.goTo("docs")
        val outside = File(tmp, "out").apply { mkdirs() }
        val note = File(outside, "guide.md").apply { writeText("# ملاحظاتي\n") }
        // اسم لاتيني: في لينكس بلا لغة (POSIX) يكتب JVM الاسم العربي على القرص «????»
        val img = File(outside, "pic.png").apply { writeBytes(byteArrayOf(0, 1, 2)) }
        // ملف باسم ملف في git يُعطى رقماً، فلا يخفيه
        runBlocking { m.addLocal(listOf(note)) }
        val loc = m.location as Location.File
        assertEquals("docs/guide (2).md", loc.path)
        assertTrue(loc.local)
        assertEquals(listOf("guide (2).md"), m.localEntries.map { it.name })
        // طلب العارض يقرأه من الملفات المحلية، والعارض يقرأ منها صوره، وإلا من git
        val entry = m.selected!!
        val spec = DesktopRequests.build(m.state, entry, m.repoForId(entry.id)!!, loc, local = m.localFiles(entry.id))!!
        assertEquals(LocalFiles.REV, spec.commit)
        assertEquals("# ملاحظاتي\n", String(m.readLocal(entry.id, "docs/guide (2).md")!!))
        assertEquals("# دليل\n\nفقرة.\n", String(m.readLocal(entry.id, "docs/guide.md")!!))

        runBlocking { m.addLocal(listOf(img, File(outside, "missing.md"))) }
        assertEquals("تعذّرت إضافة: missing.md", m.message)
        m.setTreeMode(true)
        assertTrue(m.tree!!.rows(m.treeOpen).any { it.path == "docs/pic.png" && it.local })

        // حذف الملف المعروض يرجع بالتبويب خطوة، والشجرة تُبنى من جديد
        m.deleteLocal("docs/guide (2).md")
        assertEquals("README.md", m.shownPath)
        assertNull(m.readLocal(entry.id, "docs/guide (2).md"))
        assertFalse(m.tree!!.rows(m.tree!!.folders).any { it.path == "docs/guide (2).md" })
        // حذف المستودع يحذف ملفاته المحلية
        val dir = RepoStorage.localDir(base, entry)
        assertTrue(dir.isDirectory)
        m.remove(entry.id)
        assertFalse(dir.exists())
    }

    @Test
    fun anExportIsAskedWithoutTheRepositorysDetailsUnlessChosenAndWritten() {
        val m = added()
        m.historyChanges(run { m.toggleHistory(); m.history.first() })
        val diff = m.location as Location.Diff
        assertEquals("README.md (changes).html", m.exportName(details = false))
        // نسختان بعينهما من السجلّ: كلٌّ بمعرّفه
        assertEquals("README.md (${diff.baseRev!!.take(7)}..${diff.rev!!.take(7)}).html", m.exportName(details = true))

        val bare = m.exportRequest(details = false, layout = "split")!!
        assertEquals(0, bare["head"]!!.jsonObject["lines"]!!.jsonArray.size)
        assertEquals("split", bare["layout"]!!.jsonPrimitive.content)
        assertEquals("rtl", bare["head"]!!.jsonObject["dir"]!!.jsonPrimitive.content)
        val full = m.exportRequest(details = true, layout = null)!!
        val lines = full["head"]!!.jsonObject["lines"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(3, lines.size)
        assertTrue(lines[1], lines[1].startsWith("الجديد: README.md · "))
        assertTrue(lines[2], lines[2].startsWith("الأصل: README.md · ${diff.baseRev!!.take(7)} · one · "))

        // الصفحة من العارض تُكتب في الملف المختار
        val out = File(tmp, "page.html")
        assertTrue(runBlocking { m.export(false, null, out) { req -> "<html>${req["head"]!!.jsonObject["title"]!!.jsonPrimitive.content}</html>" } })
        assertEquals("<html>README.md</html>", out.readText())
        assertTrue(m.message!!.startsWith("حُفظت الصفحة"))
        assertFalse(runBlocking { m.export(false, null, File(tmp, "x.html")) { error("timeout") } })
        assertEquals("تعذّر تصدير الصفحة. حاول مرة أخرى.", m.message)
    }
}
