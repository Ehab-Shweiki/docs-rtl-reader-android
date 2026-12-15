package io.github.ehabshweiki.docsreader.desktop

import io.github.ehabshweiki.docsreader.core.BackgroundUpdates
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.RepoChange
import io.github.ehabshweiki.docsreader.core.UpdateNotice
import io.github.ehabshweiki.docsreader.core.UpdateRecord
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * التحديث في الخلفية على سطح المكتب دون نافذة: ما يُجلب في الفحص، وما يُخبَر به ومرة واحدة، وبقاء
 * «جديد» حتى يُفتح المستودع، وقائمة ما تغيّر. القواعد نفسها في النواة (BackgroundUpdatesTest).
 */
class DesktopBackgroundTest {
    private lateinit var tmp: File
    private lateinit var source: Git
    private lateinit var base: File
    private var time = 1_700_000_000L
    private val commits = mutableListOf<String>()

    @Before
    fun setUp() {
        GitRepo.Companion
        tmp = Files.createTempDirectory("desktop-background").toFile()
        source = Git.init().setDirectory(File(tmp, "src")).setInitialBranch("main").call()
        write("README.md", "# أهلاً\n\nسطر أول.\n")
        commit("one")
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
        val path = File(tmp, "src").absoluteFile.invariantSeparatorsPath
        runBlocking { m.add("file://" + if (path.startsWith("/")) path else "/$path") }
    }

    /** الفحص في الخلفية مفعَّل كل ساعة، وآخر جلب للمستودع قبل ساعتين: حان وقته. */
    private fun due(m: DesktopModel, enabled: Boolean = true) {
        m.updateState { s ->
            s.copy(
                settings = s.settings.copy(background = BackgroundUpdates(enabled = enabled, everyHours = 1)),
                repos = s.repos.map { it.copy(lastFetchedAt = System.currentTimeMillis() - 2 * BackgroundUpdates.HOUR) },
            )
        }
    }

    @Test
    fun aCheckFetchesWhatIsDueAndTellsItOnce() {
        val m = added()
        val id = m.selectedId!!
        write("README.md", "# أهلاً\n\nسطر أول معدّل.\n")
        write("docs/new.md", "جديد\n")
        commit("two")
        due(m)

        val notice = runBlocking { m.background.check() }
        assertNotNull(notice)
        assertEquals(id, notice!!.single!!.repoId)
        assertEquals(2, notice.files)
        val record = m.selected!!.lastUpdate!!
        assertTrue(record.unseen)
        assertEquals(commits[0], record.fromRev)
        assertEquals(commits[1], record.toRev)
        assertEquals(notice, m.background.notice)
        assertNotNull(m.background.lastCheckAt)

        // لا جديد: لا إشعار ثانٍ، و«جديد» باقٍ لم يُفتح
        due(m)
        assertNull(runBlocking { m.background.check() })
        assertTrue(m.selected!!.lastUpdate!!.unseen)

        // جديد آخر قبل أن يُفتح: يضاف إلى ما قبله، فيبقى «ما تغيّر» منذ آخر مرة فُتح
        write("docs/other.md", "آخر\n")
        commit("three")
        due(m)
        val again = runBlocking { m.background.check() }!!
        assertEquals(3, again.files)
        assertEquals(commits[0], m.selected!!.lastUpdate!!.fromRev)
        assertEquals(commits[2], m.selected!!.lastUpdate!!.toRev)
    }

