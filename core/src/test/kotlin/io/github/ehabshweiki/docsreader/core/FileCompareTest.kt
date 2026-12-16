package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FileCompareTest {
    private val sha = "0123456789abcdef0123456789abcdef01234567"

    @Test
    fun theFileStartedFromIsTheNewSide() {
        val d = FileCompare.diff(CompareSide("r", "docs/a.md"), CompareSide("r", "spec/b.md"), "main")!!
        assertEquals("docs/a.md", d.path)
        assertNull(d.rev) // رأس الفرع، فتتبع المقارنة التحديث
        assertEquals("spec/b.md", d.basePath)
        assertEquals("main", d.baseRev) // لا null: الأصل null يعني ملفاً مضافاً
        assertEquals("b.md", d.baseLabel)
        assertTrue(d.files)
        assertFalse(d.localNew || d.localBase)
    }

    @Test
    fun aCommitKeepsItsVersionAndItsLabel() {
        val d = FileCompare.diff(CompareSide("r", "a.md", sha), CompareSide("r", "b.md", sha), "main")!!
        assertEquals(sha, d.rev)
        assertEquals(sha, d.baseRev)
        assertEquals("b.md · 0123456", d.baseLabel)
        // الفرع باسمه في الجهة الجديدة هو رأسه
        assertNull(FileCompare.diff(CompareSide("r", "a.md", "main"), CompareSide("r", "b.md"), "main")!!.rev)
    }

    @Test
    fun localFilesOnEitherSide() {
        val d = FileCompare.diff(CompareSide("r", "notes/new.md", local = true), CompareSide("r", "notes/new.md"), "main")!!
        assertEquals(LocalFiles.REV, d.rev)
        assertEquals("main", d.baseRev)
        assertTrue(d.localNew)
        assertFalse(d.localBase)
        assertEquals("new.md", d.baseLabel)
        val back = FileCompare.diff(CompareSide("r", "a.md"), CompareSide("r", "x.md", local = true), "main")!!
        assertEquals(LocalFiles.REV, back.baseRev)
        assertTrue(back.localBase)
    }

    @Test
    fun notTheSameFileAndNotAcrossRepositories() {
        assertNull(FileCompare.diff(CompareSide("r", "a.md"), CompareSide("r", "a.md"), "main"))
        assertNull(FileCompare.diff(CompareSide("r", "a.md"), CompareSide("r", "a.md", "main"), "main"))
        assertNull(FileCompare.diff(CompareSide("r", "a.md", local = true), CompareSide("r", "a.md", local = true), "main"))
        assertNull(FileCompare.diff(CompareSide("r", "a.md"), CompareSide("q", "b.md"), "main"))
        // الملف نفسه بنسختين، أو نسخته في git مع ملف محلي بمساره: مقارنة صالحة
        assertEquals(sha, FileCompare.diff(CompareSide("r", "a.md"), CompareSide("r", "a.md", sha), "main")!!.baseRev)
        assertEquals(LocalFiles.REV, FileCompare.diff(CompareSide("r", "a.md"), CompareSide("r", "a.md", local = true), "main")!!.baseRev)
    }

    @Test
    fun swapTwiceGivesTheSameComparison() {
        val d = FileCompare.diff(CompareSide("r", "a.md"), CompareSide("r", "b.md", sha), "main")!!.copy(asText = true)
        val s = FileCompare.swap(d, "main")!!
        assertEquals("b.md", s.path)
        assertEquals(sha, s.rev)
        assertEquals("a.md", s.basePath)
        assertEquals("main", s.baseRev)
        assertEquals("a.md", s.baseLabel)
        assertTrue(s.asText)
        assertEquals(d, FileCompare.swap(s, "main"))
        val local = FileCompare.diff(CompareSide("r", "a.md", local = true), CompareSide("r", "b.md"), "main")!!
        assertEquals(local, FileCompare.swap(FileCompare.swap(local, "main")!!, "main"))
        assertTrue(FileCompare.swap(local, "main")!!.localBase)
        // مقارنة نسختين من ملف لا تُبدَّل هنا
        assertNull(FileCompare.swap(Location.Diff("r", "a.md", baseRev = sha), "main"))
    }

    @Test
    fun theSideOfAnOpenFile() {
        assertEquals(CompareSide("r", "a.md", sha), CompareSide.of(Location.File("r", "a.md", sha, line = 3)))
        assertEquals(CompareSide("r", "a.md", local = true), CompareSide.of(Location.File("r", "a.md", local = true)))
        assertNull(CompareSide.of(Location.Dir("r", "docs")))
    }

    @Test
    fun aComparisonOfTwoFilesIsKeptInTheState() {
        val dir = Files.createTempDirectory("state").toFile()
        try {
            val store = StateStore(File(dir, "state.json"))
            val d = FileCompare.diff(CompareSide("r", "a.md", local = true), CompareSide("r", "b.md"), "main")!!
            val state = AppState(workspace = Workspace().open(Tab.new("t", d)))
            store.save(state)
            assertEquals(state, store.load())
            // حالة محفوظة قبل هذه الميزة: مقارنة نسختين
            File(dir, "state.json").writeText("""{"workspace":{"tabs":[{"id":"t","entries":[{"location":{"type":"diff","repoId":"r","path":"a.md","baseRev":"abc"}}]}]}}""")
            assertFalse((store.load().workspace.activeTab!!.location as Location.Diff).files)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun eachSideOfAComparisonOpensAloneAtItsVersionTheOldOnlyWhenItExists() {
        val c1 = "1".repeat(40)
        val c2 = "2".repeat(40)
        // نسختان من ملف نُقل: القديمة بمسارها القديم، والجديدة في رأس الفرع بلا نسخة
        val moved = Location.Diff("r", "docs/new.md", null, baseRev = c1, basePath = "docs/old.md")
        assertEquals(Location.File("r", "docs/old.md", c1) to Location.File("r", "docs/new.md"), FileCompare.sides(moved, "main", baseExists = true))
        // ملف مضاف: لا قديمة؛ ملف محذوف: لا جديدة
        assertEquals(null to Location.File("r", "a.md", c2), FileCompare.sides(Location.Diff("r", "a.md", c2, baseRev = c1), "main", baseExists = false))
        assertEquals(null to Location.File("r", "a.md", c2), FileCompare.sides(Location.Diff("r", "a.md", c2, baseRev = null), "main", baseExists = true))
        assertEquals(Location.File("r", "a.md", c1) to null, FileCompare.sides(Location.Diff("r", "a.md", c2, baseRev = c1, deleted = true), "main", baseExists = true))
        // ملفان، أحدهما محلي، والأصل باسم الفرع
        val files = Location.Diff("r", "b.md", LocalFiles.REV, baseRev = "main", basePath = "a.md", files = true)
        assertEquals(Location.File("r", "a.md") to Location.File("r", "b.md", local = true), FileCompare.sides(files, "main", baseExists = true))
    }
}
