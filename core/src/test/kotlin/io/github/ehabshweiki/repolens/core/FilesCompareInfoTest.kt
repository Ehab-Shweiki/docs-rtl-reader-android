package io.github.ehabshweiki.repolens.core

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** وصف مقارنة ملفين مختلفين (P4.42) بترتيب مقارنة نسختين، من مستودع حقيقي على القرص. */
class FilesCompareInfoTest {
    private lateinit var tmp: File
    private lateinit var git: Git
    private lateinit var repo: GitRepo
    private var time = 1_700_000_000L
    private val ids = ArrayList<String>()

    @Before
    fun setUp() {
        AndroidSafeSystemReader.install()
        tmp = Files.createTempDirectory("files-compare-info").toFile()
        git = Git.init().setDirectory(File(tmp, "w")).setInitialBranch("main").call()
        for (i in 1..4) {
            File(tmp, "w/docs").mkdirs()
            File(tmp, "w/docs/a.md").writeText("أ $i\n")
            File(tmp, "w/b.md").writeText("ب $i\n")
            git.add().addFilepattern(".").call()
            val who = PersonIdent("T$i", "t@example.com", java.time.Instant.ofEpochSecond(time++), java.time.ZoneOffset.UTC)
            ids += git.commit().setMessage("تعديل $i\n\nشرح $i.").setAuthor(who).setCommitter(who).call().name
        }
        repo = GitRepo.open(File(tmp, "w/.git"))
    }

    @After
    fun tearDown() {
        repo.close()
        git.close()
        tmp.deleteRecursively()
    }

    private fun diff(base: CompareSide, main: CompareSide) = FileCompare.diff(main, base, "main")!!

    @Test
    fun twoVersionsGiveTheRangeAndTheNewerCommitWhicheverSideItIsOn() {
        val d = diff(CompareSide("r", "docs/a.md", ids[0]), CompareSide("r", "b.md", ids[3]))
        val info = FilesCompareInfo.read(repo, d, "main")
        assertEquals("a.md → b.md", info.names)
        assertEquals("#1 ${ids[0].take(7)} → #4 ${ids[3].take(7)}", info.compare!!.range)
        assertEquals(2, info.compare!!.between)
        assertEquals("docs/a.md\n${ids[0].take(7)}  تعديل 1", info.baseLine("محلي"))
        assertEquals("b.md\n${ids[3].take(7)}  تعديل 4", info.headLine("محلي"))
        assertTrue(info.twoVersions)
        assertEquals(ids[3], info.newer!!.id)
        // بعد تبديل الجهتين يبقى الأحدث بوقته
        val swapped = FilesCompareInfo.read(repo, FileCompare.swap(d, "main")!!, "main")
        assertEquals("b.md → a.md", swapped.names)
        assertEquals(ids[3], swapped.newer!!.id)
    }

    @Test
    fun theBranchHeadOnBothSidesIsOneVersionWithoutARange() {
        // الملف المفتوح من الشجرة (رأس الفرع) مقارنةً بملف آخر من الشجرة
        val d = diff(CompareSide("r", "b.md"), CompareSide("r", "docs/a.md"))
        val info = FilesCompareInfo.read(repo, d, "main")
        assertNull(info.compare)
        assertFalse(info.twoVersions)
        assertEquals(ids[3], info.newer!!.id)
        assertEquals("b.md\n${ids[3].take(7)}  تعديل 4", info.baseLine("محلي"))
        assertEquals("docs/a.md\n${ids[3].take(7)}  تعديل 4", info.headLine("محلي"))
    }

    @Test
    fun aLocalSideIsNamedLocalAndTheOtherSideGivesTheCommit() {
        val d = diff(CompareSide("r", "docs/a.md", ids[1]), CompareSide("r", "notes.md", local = true))
        val info = FilesCompareInfo.read(repo, d, "main")
        assertEquals("notes.md\nمحلي", info.headLine("محلي"))
        assertEquals("docs/a.md\n${ids[1].take(7)}  تعديل 2", info.baseLine("محلي"))
        assertNull(info.compare)
        assertEquals(ids[1], info.newer!!.id)
        // محليّان معاً: لا commit يُذكر
        val both = FilesCompareInfo.read(repo, diff(CompareSide("r", "x.md", local = true), CompareSide("r", "y.md", local = true)), "main")
        assertNull(both.newer)
        assertEquals("x.md\nlocal", both.baseLine("local"))
    }

    @Test
    fun beforeReadingOnlyThePathsAreKnown() {
        val d = diff(CompareSide("r", "docs/a.md", ids[0]), CompareSide("r", "b.md"))
        val info = FilesCompareInfo.unread(d)
        assertEquals("docs/a.md", info.baseLine("محلي"))
        assertEquals("b.md", info.headLine("محلي"))
        assertNull(info.newer)
    }
}
