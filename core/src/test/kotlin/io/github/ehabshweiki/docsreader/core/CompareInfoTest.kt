package io.github.ehabshweiki.docsreader.core

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** وصف مقارنة نسختين في رأسها (P4.38)، من مستودع حقيقي على القرص. */
class CompareInfoTest {
    private lateinit var tmp: File
    private lateinit var git: Git
    private lateinit var repo: GitRepo
    private var time = 1_700_000_000L
    private val ids = ArrayList<String>()

    @Before
    fun setUp() {
        AndroidSafeSystemReader.install()
        tmp = Files.createTempDirectory("compare-info").toFile()
        git = Git.init().setDirectory(File(tmp, "w")).setInitialBranch("main").call()
        for (i in 1..5) {
            File(tmp, "w/a.md").writeText("نسخة $i\n")
            git.add().addFilepattern(".").call()
            val who = PersonIdent("T", "t@example.com", java.time.Instant.ofEpochSecond(time++), java.time.ZoneOffset.UTC)
            ids += git.commit().setMessage("تعديل $i\n\nشرح التعديل $i كاملاً.").setAuthor(who).setCommitter(who).call().name
        }
        repo = GitRepo.open(File(tmp, "w/.git"))
    }

    @After
    fun tearDown() {
        repo.close()
        git.close()
        tmp.deleteRecursively()
    }

    @Test
    fun theRangeNamesEachSideByItsNumberOnTheBranchAndTheCommitsBetween() {
        val info = CompareInfo.read(repo, ids[1], ids[4], "main")!!
        assertEquals("#2 ${ids[1].take(7)} → #5 ${ids[4].take(7)}", info.range)
        assertEquals(2, info.between)
        assertEquals("${ids[1].take(7)}  تعديل 2", info.line(info.base))
        assertEquals("${ids[4].take(7)}  تعديل 5", info.line(info.head))
        // الأحدث بوقته، ولو كان في جهة الأصل بعد تبديل الجهتين
        assertEquals(ids[4], info.newer.id)
        assertEquals(ids[4], CompareInfo.read(repo, ids[4], ids[1], "main")!!.newer.id)
        assertEquals("تعديل 5\n\nشرح التعديل 5 كاملاً.", info.newer.fullMessage.trim())
    }

    @Test
    fun neighboursHaveNothingBetweenThemAndWithoutABranchThereAreNoNumbers() {
        assertEquals(0, CompareInfo.read(repo, ids[2], ids[3], "main")!!.between)
        val bare = CompareInfo.read(repo, ids[0], ids[3], null)!!
        assertEquals("${ids[0].take(7)} → ${ids[3].take(7)}", bare.range)
        assertNull(bare.baseNumber)
        assertNull(CompareInfo.read(repo, "0".repeat(40), ids[3], "main"))
    }
}
