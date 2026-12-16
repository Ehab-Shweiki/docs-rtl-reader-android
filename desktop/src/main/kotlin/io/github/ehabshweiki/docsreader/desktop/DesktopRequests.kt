package io.github.ehabshweiki.docsreader.desktop

import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.LocalFiles
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.ViewerRequests
import io.github.ehabshweiki.docsreader.core.ViewerSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * ما يخص سطح المكتب في طلب العارض: نصوصه بالعربية وأصل ملفاته. البناء نفسه في core ([ViewerRequests])،
 * وهو ما يبني به أندرويد طلباته: ملف، أو نسخة منه، أو مقارنة.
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
        put("chartError", "تعذّر رسم الرسم البياني")
        put("chartTouch", "المس لتدوير الرسم")
    }

    /** يُستدعى خارج خيط الواجهة: يقرأ من git. */
    fun build(state: AppState, entry: RepoEntry, repo: GitRepo, location: Location, scrollY: Int = 0, dark: Boolean = false, local: LocalFiles? = null): ViewerSpec? =
        ViewerRequests.build(state, repo, entry, location, scrollY, labels, ChromiumViewer.rawBase(entry.id), dark, local)

    /** صفحة Issue أو Pull Request يكتبها التطبيق ([io.github.ehabshweiki.docsreader.core.ItemDocs])، بنصها. */
    fun document(state: AppState, entry: RepoEntry, repo: GitRepo, path: String, text: String, version: String, scrollY: Int = 0, dark: Boolean = false): ViewerSpec? =
        ViewerRequests.document(state, repo, entry, path, text, version, scrollY, labels, ChromiumViewer.rawBase(entry.id), dark)
}
