package io.github.ehabshweiki.docsreader.desktop

import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.FileKind
import io.github.ehabshweiki.docsreader.core.FileKinds
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.TableWidths
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** طلب عرض جاهز للعارض، ومفتاحه (لا يُعاد العرض بالمفتاح نفسه). */
data class DesktopSpec(val key: String, val json: JsonObject, val kind: FileKind, val commit: String)

/**
 * يبني طلب العارض لملف في مستودع، كما يبنيه تطبيق أندرويد (`ViewerRequests`) لملف في فرع.
 * المقارنة وما بقي من أنواع المواضع تأتي مع نقل الشاشات المشتركة (P5.2)، وحينها يُنقل هذا البناء إلى core.
 */
object DesktopRequests {
    /** نصوص يضعها العارض في الصفحة، بالعربية كما في أندرويد (values-ar). */
    val labels: JsonObject = buildJsonObject {
        put("frontMatter", "ترويسة الملف")
        put("binary", "ملف ثنائي لا يمكن عرضه.")
        put("fileAdded", "ملف جديد")
        put("fileDeleted", "حُذف هذا الملف")
        put("missing", "الملف غير موجود في هذه النسخة.")
        put("folded", "{n} سطراً دون تغيير")
        put("colNarrower", "أضيق")
        put("colWider", "أعرض")
        put("colAuto", "تلقائي")
        put("colAutoHint", "يعود العمود ليتبع الجدول")
        put("tableReset", "إعادة الجدول")
        put("done", "تم")
        put("diagramError", "تعذّر رسم المخطط")
    }

    fun file(
        state: AppState,
        entry: RepoEntry,
        repo: GitRepo,
        path: String,
        rev: String? = null,
        anchor: String? = null,
        line: Int? = null,
        dark: Boolean = false,
    ): DesktopSpec? {
        val commit = repo.resolveCommit(rev ?: entry.branch)?.name ?: return null
        val kind = FileKinds.kind(path) { repo.isBinary(commit, path) }
        val s = state.settings
        val dir = state.directions[AppState.fileKey(entry.id, path)] ?: s.defaultDirection
        val widths = JsonObject(
            TableWidths.of(state, entry.id, path).mapValues { (_, row) -> JsonArray(row.map { w -> w?.let { JsonPrimitive(it.toDouble()) } ?: JsonNull }) },
        )
        val json = buildJsonObject {
            put("rawBase", ChromiumViewer.rawBase(entry.id))
            put("granularity", s.granularity)
            put("style", buildJsonObject {
                put("fontSize", s.fontSize)
                put("lineHeight", s.lineHeight.toDouble())
                put("wrap", s.wrapCode)
                put("theme", if (dark) "dark" else "light")
                put("tableFit", s.tableFit.name.lowercase())
                put("tableFactor", s.tableFactor.toDouble())
                put("diffLayout", s.diffLayout.viewerValue)
            })
            put("labels", labels)
            put("scrollY", 0)
            put("repo", entry.remote?.let { r -> buildJsonObject { put("host", r.host); put("owner", r.owner); put("name", r.name) } } ?: JsonObject(emptyMap()))
            put("kind", when (kind) {
                FileKind.MARKDOWN -> "markdown"
                FileKind.IMAGE -> "image"
                FileKind.BINARY -> "binary"
                FileKind.CODE -> "code"
            })
            put("path", path)
            put("rev", commit)
            put("direction", dir.name.lowercase())
            put("tableWidths", widths)
            anchor?.let { put("anchor", it) }
            line?.let { put("line", it) }
        }
        return DesktopSpec("${entry.id}|$path|$commit|$anchor|$line|$dir|$dark|$s", json, kind, commit)
    }
}
