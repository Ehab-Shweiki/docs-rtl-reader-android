package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.eclipse.jgit.diff.Edit
import org.eclipse.jgit.diff.HistogramDiff
import org.eclipse.jgit.diff.RawText
import org.eclipse.jgit.diff.RawTextComparator
import java.io.File

/**
 * ملاحظة سريعة: نص يكتبه المستخدم على عبارة ظلّلها داخل عنصر من ملف. تبقى على الجهاز ولا تُرسَل
 * إلى GitHub. لكل عبارة ملاحظتها. موضعها commit وسطور العنصر فيه، والعبارة وترتيب ظهورها في نص
 * العنصر، ونص العنصر كله حين كُتبت: بها تُتبَّع في النسخ الأخرى من الملف.
 */
@Serializable
data class Note(
    val id: String,
    val repoId: String,
    val path: String,
    /** الـ commit الذي كُتبت عليه (SHA كامل). */
    val commit: String,
    /** سطور العنصر في تلك النسخة: تبدأ من 1، والنهاية داخلة. */
    val line: Int,
    val lineEnd: Int,
    /** العبارة المظلَّلة كما تُقرأ في العارض (لا مصدر Markdown)، بمسافات مضمومة. */
    val phrase: String,
    /** أي ظهور للعبارة في نص العنصر (من 0): العبارة قد تتكرر فيه. */
    val occurrence: Int = 0,
    /** نص العنصر كله حين كُتبت: يُقارَن بالعنصر بعد تغيّره، ويُعرض إن تغيّر أو حُذف. */
    val context: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
) {
    val range: LineRange get() = LineRange(line, lineEnd)
}

/** حفظ الملاحظات في ملف JSON مستقل (notes.json)، بكتابة ذرّية. */
class NoteStore(private val file: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }
    private val serializer = ListSerializer(Note.serializer())

    fun load(): List<Note> = try {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyList()
    } catch (_: Exception) {
        // ملف تالف: نحتفظ بنسخة منه، فالملاحظات كتبها المستخدم بيده
        file.copyTo(File(file.parentFile, file.name + ".broken"), overwrite = true)
        emptyList()
    }

    @Synchronized
    fun save(notes: List<Note>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(serializer, notes))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}

/** أين صار عنصر في نسخة أخرى من الملف. */
sealed interface NoteFollow {
    /** سطوره لم تتغيّر، وقد تكون تحرّكت. */
    data class Same(val range: LineRange) : NoteFollow

    /**
     * سطوره تغيّرت أو حُذفت: [from] و[to] سطور النسخة الأخرى التي حلّت محلها (من 0، والنهاية خارجة)،
     * ومعها ما أُضيف ملاصقاً لها. [from] == [to] إن حُذفت كلها: موضعها بين سطرين.
     * يبحث العارض عن العبارة هناك.
     */
    data class Changed(val from: Int, val to: Int) : NoteFollow
}

object NoteTracking {
    /** أين صارت سطور [range] من [oldText] في [newText]؛ null إن خرجت عن الملف القديم. */
    fun follow(oldText: String, newText: String, range: LineRange): NoteFollow? {
        CommentLines.map(oldText, newText, range)?.let { return NoteFollow.Same(it) }
        val a = RawText(oldText.toByteArray(Charsets.UTF_8))
        if (range.lineEnd > a.size()) return null
        val b = RawText(newText.toByteArray(Charsets.UTF_8))
        val edits = HistogramDiff().diff(RawTextComparator.DEFAULT, a, b)
        val from = boundary(edits, range.line - 1, start = true)
        val to = boundary(edits, range.lineEnd, start = false)
        return NoteFollow.Changed(from, maxOf(from, to))
    }

    /** حدّ بين سطرين (من 0) في النسخة القديمة، في النسخة الجديدة. ما أُدرج عند الحدّ يُضمّ إلى المدى. */
    private fun boundary(edits: List<Edit>, p: Int, start: Boolean): Int {
        var shift = 0
        for (e in edits) {
            val before = e.endA < p || (e.endA == p && e.lengthA > 0)
            when {
                before -> shift += e.lengthB - e.lengthA
                // الحدّ داخل تغيير، أو إدراج عنده
                (if (start) e.beginA <= p else e.beginA < p) -> return if (start) e.beginB else e.endB
                !start && e.lengthA == 0 && e.beginA == p -> return e.endB
                else -> break
            }
        }
        return p + shift
    }
}

/** ملاحظة وموضعها في النسخة المعروضة. [follow] null: لا يُعرف موضعها (نسختها غير موجودة محلياً). */
data class NotePlace(val note: Note, val follow: NoteFollow?)

object NotePlacement {
    /**
     * مواضع ملاحظات ملف في نسخة [commit] منه. المكتوبة على النسخة نفسها في سطورها، وغيرها
     * بالمقارنة بين النسختين. [read] يعيد نص الملف في commit، أو null إن لم يوجد.
     */
    fun place(notes: List<Note>, commit: String, read: (commit: String) -> String?): List<NotePlace> {
        val texts = HashMap<String, String?>()
        fun text(c: String): String? = if (c in texts) texts[c] else runCatching { read(c) }.getOrNull().also { texts[c] = it }
        return notes.map { n ->
            val follow = if (n.commit == commit) {
                NoteFollow.Same(n.range)
            } else {
                val old = text(n.commit)
                val new = text(commit)
                if (old == null || new == null) null else NoteTracking.follow(old, new, n.range)
            }
            NotePlace(n, follow)
        }
    }
}
