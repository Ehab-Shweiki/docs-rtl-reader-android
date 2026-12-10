package io.github.ehabshweiki.docsreader.core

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
 * مطابِق نص في سطر: يتجاهل حالة الأحرف وتشكيل العربية (الفتحة والضمة والكسرة والشدة والسكون وما شابهها)
 * والتطويل (ـ)، فيجد «الكتاب» في «الْكِتَابُ» والعكس. دالة نقية تُختبر على JVM.
 */
class TextMatcher(query: String) {
    private val needle: String = fold(query.trim())

    val isEmpty: Boolean get() = needle.isEmpty()

    /** أول تطابق في [line]، أو null. النطاق في السطر الأصلي، ويشمل ما يتبع آخر حرف مطابق من تشكيل. */
    fun find(line: String): LineMatch? {
        if (needle.isEmpty()) return null
        if (line.none(::isMark)) {
            val i = line.indexOf(needle, ignoreCase = true)
            return if (i < 0) null else LineMatch(i, i + needle.length)
        }
        // سطر فيه تشكيل: يُطابَق على نسخة مجرّدة منه، وتُرجَّع الإزاحات إلى الأصل
        val folded = StringBuilder(line.length)
        val origin = IntArray(line.length)
        for ((i, c) in line.withIndex()) {
            if (isMark(c)) continue
            origin[folded.length] = i
            folded.append(Character.toLowerCase(c))
        }
        val j = folded.indexOf(needle)
        if (j < 0) return null
        var end = origin[j + needle.length - 1] + 1
        while (end < line.length && isMark(line[end])) end++
        return LineMatch(origin[j], end)
    }

    companion object {
        /** التشكيل والتطويل: يُحذف قبل المطابقة. */
        private fun isMark(c: Char) = c in 'ً'..'ٟ' || c == 'ٰ' || c == 'ـ' || c in 'ۖ'..'ۭ'

        /** حرف بحرف (فلا يتغيّر الطول)، كي تبقى الإزاحات صالحة للنص الأصلي. */
        private fun fold(s: String): String = buildString { for (c in s) if (!isMark(c)) append(Character.toLowerCase(c)) }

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
