package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageExportTest {
    private val sha = "0123456789abcdef0123456789abcdef01234567"

    @Test
    fun theNameSaysWhatWasExported() {
        assertEquals("README.md.html", PageExport.fileName(Location.File("r", "docs/README.md"), "main"))
        // الأقدم أولاً كما في git، والـ commit بسبعة أحرف، ورأس الفرع باسمه
        assertEquals("a.md (0123456..main).html", PageExport.fileName(Location.Diff("r", "docs/a.md", null, baseRev = sha), "main"))
        assertEquals("a.md (main..0123456).html", PageExport.fileName(Location.Diff("r", "a.md", sha, baseRev = "main"), "main"))
        // ملف مضاف: لا أصل له
        assertEquals("a.md (none..main).html", PageExport.fileName(Location.Diff("r", "a.md", null, baseRev = null), "main"))
        // مقارنة ملفين، وجهة محلية
        assertEquals("a.md vs b.md.html", PageExport.fileName(Location.Diff("r", "x/a.md", null, baseRev = "main", basePath = "y/b.md", files = true), "main"))
        assertEquals("n.md (main..local).html", PageExport.fileName(Location.Diff("r", "n.md", LocalFiles.REV, baseRev = "main"), "main"))
    }

    @Test
    fun withoutTheRepositorysDetailsTheNameSaysNoVersion() {
        assertEquals("a.md (changes).html", PageExport.fileName(Location.Diff("r", "docs/a.md", null, baseRev = sha), "feature/secret", details = false))
        assertEquals("README.md.html", PageExport.fileName(Location.File("r", "docs/README.md", sha), "main", details = false))
        assertEquals("a.md vs b.md.html", PageExport.fileName(Location.Diff("r", "x/a.md", sha, baseRev = "main", basePath = "y/b.md", files = true), "main", details = false))
    }

    @Test
    fun theNameIsSafeOnEveryFileSystem() {
        assertEquals("a_b_c_d_e_f_g_h_.md (feat_x..main).html", PageExport.fileName(Location.Diff("r", "a\\b:c*d?e\"f<g>h|.md", null, baseRev = "feat/x"), "main"))
        assertEquals("page", PageExport.safeName(" . "))
        assertEquals("x", PageExport.safeName("x. ."))
        assertEquals("a_b", PageExport.safeName("a\u0001b"))
        assertEquals("دليل الاستخدام", PageExport.safeName("دليل   الاستخدام"))
        val long = PageExport.safeName("ا".repeat(300))
        assertEquals(PageExport.MAX_NAME, long.length)
    }

    @Test
    fun onlyTextAndCodeAreExported() {
        assertTrue(PageExport.exportable(FileKind.MARKDOWN))
        assertTrue(PageExport.exportable(FileKind.CODE))
        assertFalse(PageExport.exportable(FileKind.IMAGE))
        assertFalse(PageExport.exportable(FileKind.BINARY))
        assertFalse(PageExport.exportable(null))
    }

    @Test
    fun thePartsJoinInAnyOrderAndOnlyOnce() {
        val c = PageChunks(3)
        assertNull(c.add(2, 3, "ج"))
        assertNull(c.add(0, 3, "أ"))
        assertNull(c.add(0, 3, "أ")) // مكرر: لا يُعدّ مرتين
        assertNull(c.add(1, 2, "?")) // من تصدير آخر بعدد آخر
        assertNull(c.add(5, 3, "?"))
        assertEquals("أبج", c.add(1, 3, "ب"))
        assertEquals("كل", PageChunks(1).add(0, 1, "كل"))
    }
}
