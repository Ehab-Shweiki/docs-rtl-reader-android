package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** مطابقة داخل سطر: من [start] (شاملاً) إلى [end] (غير شامل) في نص السطر الأصلي. */
data class LineMatch(val start: Int, val end: Int)

/** مطابقة في ملف: السطر ورقمه (من 1)، و[start] و[end] داخل [text] المعروض لا في السطر الأصلي. */
data class TextHit(val path: String, val line: Int, val text: String, val start: Int, val end: Int)

/**
 * نتيجة البحث في النصوص. [files] عدد الملفات التي فيها تطابق. [truncated]: بلغ البحث حدّ التطابقات الكلي
 * أو حدّ ملف واحد، فقد يكون هناك المزيد. [tooLarge]: ملفات أكبر من الحد لم تُقرأ (الثنائية الصغيرة تُتجاهل ولا تُعدّ).
 */
data class TextFound(val hits: List<TextHit>, val files: Int, val truncated: Boolean, val tooLarge: Int)

/**
 * خيارات البحث في النص كما في محررات الشيفرة: [regex] تعبير نمطي، [wholeWord] كلمة كاملة لا جزء من كلمة،
 * [matchCase] مطابقة حالة الأحرف. تُحفظ في الإعدادات، ويشترك فيها البحث في الملفات والبحث داخل الملف.
 */
@Serializable
data class SearchOptions(
    val regex: Boolean = false,
    val wholeWord: Boolean = false,
    val matchCase: Boolean = false,
)

/** أُوقف البحث (تغيّر الاستعلام أو أُغلق) في أثناء مطابقة تعبير نمطي طويلة. */
class SearchCancelled : RuntimeException("search cancelled")

/**
 * مطابِق نص في سطر: يتجاهل تشكيل العربية (الفتحة والضمة والكسرة والشدة والسكون وما شابهها) والتطويل (ـ)
 * دائماً، فيجد «الكتاب» في «الْكِتَابُ» والعكس؛ ويتجاهل حالة الأحرف إلا مع [SearchOptions.matchCase].
 * التعبير النمطي (صياغة Java) يُطبَّق على السطر بعد حذف التشكيل، والإزاحات تُرجَّع إلى الأصل.
 * تعبير غير صالح يجعل [error] سبب الخطأ و[isEmpty] صحيحاً. دالة نقية تُختبر على JVM.
 */
class TextMatcher(query: String, val options: SearchOptions = SearchOptions()) {
    private val lower = !options.matchCase
    private val needle: String = fold(query.trim(), lower && !options.regex)

    /** سبب رفض التعبير النمطي، أو null. */
    val error: String?
    private val pattern: Pattern?

    init {
        var err: String? = null
        pattern = if (options.regex && needle.isNotEmpty()) {
            try {
                Pattern.compile(needle, if (lower) Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE else 0)
            } catch (e: PatternSyntaxException) {
                err = e.description ?: e.message ?: "invalid"
                null
            }
        } else null
        error = err
    }

    val isEmpty: Boolean get() = needle.isEmpty() || error != null

    /**
     * أول تطابق غير فارغ في [line] يحقق شرط الكلمة الكاملة، أو null. النطاق في السطر الأصلي، ويشمل ما يتبع
     * آخر حرف مطابق من تشكيل. [cancelled] يُسأل في أثناء التعبير النمطي، فيُرمى [SearchCancelled] إن صدق.
     */
    fun find(line: String, cancelled: () -> Boolean = { false }): LineMatch? {
        if (isEmpty) return null
        // يُطابَق على نسخة بلا تشكيل (وبأحرف صغيرة في البحث العادي)، وتُرجَّع الإزاحات إلى الأصل
        val marks = line.any(::isMark)
        val origin = if (marks) IntArray(line.length) else null
        val text: String = if (!marks && !(lower && pattern == null)) line else buildString(line.length) {
            for ((i, c) in line.withIndex()) {
                if (isMark(c)) continue
                origin?.set(length, i)
                append(if (lower && pattern == null) Character.toLowerCase(c) else c)
            }
        }
        val (a, b) = (if (pattern != null) findPattern(pattern, text, cancelled) else findPlain(text)) ?: return null
        if (origin == null) return LineMatch(a, b)
        var end = origin[b - 1] + 1
        while (end < line.length && isMark(line[end])) end++
        return LineMatch(origin[a], end)
    }

    private fun findPlain(text: String): Pair<Int, Int>? {
        var from = 0
        while (true) {
            val i = text.indexOf(needle, from)
            if (i < 0) return null
            val e = i + needle.length
            if (wordOk(text, i, e)) return i to e
            from = i + 1
        }
    }

    private fun findPattern(p: Pattern, text: String, cancelled: () -> Boolean): Pair<Int, Int>? {
        val m = p.matcher(Watched(text, cancelled))
        var from = 0
        while (from <= text.length && m.find(from)) {
            val a = m.start()
            val e = m.end()
            if (e > a && wordOk(text, a, e)) return a to e
            from = if (e > a) a + 1 else e + 1
        }
        return null
    }

    private fun wordOk(text: String, a: Int, e: Int): Boolean =
        !options.wholeWord || ((a == 0 || !isWordChar(text[a - 1])) && (e >= text.length || !isWordChar(text[e])))

    /** نص يسأل كل بضعة آلاف حرف هل أُوقف البحث: التعبير النمطي قد يطول جداً على سطر واحد. */
    private class Watched(private val s: CharSequence, private val cancelled: () -> Boolean) : CharSequence {
        private var reads = 0
        override val length: Int get() = s.length
        override fun get(index: Int): Char {
            if (++reads and 0xFFF == 0 && cancelled()) throw SearchCancelled()
            return s[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = Watched(s.subSequence(startIndex, endIndex), cancelled)
        override fun toString(): String = s.toString()
    }

    companion object {
        /** التشكيل والتطويل: يُحذف قبل المطابقة. */
        private fun isMark(c: Char) = c in 'ً'..'ٟ' || c == 'ٰ' || c == 'ـ' || c in 'ۖ'..'ۭ'

        /** حرف الكلمة: حرف أو رقم من أي لغة أو «_». */
        private fun isWordChar(c: Char) = Character.isLetterOrDigit(c) || c == '_'

        /** يحذف التشكيل، ويصغّر الأحرف حرفاً بحرف إن طُلب (فلا يتغيّر طول الباقي). */
        private fun fold(s: String, lower: Boolean): String = buildString { for (c in s) if (!isMark(c)) append(if (lower) Character.toLowerCase(c) else c) }

        /**
         * السطر كما يُعرض في نتيجة: بلا فراغ في أوله، ومقتطعاً حول التطابق إن طال (ينتهي بـ «…» من الجهة المقتطعة).
         * يرجع النص ومكان التطابق فيه.
         */
        fun snippet(line: String, match: LineMatch, max: Int = 160): Pair<String, LineMatch> {
            val lead = line.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else minOf(it, match.start) }
            var from = lead
            var to = line.length
            if (to - from > max) {
                from = maxOf(lead, match.start - 40)
                to = minOf(line.length, maxOf(from + max, match.end))
            }
            val before = if (from > lead) "…" else ""
            val after = if (to < line.length) "…" else ""
            val text = before + line.substring(from, to).trimEnd() + after
            val shift = before.length - from
            return text to LineMatch(match.start + shift, minOf(match.end + shift, text.length))
        }
    }
}
