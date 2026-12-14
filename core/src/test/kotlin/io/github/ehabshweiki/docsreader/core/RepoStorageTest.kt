package io.github.ehabshweiki.docsreader.core

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RepoStorageTest {
    private lateinit var tmp: File

    @Before
    fun setUp() {
        AndroidSafeSystemReader.install()
        tmp = Files.createTempDirectory("storage-test").toFile()
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    @Test
    fun theSizeCountsEveryFileUnderTheFolderAndNothingALinkPointsTo() {
        val dir = File(tmp, "repo").apply { mkdirs() }
        File(dir, "a.txt").writeText("12345")
        File(dir, "sub/deeper").mkdirs()
        File(dir, "sub/deeper/b.bin").writeBytes(ByteArray(1000))
        File(dir, "empty").mkdirs()
        // ما خارج المجلد لا يُحسب ولو وصل إليه رابط
        val outside = File(tmp, "outside").apply { mkdirs() }
        File(outside, "big").writeBytes(ByteArray(50_000))
        runCatching {
            Files.createSymbolicLink(File(dir, "link-dir").toPath(), outside.toPath())
            Files.createSymbolicLink(File(dir, "link-file").toPath(), File(outside, "big").toPath())
        }
        assertEquals(DiskUsage(1005, 2), RepoStorage.measure(dir))
        assertEquals(DiskUsage(), RepoStorage.measure(File(tmp, "missing")))
        assertEquals(DiskUsage(5, 1), RepoStorage.measure(File(dir, "a.txt")))
        assertEquals(DiskUsage(1010, 3), DiskUsage(1005, 2) + DiskUsage(5, 1))
    }

    @Test
    fun aRepositoryIsKeptInItsOwnFolderUnderTheAppsData() {
        val upstreamDir = File(tmp, "upstream")
        Git.init().setDirectory(upstreamDir).setInitialBranch("main").call().use { git ->
            File(upstreamDir, "README.md").writeText("# مرحبا\n")
            git.add().addFilepattern(".").call()
            val who = PersonIdent("Tester", "t@example.com")
            git.commit().setMessage("one").setAuthor(who).setCommitter(who).call()
        }
        val base = File(tmp, "data")
        val entry = RepoEntry("id1", "docs", upstreamDir.toURI().toString(), "main", "d1", addedAt = 1)
        val dir = RepoStorage.gitDir(base, entry)
        assertEquals(File(File(base, "repos"), "d1"), dir)
        assertEquals(File(base, "repos"), RepoStorage.reposRoot(base))
        GitRepo.clone(entry.url, dir).close()
        // نسخة مجرّدة: قاعدة بيانات git وحدها، لا الملف نفسه
        assertTrue(File(dir, "HEAD").isFile)
        assertTrue(!File(dir, "README.md").exists())
        val usage = RepoStorage.measure(dir)
        assertTrue(usage.files >= 3)
        assertTrue(usage.bytes > 0)
    }
}
