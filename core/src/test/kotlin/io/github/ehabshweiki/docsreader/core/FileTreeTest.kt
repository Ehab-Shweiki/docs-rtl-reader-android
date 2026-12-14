package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileTreeTest {
    private val files = listOf("README.md", "docs/guide.md", "docs/api/ref.md", "Docs2/x.md", "a.txt", "docs/Intro.md")

    private fun show(rows: List<TreeRow>) = rows.map { r ->
        "  ".repeat(r.depth) + r.name + when (r) {
            is TreeFolder -> (if (r.open) "/ -" else "/ +") + r.files + (if (r.local) " L" else "")
            is TreeFile -> if (r.local) " L" else ""
        }
    }

    @Test
    fun foldersAreClosedAndComeFirst() {
        val t = FileTree(files)
        assertEquals(listOf("docs/ +3", "Docs2/ +1", "a.txt", "README.md"), show(t.rows(emptySet())))
        assertEquals(6, t.size)
    }

    @Test
    fun anOpenFolderShowsItsChildrenUnderIt() {
        val t = FileTree(files)
        assertEquals(
            listOf("docs/ -3", "  api/ +1", "  guide.md", "  Intro.md", "Docs2/ +1", "a.txt", "README.md"),
            show(t.rows(setOf("docs"))),
        )
        // مجلد داخل مجلد مطويّ لا يظهر ولو كان «مفتوحاً»
        assertEquals(listOf("docs/ +3", "Docs2/ +1", "a.txt", "README.md"), show(t.rows(setOf("docs/api"))))
        assertEquals("docs/api/ref.md", t.rows(setOf("docs", "docs/api")).filterIsInstance<TreeFile>().first().path)
    }

    @Test
    fun theFoldersOfAFileOpenToShowIt() {
        assertEquals(setOf("docs", "docs/api"), FileTree.ancestors("docs/api/ref.md"))
        assertEquals(emptySet<String>(), FileTree.ancestors("README.md"))
        val t = FileTree(files)
        assertTrue(t.rows(FileTree.ancestors("docs/api/ref.md")).any { it.path == "docs/api/ref.md" })
        assertEquals(setOf("docs", "docs/api", "Docs2"), t.folders)
        assertTrue(t.contains("docs/api/ref.md"))
        assertFalse(t.contains("docs/api"))
        assertFalse(t.contains("nothing.md"))
    }

    @Test
    fun localFilesAreMarkedAndAFolderOfThemToo() {
        val t = FileTree(listOf("docs/a.md"), local = listOf("docs/mine.md", "notes/n.md", "docs/a.md"))
        assertEquals(
            listOf("docs/ -2", "  a.md", "  mine.md L", "notes/ -1 L", "  n.md L"),
            show(t.rows(setOf("docs", "notes"))),
        )
        // الملف المحلي بمسار ملف في git لا يتكرر
        assertEquals(3, t.size)
    }
}
