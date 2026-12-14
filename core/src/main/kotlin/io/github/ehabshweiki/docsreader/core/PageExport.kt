package io.github.ehabshweiki.docsreader.core

/**
 * تصدير المعروض صفحةً واحدة (HTML) تُفتح في أي متصفح بلا التطبيق. الصفحة يبنيها العارض
 * (web/src/viewer/export.ts) ويرسلها أجزاءً؛ هنا اسم ملفها وجمع أجزائها، لأندرويد وسطح المكتب.
 */
object PageExport {
    const val MIME = "text/html"
    const val EXTENSION = ".html"

    /** أطول اسم (بلا الامتداد): أنظمة الملفات تقبل 255 بايتاً، والحرف العربي بايتان. */
    const val MAX_NAME = 100

    /** المعروض يُصدَّر إن كان نصاً منسّقاً أو شيفرة، أو مقارنةً؛ لا صورة ولا ملفاً ثنائياً. */
    fun exportable(kind: FileKind?): Boolean = kind == FileKind.MARKDOWN || kind == FileKind.CODE

    /**
     * اسم الملف المصدَّر:
     * - ملف: «README.md.html»؛
     * - مقارنة نسختين: «README.md (a1b2c3d..main).html»، الأقدم أولاً كما في git؛
     * - مقارنة ملفين: «README.md vs guide.md.html».
     * رأس الفرع يُكتب باسم الفرع، وcommit بأول سبعة أحرف، والملف المحلي «local».
     * بلا تفاصيل المستودع ([details] خطأ): لا فرع ولا commit، فمقارنة نسختين «README.md (changes).html».
     */
    fun fileName(location: Location, branch: String, details: Boolean = true): String {
        val name = when (location) {
            is Location.File -> baseName(location.path)
            is Location.Diff -> when {
                location.files -> "${baseName(location.path)} vs ${baseName(location.basePath ?: location.path)}"
                !details -> "${baseName(location.path)} (changes)"
                else -> "${baseName(location.path)} (${revLabel(location.baseRev, branch, none = "none")}..${revLabel(location.rev, branch)})"
            }
            else -> "page"
        }
        return safeName(name) + EXTENSION
    }

    /** النسخة في اسم الملف: null رأس الفرع (أو لا شيء في جهة الأصل لملف مضاف). */
    private fun revLabel(rev: String?, branch: String, none: String? = null): String = when {
        rev == null -> none ?: branch
        rev == LocalFiles.REV -> "local"
        SHA.matches(rev) -> rev.take(7)
        else -> rev
    }

    private val SHA = Regex("^[0-9a-f]{40}$")
    private val UNSAFE = Regex("""[\\/:*?"<>|\u0000-\u001f\u007f]""")

    /** اسم يقبله كل نظام ملفات (ويندوز أشدّها): بلا \ / : * ? " < > | ولا محارف تحكّم، ولا نقطة أو مسافة في آخره. */
    fun safeName(name: String): String {
        val clean = name.replace(UNSAFE, "_").replace(Regex("\\s+"), " ").trim().trimEnd('.', ' ')
        val cut = if (clean.length > MAX_NAME) clean.take(MAX_NAME).trimEnd('.', ' ') else clean
        return cut.ifEmpty { "page" }
    }

    private fun baseName(path: String) = path.substringAfterLast('/')
}

/**
 * أجزاء صفحة مصدَّرة كما ترسلها الصفحة ({index, count, data}): قد تصل بأي ترتيب، والصفحة
 * كاملة حين يصل كل جزء مرة. جزء بعدد أجزاء مختلف أو برقم خارج العدد يُرفض (رسالة من تصدير آخر).
 */
class PageChunks(val count: Int) {
    private val parts = arrayOfNulls<String>(count.coerceAtLeast(0))
    private var received = 0

    init {
        require(count > 0) { "count must be positive" }
    }

    /** يضيف جزءاً؛ يعيد الصفحة كاملة حين يكتمل آخر جزء، وإلا null. */
    fun add(index: Int, count: Int, data: String): String? {
        if (count != this.count || index !in 0 until this.count) return null
        if (parts[index] == null) received++
        parts[index] = data
        return if (received == this.count) parts.joinToString("") { it!! } else null
    }
}
