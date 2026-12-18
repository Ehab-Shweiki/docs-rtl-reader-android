package io.github.ehabshweiki.repolens.core

import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class LocalFilesTest {
    private lateinit var tmp: File
    private lateinit var local: LocalFiles

    @Before
    fun setUp() {
        tmp = Files.createTempDirectory("local-test").toFile()
        local = LocalFiles(File(tmp, "local/d1"))
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    private fun add(path: String, text: String) = local.add(path, text.byteInputStream())

    @Test
    fun aNameFromOutsideKeepsOnlyItsLastPartAndAPathNeverLeavesTheFolder() {
        assertEquals("ملاحظات.md", LocalFiles.cleanName("ملاحظات.md"))
        assertEquals("b.md", LocalFiles.cleanName("../../a/b.md"))
        assertEquals("b.md", LocalFiles.cleanName("C:\\Users\\x\\b.md"))
        assertEquals("a b.md", LocalFiles.cleanName("  a\u0000 b.md\n"))
        assertNull(LocalFiles.cleanName(".."))
        assertNull(LocalFiles.cleanName("dir/"))
        assertEquals("docs/a.md", LocalFiles.normalize("/docs/a.md/"))
        assertEquals("", LocalFiles.normalize("/"))
        assertNull(LocalFiles.normalize("docs/../../etc/passwd"))
        assertNull(LocalFiles.normalize("docs//a.md"))
        assertNull(local.read("../outside.md"))
        try {
            add("../outside.md", "x")
            throw AssertionError("a path outside the folder was written")
        } catch (_: IOException) {
        }
        assertFalse(File(tmp, "local/outside.md").exists())
    }

    @Test
    fun aTakenNameGetsTheNextNumberSoNothingIsOverwrittenOrHidden() {
        // «taken» يشمل ملفات git: ملف محلي لا يخفي ملفاً في المستودع باسمه
        val inGit = setOf("docs/a.md", "docs/a (2).md")
        add("docs/README", "local")
        val taken = { p: String -> p in inGit || local.isFile(p) || local.isDir(p) }
        assertEquals("docs/a (3).md", LocalFiles.freePath("docs", "a.md", taken))
        assertEquals("docs/new.md", LocalFiles.freePath("docs", "new.md", taken))
        assertEquals("docs/README (2)", LocalFiles.freePath("docs", "README", taken))
        assertEquals("docs (2)", LocalFiles.freePath("", "docs", taken))
        assertEquals(".env (2)", LocalFiles.freePath("", ".env") { it == ".env" })
    }

    @Test
    fun filesAreAddedListedReadAndDeletedWithTheirEmptyFolders() {
        assertEquals(emptyList<String>(), local.all())
        assertEquals(emptyList<LocalEntry>(), local.list(""))
        assertEquals(8L, add("notes/2026/plan.md", "# خطة")) // UTF-8: حرفان ثم ثلاثة حروف عربية بحرفين لكل منها
        add("top.md", "top")
        add("notes/b.md", "b")
        assertEquals(listOf("notes/2026/plan.md", "notes/b.md", "top.md"), local.all())
        assertEquals(
            listOf(LocalEntry("notes", "notes", true), LocalEntry("top.md", "top.md", false)),
            local.list(""),
        )
        assertEquals(listOf("2026", "b.md"), local.list("notes").map { it.name })
        assertTrue(local.isFile("notes/b.md"))
        assertTrue(local.isDir("notes/2026"))
        assertFalse(local.isFile("notes"))
        assertArrayEquals("# خطة".toByteArray(), local.read("notes/2026/plan.md"))
        // ملف يُستبدل بآخر بالمسار نفسه
        add("top.md", "second")
        assertEquals("second", local.read("top.md")!!.toString(Charsets.UTF_8))
        assertEquals(DiskUsage(8L + 1 + 6, 3), local.usage())

        assertTrue(local.delete("notes/2026/plan.md"))
        assertFalse(File(local.root, "notes/2026").exists())
        assertTrue(File(local.root, "notes").isDirectory)
        assertFalse(local.delete("notes/2026/plan.md"))
        assertFalse(local.delete("notes"))
        assertTrue(local.delete("notes/b.md"))
        assertFalse(File(local.root, "notes").exists())
        assertTrue(local.root.isDirectory)
    }

    @Test
    fun aFileWithAZeroByteIsBinaryAndAHalfWrittenFileIsNotShown() {
        local.add("img.bin", byteArrayOf(1, 2, 0, 3).inputStream())
        add("text.md", "نص")
        assertTrue(local.isBinary("img.bin"))
        assertFalse(local.isBinary("text.md"))
        // ما بقي من كتابة انقطعت
        File(local.root, ".x.md.part").writeText("half")
        assertEquals(listOf("img.bin", "text.md"), local.all())
        assertEquals(listOf("img.bin", "text.md"), local.list("").map { it.path })
    }

    @Test
    fun aLocalFileIsKeptInTheTabAndAnOldTabIsNotLocal() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        val loc = Location.File("r", "notes/a.md", local = true)
        assertEquals(loc, json.decodeFromString(Location.serializer(), json.encodeToString(Location.serializer(), loc)))
        val old = json.decodeFromString(Location.serializer(), """{"type":"file","repoId":"r","path":"a.md"}""") as Location.File
        assertFalse(old.local)
        val base = File(tmp, "data")
        val entry = RepoEntry("id1", "docs", "https://github.com/o/docs", "main", "d1", addedAt = 1)
        assertEquals(File(base, "local/d1"), RepoStorage.localDir(base, entry))
        assertEquals(File(base, "local"), RepoStorage.localRoot(base))
    }

    // ───── نسخ الملف المحلي (P4.50) ─────

    @Test
    fun aFileAddedAgainUnderItsNameBecomesItsNextVersionAndKeepsTheOldOnes() {
        add("docs/a.md", "أولى\n")
        assertEquals(1, local.current("docs/a.md"))
        assertEquals(2, local.addVersion("docs/a.md", "ثانية\n".byteInputStream()))
        assertEquals(3, local.addVersion("docs/a.md", "ثالثة\n".byteInputStream()))
        assertEquals("ثالثة\n", local.read("docs/a.md")!!.toString(Charsets.UTF_8))
        assertEquals(listOf(1, 2), local.versions("docs/a.md").map { it.n })
        assertEquals("أولى\n", local.read("docs/a.md", 1)!!.toString(Charsets.UTF_8))
        assertEquals("ثانية\n", local.read("docs/a.md", 2)!!.toString(Charsets.UTF_8))
        assertNull(local.read("docs/a.md", 3))
        assertTrue(local.exists("docs/a.md", 2))
        assertFalse(local.exists("docs/a.md", 7))
        // النص نفسه مرة أخرى لا يضيف نسخة
        assertEquals(3, local.addVersion("docs/a.md", "ثالثة\n".byteInputStream()))
        assertEquals(2, local.versions("docs/a.md").size)
        // ملف جديد يُضاف نسخته الأولى
        assertEquals(1, local.addVersion("b.md", "ب\n".byteInputStream()))
        assertTrue(local.versions("b.md").isEmpty())
    }

    @Test
    fun theVersionsAreNotListedNorReachableAsAPathAndGoWithTheirFile() {
        add("a.md", "1\n")
        local.addVersion("a.md", "2\n".byteInputStream())
        assertEquals(listOf("a.md"), local.list("").map { it.path })
        assertEquals(listOf("a.md"), local.all())
        assertNull(LocalFiles.normalize("${LocalFiles.VERSIONS}/a.md/1"))
        assertFalse(local.isFile("${LocalFiles.VERSIONS}/a.md/1"))
        assertTrue(local.delete("a.md"))
        assertTrue(local.versions("a.md").isEmpty())
        assertFalse(File(local.root, LocalFiles.VERSIONS).exists())
    }

    @Test
    fun aVersionHasItsOwnReferenceAndComparisonsBetweenVersions() {
        assertEquals("~local@2", LocalFiles.versionRev(2))
        assertEquals(2, LocalFiles.versionOf("~local@2"))
        assertNull(LocalFiles.versionOf(LocalFiles.REV))
        assertNull(LocalFiles.versionOf("~local@x"))
        assertTrue(LocalFiles.isLocalRev("~local@2"))
        assertTrue(LocalFiles.isLocalRev(LocalFiles.REV))
        assertFalse(LocalFiles.isLocalRev("main"))
        // النسخة 1 مقارنةً بالحالية: الحالية الجهة الجديدة
        val d = FileCompare.diff(CompareSide("r", "a.md", local = true), CompareSide("r", "a.md", LocalFiles.versionRev(1), local = true), "main")!!
        assertEquals(LocalFiles.REV, d.rev)
        assertEquals("~local@1", d.baseRev)
        assertEquals("a.md · v1", d.baseLabel)
        assertTrue(d.localNew && d.localBase)
        // كل جهة تُفتح وحدها بنسختها
        val (old, new) = FileCompare.sides(d, "main", baseExists = true)
        assertEquals(Location.File("r", "a.md", "~local@1", local = true), old)
        assertEquals(Location.File("r", "a.md", local = true), new)
        assertEquals(CompareSide("r", "a.md", "~local@1", local = true), CompareSide.of(old!!))
        // والتبديل
        val swapped = FileCompare.swap(d, "main")!!
        assertEquals("~local@1", swapped.rev)
        assertEquals(LocalFiles.REV, swapped.baseRev)
        // الملف نفسه بالنسخة نفسها لا يُقارن بنفسه
        assertNull(FileCompare.diff(CompareSide("r", "a.md", "~local@1", local = true), CompareSide("r", "a.md", "~local@1", local = true), "main"))
    }
}
