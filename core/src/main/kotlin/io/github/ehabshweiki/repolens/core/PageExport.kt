package io.github.ehabshweiki.repolens.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * نصوص رأس الصفحة المصدَّرة وآخرها بلغة الواجهة: كل منصة تملؤها من نصوصها، والقرار في [PageExport.request].
 * @param local شارة الملف المحلي («محلي · بلا تاريخ»).
 * @param newSide سطر الجهة الجديدة في مقارنة («الجديد: …»)، و[baseSide] سطر الأصل.
 * @param noBase الأصل حين لا أصل (الملف مضاف).
 * @param footer آخر سطر في الصفحة، كاملاً بالتطبيق والوقت.
 * @param commitDate تاريخ commit بثوانيه منذ 1970.
 */
class ExportLabels(
    val local: String,
    val newSide: (String) -> String,
    val baseSide: (String) -> String,
    val noBase: String,
    val footer: String,
    val added: String,
    val removed: String,
    val modified: String,
    val commitDate: (Long) -> String,
)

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
        LocalFiles.isLocalRev(rev) -> LocalFiles.versionOf(rev)?.let { "local-v$it" } ?: "local"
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

    /** عنوان الصفحة المصدَّرة: اسم الملف، ولمقارنة ملفين «a.md ⇄ b.md». */
    fun title(location: Location): String = when (location) {
        is Location.File -> baseName(location.path)
        is Location.Diff -> if (location.files) "${baseName(location.path)} ⇄ ${baseName(location.basePath ?: location.path)}" else baseName(location.path)
        else -> "page"
    }

    /**
     * طلب التصدير للعارض (`window.viewer.exportPage`): عنوان الصفحة وسطر آخرها، وأسماء ما تغيّر، وشكل
     * المقارنة [layout] («inline» أو «split»، null كما تُعرض). ومع تفاصيل المستودع ([details]): سطور الرأس
     * (المستودع، ثم الملف أو جهتا المقارنة: المسار، واسم الفرع أو الوسم إن لم تكن commit بعينه، ثم
     * الـ commit بمعرّفه ورسالته وتاريخه) وروابط ملفاته إلى المنصة. بلا تفاصيل: العنوان وحده، فلا يظهر
     * اسم مستودع ولا فرع ولا commit. يقرأ git، فيُستدعى خارج خيط الواجهة.
     */
    fun request(
        git: GitRepo?,
        entry: RepoEntry,
        location: Location,
        title: String,
        rtl: Boolean,
        details: Boolean,
        layout: String?,
        lang: String,
        labels: ExportLabels,
    ): JsonObject {
        val lines = ArrayList<String>()
        if (details) lines += entry.remote?.let { "${it.host}/${it.owner}/${it.name}" } ?: entry.name
        fun side(path: String, rev: String?): String {
            if (LocalFiles.isLocalRev(rev)) return "$path · ${labels.local}" + (LocalFiles.versionOf(rev)?.let { " · v$it" } ?: "")
            val named = rev ?: entry.branch
            val parts = arrayListOf(path)
            if (!SHA.matches(named)) parts += named
            runCatching { git?.commit(named) }.getOrNull()?.let { c ->
                parts += listOf(c.shortId, c.shortMessage, labels.commitDate(c.time)).joinToString(" · ")
            }
            return parts.joinToString(" · ")
        }
        if (details) when (location) {
            is Location.File -> lines += side(location.path, if (location.local) location.rev ?: LocalFiles.REV else location.rev)
            is Location.Diff -> {
                lines += labels.newSide(side(location.path, location.rev))
                lines += labels.baseSide(location.baseRev?.let { side(location.basePath ?: location.path, it) } ?: labels.noBase)
            }
            else -> Unit
        }
        return buildJsonObject {
            putJsonObject("head") {
                put("title", title)
                putJsonArray("lines") { lines.forEach { add(JsonPrimitive(it)) } }
                put("footer", labels.footer)
                put("lang", lang)
                put("dir", if (rtl) "rtl" else "ltr")
            }
            putJsonObject("statLabels") {
                put("added", labels.added)
                put("removed", labels.removed)
                put("modified", labels.modified)
            }
            put("details", details)
            if (layout != null) put("layout", layout)
        }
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
