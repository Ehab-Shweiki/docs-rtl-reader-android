package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PathSearchTest {
    private val files = listOf(
        "README.md",
        "docs/README.md",
        "docs/adr/0001-native-shell.md",
        "docs/adr/0002-jgit.md",
        "docs/roadmap/phase-4-polish.md",
        "docs2/notes.md",
        "src/App.kt",
        "src/ui/AppScreen.kt",
        "دليل/دليل-المستخدم.md",
    )

    private fun paths(q: String, dir: String = "", deleted: List<String> = emptyList(), limit: Int = 200) =
        PathSearch.find(files, deleted, dir, q, limit).hits.map { it.path }

    @Test
    fun aNameIsFoundIgnoringCaseAndFoldersAreFoundToo() {
        val hits = PathSearch.find(files, emptyList(), "", "ADR").hits
        // الاسم هو ما يُطابَق: المجلد «adr» لا ملفاته (ليس في أسمائها «adr»)
        assertEquals(listOf(PathHit("docs/adr", isDir = true)), hits)
        assertEquals(listOf("docs/roadmap/phase-4-polish.md"), paths("POLISH"))
    }

    @Test
    fun onlyWhatIsUnderTheOpenPathIsSearchedAndASiblingWithTheSamePrefixIsNot() {
        assertEquals(listOf("docs/README.md"), paths("readme", dir = "docs"))
        assertEquals(listOf("docs2/notes.md"), paths("notes", dir = "docs2"))
        assertTrue(paths("notes", dir = "docs").isEmpty())
        // المجلد المفتوح نفسه ليس نتيجة
        assertFalse(paths("docs", dir = "docs").contains("docs"))
    }

    @Test
    fun theBestMatchComesFirst() {
        // الاسم المطابق تماماً، ثم ما يبدأ به الاسم، ثم ما يحويه؛ وعند التساوي الأقل عمقاً
        // «App.kt» و«AppScreen.kt» كلاهما يبدأ بـ app: الأقل عمقاً أولاً
        assertEquals(listOf("src/App.kt", "src/ui/AppScreen.kt"), paths("app", dir = "src"))
        assertEquals(listOf("README.md", "docs/README.md"), paths("readme.md"))
        assertEquals(listOf("src/App.kt"), paths("app.kt"))
    }

    @Test
    fun everyWordMustMatchAndAWordWithASlashMatchesThePath() {
        assertEquals(listOf("docs/adr/0002-jgit.md"), paths("0002 jgit"))
        assertTrue(paths("0002 shell").isEmpty())
        assertEquals(listOf("docs/adr", "docs/adr/0001-native-shell.md", "docs/adr/0002-jgit.md"), paths("docs/adr"))
        // المسار النسبي إلى المجلد المفتوح، لا المسار كله
        assertEquals(listOf("docs/adr/0001-native-shell.md", "docs/adr/0002-jgit.md"), paths("adr/00", dir = "docs"))
    }

    @Test
    fun anEmptyQueryFindsNothingAndTheLimitKeepsTheTotal() {
        assertTrue(paths("").isEmpty())
        assertTrue(paths("   ").isEmpty())
        val r = PathSearch.find(files, emptyList(), "", "md", limit = 2)
        assertEquals(2, r.hits.size)
        assertEquals(files.count { "md" in it.substringAfterLast('/') }, r.total)
    }

    @Test
    fun deletedFilesAreFoundWhileComparingAndAFolderOfOnlyDeletedFilesIsDeleted() {
        val gone = listOf("docs/old/a.md", "docs/old/b.md", "docs/adr/0003-gone.md")
        val hits = PathSearch.find(files, gone, "", "old").hits
        assertEquals(listOf(PathHit("docs/old", isDir = true, deleted = true)), hits)
        val a = PathSearch.find(files, gone, "", "a.md").hits.associateBy { it.path }
        assertTrue(a.getValue("docs/old/a.md").deleted)
        // مجلد فيه ملف حي وملف محذوف يبقى حياً
        val adr = PathSearch.find(files, gone, "", "adr").hits.single { it.isDir }
        assertFalse(adr.deleted)
        assertTrue(PathSearch.find(files, gone, "", "0003").hits.single().deleted)
    }

    @Test
    fun arabicNamesAreFound() {
        assertEquals(listOf("دليل", "دليل/دليل-المستخدم.md"), paths("دليل"))
        assertEquals(listOf("دليل/دليل-المستخدم.md"), paths("المستخدم"))
    }
}
