package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSearchTest {
    private fun found(line: String, query: String): String? =
        TextMatcher(query).find(line)?.let { line.substring(it.start, it.end) }

    @Test
    fun caseIsIgnoredAndTheMatchKeepsTheLinesOwnLetters() {
        assertEquals("Hello", found("say Hello world", "hello"))
        assertEquals("WORLD", found("say Hello WORLD", "world"))
        assertNull(found("nothing here", "hello"))
        assertNull(TextMatcher("   ").find("anything"))
        assertTrue(TextMatcher("").isEmpty)
    }

    @Test
    fun aPhraseIsMatchedAsWrittenNotWordByWord() {
        assertEquals("native shell", found("a native shell app", "native shell"))
        assertNull(found("a shell that is native", "native shell"))
    }

    @Test
    fun arabicDiacriticsAndTatweelDoNotMatter() {
        val vocalised = "هذا الْكِتَابُ مفيد"
        // الاستعلام بلا تشكيل يجد النص المشكَّل، والمطابقة تشمل التشكيل بعد آخر حرف
        assertEquals("الْكِتَابُ", found(vocalised, "الكتاب"))
        // والعكس: استعلام مشكَّل يجد نصاً بلا تشكيل
        assertEquals("الكتاب", found("هذا الكتاب مفيد", "الْكِتَابُ"))
        // التطويل
        assertEquals("الكـــتاب", found("هذا الكـــتاب", "الكتاب"))
        assertNull(found(vocalised, "المكتبة"))
    }

    @Test
    fun aLongLineIsCutAroundTheMatchAndLeadingSpaceIsDropped() {
        val short = "    indented line with word inside"
        val m = TextMatcher("word").find(short)!!
        val (text, at) = TextMatcher.snippet(short, m)
        assertEquals("indented line with word inside", text)
        assertEquals("word", text.substring(at.start, at.end))

        val long = "a".repeat(300) + " TARGET " + "b".repeat(300)
        val lm = TextMatcher("target").find(long)!!
        val (cut, lat) = TextMatcher.snippet(long, lm)
        assertTrue(cut.startsWith("…") && cut.endsWith("…"))
        assertTrue(cut.length < 200)
        assertEquals("TARGET", cut.substring(lat.start, lat.end))
    }

    @Test
    fun aMatchNearTheStartOfALongLineIsCutOnlyAtTheEnd() {
        val long = "TARGET " + "b".repeat(400)
        val m = TextMatcher("target").find(long)!!
        val (cut, at) = TextMatcher.snippet(long, m)
        assertTrue(!cut.startsWith("…") && cut.endsWith("…"))
        assertEquals("TARGET", cut.substring(at.start, at.end))
        assertNotNull(at)
    }
}
