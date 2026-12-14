package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** ما يفتحه سطر من سجلّ ملف، و«ما تغيّر منذ آخر قراءة»، كما في أندرويد وسطح المكتب. */
class FileHistoryTest {
    private fun fc(id: String, path: String, parent: String?, message: String = "تعديل") =
        FileCommit(CommitInfo(id.padEnd(40, '0'), message, message, "T", "t@example.com", 0, listOfNotNull(parent?.padEnd(40, '0'))), path)

    @Test
    fun aVersionIsTheFileAsItWasInThatCommit() {
        val c = fc("b", "docs/new.md", "a")
        assertEquals(Location.File("r", "docs/new.md", c.commit.id), FileHistory.version("r", c))
    }

    @Test
    fun withThePreviousCommitTheBaseIsTheParentAndThePathBeforeARename() {
        val renamed = fc("b", "docs/new.md", "a")
        val older = fc("a", "docs/old.md", null)
        val d = FileHistory.withPrevious("r", renamed, older)
        assertEquals(renamed.commit.id, d.rev)
        assertEquals("a".padEnd(40, '0'), d.baseRev)
        assertEquals("docs/old.md", d.basePath)
        assertEquals("a000000", d.baseLabel)
        // أول commit: لا أصل، فالملف كله مضاف
        val first = FileHistory.withPrevious("r", older, null)
        assertNull(first.baseRev)
        assertEquals("docs/old.md", first.basePath)
    }

    @Test
    fun withTheCurrentFileTheOpenVersionIsComparedWithThatCommit() {
        val c = fc("a", "docs/old.md", null, "أول نسخة من الدليل")
        val d = FileHistory.withCurrent("r", "docs/new.md", null, c)
        assertEquals("docs/new.md", d.path)
        assertNull(d.rev)
        assertEquals(c.commit.id, d.baseRev)
        assertEquals("docs/old.md", d.basePath)
        assertEquals("a000000 أول نسخة من الدليل", d.baseLabel)
    }

    @Test
    fun sinceLastReadIsOfferedOnlyWhenTheContentChanged() {
        val mark = ReadMark("c1", "blob1", 5)
        assertNull(FileHistory.changedSinceRead(null, "blob2"))
        assertNull(FileHistory.changedSinceRead(mark, "blob1"))
        assertNull(FileHistory.changedSinceRead(mark, null))
        assertEquals(mark, FileHistory.changedSinceRead(mark, "blob2"))
        assertEquals(Location.Diff("r", "a.md", null, baseRev = "c1", baseLabel = "آخر قراءة"), FileHistory.sinceRead("r", "a.md", mark, "آخر قراءة"))
    }

    @Test
    fun readingAFileKeepsItsMarkUntilItsContentChanges() {
        val s0 = AppState()
        val s1 = FileHistory.markRead(s0, "r", "a.md", "c1", "blob1", 10)
        assertEquals(ReadMark("c1", "blob1", 10), s1.readMarks[AppState.fileKey("r", "a.md")])
        assertSame(s1, FileHistory.markRead(s1, "r", "a.md", "c2", "blob1", 20))
        val s2 = FileHistory.markRead(s1, "r", "a.md", "c3", "blob2", 30)
        assertEquals(ReadMark("c3", "blob2", 30), s2.readMarks[AppState.fileKey("r", "a.md")])
    }
}
