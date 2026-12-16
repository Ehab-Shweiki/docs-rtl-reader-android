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

    /** سجلّ ملف أُعيدت تسميته: d وc باسمه الجديد، وb وa باسمه القديم؛ الأحدث أولاً. */
    private val log = listOf(
        fc("d", "docs/new.md", "c", "رابعة"),
        fc("c", "docs/new.md", "b", "ثالثة"),
        fc("b", "docs/old.md", "a", "ثانية"),
        fc("a", "docs/old.md", null, "أولى"),
    )

    @Test
    fun aTapComparesThatVersionWithTheCurrentFileAndOnTheCurrentShowsWhatItsCommitChanged() {
        // المرجع الحالي (أول السجلّ): الملف المفتوح نفسه برأس الفرع مقارنةً بنسخة السطر الملموس وبمساره فيها
        val d = FileHistory.tap("r", "docs/new.md", null, log, 2)!!
        assertEquals(FileHistory.withCurrent("r", "docs/new.md", null, log[2]), d)
        assertNull(d.rev)
        assertEquals("docs/old.md", d.basePath)
        // والمفتوح بنسخة محددة يبقى بها
        assertEquals("c1", FileHistory.tap("r", "docs/new.md", "c1", log, 3)!!.rev)
        // لمسة على الحالية نفسها: ما غيّره commitها
        assertEquals(FileHistory.withPrevious("r", log[0], log[1]), FileHistory.tap("r", "docs/new.md", null, log, 0))
        assertNull(FileHistory.tap("r", "docs/new.md", null, log, 9))
    }

    @Test
    fun withAnotherReferenceATapComparesTheTwoVersionsOlderFirst() {
        // المرجع السطر 1: لمسة على أقدم منه أو أحدث، والأقدم أصل في الحالين
        val older = FileHistory.tap("r", "docs/new.md", null, log, 3, refIndex = 1)!!
        assertEquals(log[1].commit.id to log[3].commit.id, older.rev to older.baseRev)
        assertEquals("docs/new.md" to "docs/old.md", older.path to older.basePath)
        val newer = FileHistory.tap("r", "docs/new.md", null, log, 0, refIndex = 1)!!
        assertEquals(log[0].commit.id to log[1].commit.id, newer.rev to newer.baseRev)
        // ولمسة على المرجع: ما غيّره commitه
        assertEquals(FileHistory.withPrevious("r", log[1], log[2]), FileHistory.tap("r", "docs/new.md", null, log, 1, refIndex = 1))
    }

    @Test
    fun anotherCommitComparesThisFileOnlyBetweenTheTwoVersionsWhicheverIsChosenFirst() {
        val d = FileHistory.between("r", log[3], log[0], log)
        assertEquals(Location.Diff("r", "docs/new.md", log[0].commit.id, baseRev = log[3].commit.id, basePath = "docs/old.md", baseLabel = "a000000 أولى"), d)
        assertEquals(d, FileHistory.between("r", log[0], log[3], log))
        // خارج السجلّ: الأقدم بوقته
        val t1 = FileCommit(log[2].commit.copy(time = 1), "x.md")
        val t2 = FileCommit(log[1].commit.copy(time = 2), "y.md")
        assertEquals("x.md" to "y.md", FileHistory.between("r", t2, t1, emptyList()).let { it.basePath to it.path })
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
