package io.github.ehabshweiki.repolens.core

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OpenedFilesTest {
    private lateinit var tmp: File

    @Before
    fun setUp() {
        tmp = Files.createTempDirectory("opened").toFile()
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    private fun opened() = LocalFiles(RepoStorage.openedRoot(tmp))

    @Test
    fun aNameIsCleanedAndGivenTheExtensionOfItsType() {
        assertEquals("plan.md", OpenedFiles.nameFor("/sdcard/Download/plan.md", "application/octet-stream"))
        assertEquals("plan.md", OpenedFiles.nameFor("plan", "text/markdown; charset=utf-8"))
        assertEquals("notes.txt", OpenedFiles.nameFor("notes", "text/plain"))
        assertEquals("notes", OpenedFiles.nameFor("notes", "application/octet-stream"))
        assertEquals("file.md", OpenedFiles.nameFor(null, "text/markdown"))
        assertNull(OpenedFiles.nameFor(".."))
    }

    @Test
    fun theSameNameOpenedAgainBecomesANewVersionAndTheListIsNewestFirst() {
        val files = opened()
        assertEquals("plan.md", OpenedFiles.open(files, "plan.md", "# أولى\n".byteInputStream()))
        OpenedFiles.open(files, "plan.md", "# ثانية\n".byteInputStream())
        // مطابق للحالي: لا نسخة جديدة
        OpenedFiles.open(files, "plan.md", "# ثانية\n".byteInputStream())
        assertEquals("# ثانية\n", String(files.read("plan.md")!!))
        assertEquals("# أولى\n", String(files.read("plan.md", 1)!!))
        File(files.root, "plan.md").setLastModified(1_000_000L)
        OpenedFiles.open(files, "other.txt", "x".byteInputStream())
        val list = OpenedFiles.list(files)
        assertEquals(listOf("other.txt", "plan.md"), list.map { it.name })
        assertEquals(1, list.last().versions)
        assertEquals("# ثانية\n".toByteArray().size.toLong(), list.last().size)
    }

    @Test
    fun savedToARepositoryAsALocalFileOrAsItsNewVersion() {
        val files = opened()
        OpenedFiles.open(files, "guide.md", "# جديد\n".byteInputStream())
        val repoLocal = LocalFiles(File(tmp, "local/r1"))
        val inGit = { p: String -> p == "docs/guide.md" }
        // اسم ملف في git: رقم، فلا يُخفيه
        assertEquals("docs/guide (2).md", OpenedFiles.saveTo(files, "guide.md", repoLocal, "docs", inGit))
        // ثانيةً بالاسم نفسه بعد تعديله: نسخة جديدة من الملف المحلي نفسه
        OpenedFiles.open(files, "guide.md", "# أحدث\n".byteInputStream())
        File(repoLocal.root, "docs/guide (2).md").renameTo(File(repoLocal.root, "docs/guide.txt"))
        assertEquals("docs/guide.txt", repoLocal.place("docs", "guide.txt", inGit, "y".byteInputStream()))
        assertEquals(listOf(1), repoLocal.versions("docs/guide.txt").map { it.n })
        assertEquals("notes/guide.md", OpenedFiles.saveTo(files, "guide.md", repoLocal, "notes", inGit))
        assertEquals("# أحدث\n", String(repoLocal.read("notes/guide.md")!!))
        assertNull(OpenedFiles.saveTo(files, "missing.md", repoLocal, "", inGit))
    }

    @Test
    fun theViewerReadsAnOpenedFileAndComparesItsVersionsWithoutARepository() {
        val files = opened()
        OpenedFiles.open(files, "plan.md", "# أولى\n".byteInputStream())
        OpenedFiles.open(files, "plan.md", "# ثانية\n".byteInputStream())
        val state = AppState()
        val labels = buildJsonObject { }
        val file = ViewerRequests.build(state, null, null, OpenedFiles.location("plan.md"), 0, labels, "raw/", local = files)!!
        assertEquals(LocalFiles.REV, file.commit)
        assertEquals("markdown", file.json["kind"]!!.jsonPrimitive.content)
        val diff = FileCompare.diff(
            CompareSide(OpenedFiles.REPO, "plan.md", null, local = true),
            CompareSide(OpenedFiles.REPO, "plan.md", LocalFiles.versionRev(1), local = true),
            "",
        )!!
        val spec = ViewerRequests.build(state, null, null, diff, 0, labels, "raw/", local = files)!!
        assertEquals("mdDiff", spec.json["kind"]!!.jsonPrimitive.content)
        assertEquals("~local@1", spec.json["baseRev"]!!.jsonPrimitive.content)
        // ملف git لا يُبنى بلا مستودع
        assertNull(ViewerRequests.build(state, null, null, Location.File(OpenedFiles.REPO, "plan.md"), 0, labels, "raw/", local = files))
        assertTrue(OpenedFiles.isOpened(diff.repoId))
    }
}
