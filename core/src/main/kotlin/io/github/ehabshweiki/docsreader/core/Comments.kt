package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.eclipse.jgit.diff.HistogramDiff
import org.eclipse.jgit.diff.RawText
import org.eclipse.jgit.diff.RawTextComparator
import java.io.File

/** أنواع التعليق الأربعة (ADR-0005). تُرسَل بادئةً في نص التعليق، فلا تحتاج إعداداً في المستودع. */
@Serializable
enum class CommentType { NOTE, QUESTION, SUGGESTION, ERROR }

/** سطور من ملف: line و lineEnd يبدآن من 1، و lineEnd داخل في المدى. */
@Serializable
data class LineRange(val line: Int, val lineEnd: Int) {
    init {
        require(line >= 1 && lineEnd >= line) { "bad line range $line-$lineEnd" }
    }

    val count: Int get() = lineEnd - line + 1
    override fun toString() = if (line == lineEnd) "$line" else "$line-$lineEnd"
}

/** الأشكال الثلاثة التي يأخذها التعليق على GitHub (ADR-0005). */
@Serializable
enum class CommentTarget { REVIEW, COMMIT, ISSUE }

/** ما صار إليه التعليق بعد إرساله. */
@Serializable
data class Sent(
    val target: CommentTarget,
    /** رابط التعليق أو الـ Issue على GitHub. */
    val url: String,
    val at: Long,
    /** رقم الـ Pull Request أو الـ Issue؛ null لتعليق على commit. */
    val number: Int? = null,
    /** معرّف التعليق عند GitHub، لمطابقته مع ما يُقرأ منه لاحقاً. */
    val remoteId: Long? = null,
)

/** آخر رفض من GitHub يحتاج تصرّفاً من المستخدم (صلاحية ناقصة مثلاً). انقطاع الاتصال لا يُسجَّل هنا. */
@Serializable
data class SendFailure(
    val kind: GitHubErrorKind,
    val message: String,
    val status: Int? = null,
    val permission: String? = null,
)

/** ردّ على تعليق قُرئ من GitHub. */
@Serializable
data class ReplyTo(
    /** معرّف أول تعليق في النقاش عند GitHub. */
    val id: Long,
    /** رقم الـ Pull Request لنقاش مراجعة؛ null لغيره. */
    val pull: Int? = null,
    val author: String = "",
    /** رقم الـ Issue (أو الـ Pull Request لمحادثته العامة) لردّ يُرسَل تعليقاً عليه؛ null لغيره. */
    val issue: Int? = null,
)

/**
 * تعليق كتبه المستخدم على سطور من ملف. موضعه commit محدَّد وسطور فيه، فيبقى دقيقاً مهما
 * تحرّك الفرع بعده. يُحفظ على الجهاز أولاً، ثم يُرسَل إلى GitHub حين يطلب المستخدم.
 */
/** عنصر آخر في التعليق نفسه (في الملف نفسه): سطوره ونصها حين كُتب التعليق. */
@Serializable
data class Part(val line: Int, val lineEnd: Int, val quote: String) {
    val range: LineRange get() = LineRange(line, lineEnd)
}

@Serializable
data class Comment(
    val id: String,
    val repoId: String,
    val path: String,
    /** معرّف الـ commit الذي كُتب عليه التعليق (SHA كامل). */
    val commit: String,
    val line: Int,
    val lineEnd: Int,
    val type: CommentType,
    val body: String,
    /** نص السطور كما كانت حين كُتب التعليق: يُقتبس في الإرسال، ويُعرض إن تغيّر الملف بعده. */
    val quote: String,
    /** للنوع SUGGESTION: النص المقترح بدل السطور. */
    val suggestion: String? = null,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    /** الفرع الذي كان معروضاً بآخر نسخة منه؛ null إن كُتب التعليق على commit بعينه. يحدّد أين يُرسَل. */
    val branch: String? = null,
    /** طلب المستخدم إرساله وهو ينتظر الاتصال أو دوره. */
    val queued: Boolean = false,
    /** طلب المستخدم إرساله Issue مهما كان موضعه. */
    val asIssue: Boolean = false,
    val failure: SendFailure? = null,
    val sent: Sent? = null,
    /** غير null لردّ على تعليق من GitHub: يُرسَل إلى النقاش نفسه بلا بادئة نوع. */
    val replyTo: ReplyTo? = null,
    /** عناصر أخرى يشملها التعليق نفسه، بعد العنصر الأول ([line]..[lineEnd]). تُذكر في نصه برابط ثابت لكل منها. */
    val more: List<Part> = emptyList(),
    /** جملة محدّدة داخل العنصر عُلِّق عليها: تُقتبس في أول التعليق المرسَل. */
    val sentence: String? = null,
) {
    val range: LineRange get() = LineRange(line, lineEnd)
    val isSent: Boolean get() = sent != null
}