    @Test
    fun nothingIsFetchedWhenTheCheckIsOffOrNotDue() {
        val m = added()
        write("README.md", "# أهلاً\n\nسطر ثانٍ.\n")
        commit("two")

        // مطفأ: لا جلب
        due(m, enabled = false)
        val stamp = m.selected!!.lastFetchedAt
        assertNull(runBlocking { m.background.check() })
        assertEquals(stamp, m.selected!!.lastFetchedAt)
        assertNull(m.selected!!.lastUpdate)

        // مفعَّل لكن جُلب للتو: لم يحن وقته
        m.updateState { s -> s.copy(settings = s.settings.copy(background = BackgroundUpdates(enabled = true, everyHours = 1))) }
        m.updateState { s -> s.copy(repos = s.repos.map { it.copy(lastFetchedAt = System.currentTimeMillis()) }) }
        assertNull(runBlocking { m.background.check() })
        assertNull(m.selected!!.lastUpdate)

        // «التحديث الآن» من أيقونة منطقة الإشعارات: كل المستودعات، وما جاء «جديد»
        val forced = runBlocking { m.background.check(force = true) }
        assertEquals(1, forced!!.files)
        assertTrue(m.selected!!.lastUpdate!!.unseen)
    }

    @Test
    fun theNoticeOpensWhatChangedAndMarksItSeen() {
        val m = added()
        val id = m.selectedId!!
        write("README.md", "# أهلاً\n\nسطر أول معدّل.\n")
        write("docs/new.md", "جديد\n")
        commit("two")
        due(m)
        runBlocking { m.background.check() }
        assertNotNull(m.lastUpdateOf(m.selected!!))

        runBlocking { m.background.openNotice() }
        assertNull(m.background.notice)
        val u = m.updateFiles!!
        assertEquals(id, u.repoId)
        assertEquals(listOf("README.md", "docs/new.md"), u.files.map { it.path }.sorted())
        assertEquals(DesktopGitHub.Pane.UPDATE, m.github.paneFor(m.selected!!))
        assertFalse(m.selected!!.lastUpdate!!.unseen)

        // ملف منها مقارنةً بما كان قبل التحديث
        m.openUpdateFile(u.files.first { it.path == "README.md" })
        val diff = m.location as Location.Diff
        assertEquals(commits[0], diff.baseRev)
        assertEquals(commits[1], diff.rev)
        assertTrue(diff.baseLabel!!.contains(commits[0].take(7)))

        // المستودع يُحذف: تذهب قائمته معه
        m.remove(id)
        assertNull(m.updateFiles)
    }

    @Test
    fun openingTheRepositoryMarksItsNewsSeen() {
        val m = added()
        val id = m.selectedId!!
        write("README.md", "# أهلاً\n\nسطر.\n")
        commit("two")
        due(m)
        runBlocking { m.background.check() }
        assertTrue(m.selected!!.lastUpdate!!.unseen)
        // ما يفعله النقر على المستودع في القائمة
        m.select(id)
        m.markSeen(id)
        assertFalse(m.selected!!.lastUpdate!!.unseen)
        // الحالة تُحفظ: يبقى مرئياً بعد إعادة الفتح
        assertFalse(DesktopModel(base).state.repo(id)!!.lastUpdate!!.unseen)
    }

    @Test
    fun whatTheNotificationSays() {
        fun record(files: Int, added: Int? = 4, removed: Int? = 1) = UpdateRecord("main", "a", "b", 0L, files, added, removed, unseen = true)
        val one = UpdateNotice(listOf(RepoChange("r1", "docs", record(1))))
        assertEquals("تغيّر ملف واحد في docs", DesktopBackground.title(one))
        assertEquals("منذ آخر مرة فُتح · ⁦+4 −1⁩", DesktopBackground.text(one))
        val two = UpdateNotice(listOf(RepoChange("r1", "docs", record(3)), RepoChange("r2", "site", record(12, null, null))))
        assertEquals("مستودعات فيها تغييرات جديدة: 2", DesktopBackground.title(two))
        assertEquals("docs: 3 ملفات ⁦+4 −1⁩\nsite: 12 ملفاً", DesktopBackground.text(two))
        assertEquals(listOf("ساعة", "3 ساعات", "6 ساعات", "12 ساعة", "يوم"), BackgroundUpdates.HOURS.map(DesktopBackground::hoursLabel))
    }
}
