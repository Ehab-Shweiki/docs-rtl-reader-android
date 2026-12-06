package io.github.ehabshweiki.docsreader

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ehabshweiki.docsreader.core.EntryKind
import io.github.ehabshweiki.docsreader.core.GitRepo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * يشغّل طبقة git الحقيقية على ART (لا على JVM) للتأكد من توافق JGit مع أندرويد.
 * يحتاج مستودعاً يُقدَّم من الجهاز المضيف، مثلاً:
 *   git daemon --export-all --base-path=DIR --port=9418
 * ثم: ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.repoUrl=git://10.0.2.2/sample.git
 */
@RunWith(AndroidJUnit4::class)
class GitOnDeviceTest {
    private lateinit var dir: File
    private val url: String =
        InstrumentationRegistry.getArguments().getString("repoUrl") ?: "git://10.0.2.2/sample.git"

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        dir = File(ctx.cacheDir, "git-test").apply { deleteRecursively() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun fullCloneReadHistoryAndDiff() {
        GitRepo.clone(url, File(dir, "full")).use { git ->
            val branch = git.defaultBranch()!!
            val root = git.listDir(branch, "").orEmpty()
            assertTrue("root listing is empty", root.isNotEmpty())
            val md = findMarkdown(git, branch, "")
            assertNotNull("no markdown file found", md)
            val bytes = git.readFile(branch, md!!)
            assertNotNull(bytes)
            assertFalse(git.isBinary(branch, md))

            val log = git.log(branch, 50)
            assertTrue(log.isNotEmpty())
            val history = git.fileHistory(branch, md, 50)
            assertTrue(history.isNotEmpty())

            if (log.size >= 2) {
                val changes = git.changedFiles(log[1].id, log[0].id)
                assertTrue("no changes between last two commits", changes.isNotEmpty())
            }
            // fetch بلا تغييرات: يجب أن ينجح دون أخطاء
            git.fetch()
            assertEquals(log[0].id, git.resolveCommit(branch)?.name)
        }
    }

    @Test
    fun shallowClone() {
        GitRepo.clone(url, File(dir, "shallow"), depth = 1).use { git ->
            assertTrue(git.isShallow)
            val branch = git.defaultBranch()!!
            assertEquals(1, git.log(branch, 10).size)
            assertTrue(git.listDir(branch, "").orEmpty().isNotEmpty())
        }
    }

    private fun findMarkdown(git: GitRepo, rev: String, path: String): String? {
        val entries = git.listDir(rev, path).orEmpty()
        entries.firstOrNull { it.kind == EntryKind.FILE && it.name.endsWith(".md") }?.let { return it.path }
        for (e in entries.filter { it.kind == EntryKind.DIR }) findMarkdown(git, rev, e.path)?.let { return it }
        return null
    }
}
