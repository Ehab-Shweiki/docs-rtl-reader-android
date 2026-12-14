package io.github.ehabshweiki.docsreader.desktop

import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.ReadMark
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
}
