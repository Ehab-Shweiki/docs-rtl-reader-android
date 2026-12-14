package io.github.ehabshweiki.docsreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSearchTest {
    private fun found(line: String, query: String, options: SearchOptions = SearchOptions()): String? =
        TextMatcher(query, options).find(line)?.let { line.substring(it.start, it.end) }

    private val case = SearchOptions(matchCase = true)
    private val word = SearchOptions(wholeWord = true)
    private val regex = SearchOptions(regex = true)

    @Test
    fun matchCaseFindsOnlyTheSameLetters() {
        assertEquals("Hello", found("hello and Hello", "Hello", case))
        assertNull(found("hello only", "Hello", case))
        // حالة الأحرف لا تمسّ التشكيل: يُتجاهل دائماً
        assertEquals("الْكِتَابُ", found("هذا الْكِتَابُ", "الكتاب", case))
    }

    @Test
    fun aWholeWordIsNotPartOfAnotherWordInAnyLanguage() {
        assertEquals(10, TextMatcher("cat", word).find("concatcat cat")?.start)
        assertNull(found("concatenate", "cat", word))
        assertEquals("cat", found("(cat)", "cat", word))
        assertNull(found("cat_name", "cat", word))
        // العربية: «كتاب» داخل «الكتاب» ليست كلمة كاملة؛ والتشكيل بعدها لا يجعلها جزءاً من كلمة
        assertNull(found("هذا الكتاب", "كتاب", word))
        assertEquals("كتابٌ", found("هذا كتابٌ جديد", "كتاب", word))
        assertEquals("Cat", found("A Cat sat", "cat", word))
    }

    @Test
    fun aRegularExpressionIsMatchedOnTheLineWithoutDiacritics() {
        assertEquals("120 ms", found("took 120 ms in all", "\\d+ ms", regex))
        // بلا حالة الأحرف افتراضياً، ومعها حين تُطلب
        assertEquals("ERROR", found("an ERROR here", "error|warn", regex))
        assertNull(found("an ERROR here", "error|warn", regex.copy(matchCase = true)))
        assertEquals("الْكِتَابُ", found("هذا الْكِتَابُ", "ال(كتاب|مكتبة)", regex))
        // كلمة كاملة مع التعبير
        assertEquals("is", found("this is", "i\\w", regex.copy(wholeWord = true)))
        // تطابق فارغ لا يُعدّ: يُبحث عن غير الفارغ بعده
        assertEquals("xx", found("abc xx", "x*", regex))
        // في وضع النص العادي رموز التعبير حروف عادية
        assertEquals("a.c", found("abc a.c", "a.c"))
    }

    @Test
    fun anInvalidExpressionSaysWhyAndFindsNothing() {
        val m = TextMatcher("a(b", regex)
        assertNotNull(m.error)
        assertTrue(m.isEmpty)
        assertNull(m.find("a(b"))
        assertNull(TextMatcher("a(b").error)
    }

    @Test
    fun aLongExpressionStopsWhenTheSearchIsCancelled() {
        // تعبير يتراجع طويلاً على سطر لا يطابقه: يُرمى SearchCancelled ما إن يُسأل فيصدق
        val m = TextMatcher("(a+)+b", regex)
        val line = "a".repeat(40)
        var thrown = false
        try {
            m.find(line) { true }
        } catch (_: SearchCancelled) {
            thrown = true
        }
        assertTrue(thrown)
        assertEquals("aab", found("xaab", "(a+)+b", regex))
    }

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