/** حفظ التعليقات في ملف JSON مستقل عن حالة التطبيق، بكتابة ذرّية. */
class CommentStore(private val file: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }
    private val serializer = ListSerializer(Comment.serializer())

    fun load(): List<Comment> = try {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyList()
    } catch (_: Exception) {
        // ملف تالف: نحتفظ بنسخة منه، فالتعليقات كتبها المستخدم بيده
        file.copyTo(File(file.parentFile, file.name + ".broken"), overwrite = true)
        emptyList()
    }

    @Synchronized
    fun save(comments: List<Comment>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(serializer, comments))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}

object CommentLines {
    private fun lines(text: String): List<String> = text.split('\n').map { it.removeSuffix("\r") }

    /** نص السطور المطلوبة من ملف، أو null إن خرج المدى عن الملف. */
    fun source(text: String, range: LineRange): String? {
        val all = lines(text)
        if (range.lineEnd > all.size) return null
        return all.subList(range.line - 1, range.lineEnd).joinToString("\n")
    }

    /**
     * يحذف الأسطر الفارغة من طرفي المدى: العارض يعطي حدود الكتلة كما يراها محلّل Markdown،
     * وقد تشمل سطراً فارغاً بعدها. null إن كان المدى كله فارغاً أو خارج الملف.
     */
    fun trim(text: String, range: LineRange): LineRange? {
        val all = lines(text)
        var from = range.line
        var to = minOf(range.lineEnd, all.size)
        while (from <= to && all[from - 1].isBlank()) from++
        while (to >= from && all[to - 1].isBlank()) to--
        return if (from > to) null else LineRange(from, to)
    }

    /**
     * أين صارت سطور من نسخة قديمة في نسخة جديدة من الملف نفسه.
     * null إن تغيّرت السطور نفسها أو حُذفت أو أُدخل بينها شيء: التعليق حينها «قديم» ولا يُرسم على النسخة الجديدة.
     */
    fun map(oldText: String, newText: String, range: LineRange): LineRange? {
        val a = RawText(oldText.toByteArray(Charsets.UTF_8))
        if (range.lineEnd > a.size()) return null
        if (oldText == newText) return range
        val b = RawText(newText.toByteArray(Charsets.UTF_8))
        // بترقيم يبدأ من 0 ونهاية خارجة، كما في JGit
        val start = range.line - 1
        val end = range.lineEnd
        var shift = 0
        for (edit in HistogramDiff().diff(RawTextComparator.DEFAULT, a, b)) {
            when {
                // تغيير قبل المدى (ومنه إدراج قبل أول سطر فيه): يزيح المدى
                edit.endA <= start -> shift += edit.lengthB - edit.lengthA
                // تغيير بعد المدى (ومنه إدراج بعد آخر سطر فيه)
                edit.beginA >= end -> break
                else -> return null
            }
        }
        return LineRange(range.line + shift, range.lineEnd + shift)
    }
}

/** تعليق وموضعه في النسخة المعروضة من الملف. */
data class CommentMark(val comment: Comment, val range: LineRange)

object CommentPlacement {
    /**
     * أين تُرسم تعليقات ملف على نسخة معيّنة منه. التعليق المكتوب على النسخة نفسها يبقى في سطوره،
     * وغيره يُتبَّع بالمقارنة بين النسختين. ما لا يُعثر على سطوره (تغيّرت، أو لم تعد نسخته
     * موجودة محلياً) لا يظهر هنا: هو «قديم» ويُفتح على نسخته من قائمة التعليقات.
     * [read] يعيد نص الملف في commit، أو null إن لم يوجد.
     */
    fun place(comments: List<Comment>, commit: String, read: (commit: String) -> String?): List<CommentMark> =
        locate(comments, commit, { Anchor(it.commit, it.line, it.lineEnd) }, read).map { (c, range) -> CommentMark(c, range) }

    /** الأساس المشترك لتعليقات المستخدم ولتعليقات GitHub: كل عنصر له موضع (commit وسطور). */
    fun <T> locate(items: List<T>, commit: String, anchor: (T) -> Anchor, read: (commit: String) -> String?): List<Pair<T, LineRange>> {
        val texts = HashMap<String, String?>()
        fun text(c: String): String? = if (c in texts) texts[c] else runCatching { read(c) }.getOrNull().also { texts[c] = it }
        return items.mapNotNull { item ->
            val a = anchor(item)
            val range = if (a.commit == commit) {
                a.range
            } else {
                val old = text(a.commit) ?: return@mapNotNull null
                val new = text(commit) ?: return@mapNotNull null
                CommentLines.map(old, new, a.range) ?: return@mapNotNull null
            }
            item to range
        }
    }
}
