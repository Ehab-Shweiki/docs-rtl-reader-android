package io.github.ehabshweiki.docsreader.web

import android.content.Context
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.FileKind
import io.github.ehabshweiki.docsreader.core.FileKinds
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.LocalFiles
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.SearchOptions
import io.github.ehabshweiki.docsreader.core.TableWidths
import io.github.ehabshweiki.docsreader.core.TextDirection
import org.json.JSONArray
import org.json.JSONObject

/** طلب عرض جاهز للعارض، مع ما يلزم الواجهة (نسخة الملف لتسجيل «آخر قراءة»). */
data class ViewerSpec(
    val key: String,
    val json: JSONObject,
    val kind: FileKind,
    /** الـ commit المعروض فعلياً (SHA). */
    val commit: String,
    /** معرّف محتوى الملف المعروض، أو null للمقارنات والملفات غير الموجودة. */
    val blob: String?,
)

object ViewerRequests {

    /** بحث داخل الملف كما يفهمه العارض. */
    fun findJson(query: String, o: SearchOptions): JSONObject =
        JSONObject().put("query", query).put("regex", o.regex).put("wholeWord", o.wholeWord).put("matchCase", o.matchCase)

    /** الإعدادات التي تغيّر العرض: خيارات البحث لا تعيده (يُعاد البحث وحده). */
    private fun viewKey(s: io.github.ehabshweiki.docsreader.core.ViewSettings): String = s.copy(searchOptions = SearchOptions()).toString()

    fun labels(context: Context): JSONObject = JSONObject()
        .put("frontMatter", context.getString(R.string.label_front_matter))
        .put("binary", context.getString(R.string.label_binary))
        .put("fileAdded", context.getString(R.string.label_file_added))
        .put("fileDeleted", context.getString(R.string.label_file_deleted))
        .put("missing", context.getString(R.string.label_missing))
        .put("folded", context.getString(R.string.label_folded, "{n}"))
        .put("colNarrower", context.getString(R.string.label_col_narrower))
        .put("colWider", context.getString(R.string.label_col_wider))
        .put("colAuto", context.getString(R.string.label_col_auto))
        .put("colAutoHint", context.getString(R.string.label_col_auto_hint))
        .put("tableReset", context.getString(R.string.label_table_reset))
        .put("done", context.getString(R.string.done))
        .put("diagramError", context.getString(R.string.label_diagram_error))

    /** عروض أعمدة الجداول التي ثبّتها المستخدم في ملف، كما يقرؤها العارض. */
    private fun tableWidths(state: AppState, repoId: String, path: String): JSONObject {
        val o = JSONObject()
        for ((key, row) in TableWidths.of(state, repoId, path)) {
            o.put(key, JSONArray().apply { row.forEach { put(it?.toDouble() ?: JSONObject.NULL) } })
        }
        return o
    }

    fun direction(state: AppState, repoId: String, path: String): TextDirection =
        state.directions[AppState.fileKey(repoId, path)] ?: state.settings.defaultDirection

    /** يُستدعى خارج الخيط الرئيسي: يقرأ من Git لتحديد نوع الملف والنسخ. */
    fun build(
        state: AppState,
        repo: GitRepo,
        entry: RepoEntry,
        location: Location,
        scrollY: Int,
        labels: JSONObject,
        dark: Boolean = false,
        /** الملفات المحلية للمستودع، لملف فُتح بـ `local` أو لمقارنة إحدى جهتيها محلية. */
        local: LocalFiles? = null,
    ): ViewerSpec? {
        val s = state.settings
        val json = JSONObject()
            .put("rawBase", ViewerWebView.rawBase(entry.id))
            .put("granularity", s.granularity)
            .put(
                "style",
                JSONObject().put("fontSize", s.fontSize).put("lineHeight", s.lineHeight.toDouble()).put("wrap", s.wrapCode)
                    .put("theme", if (dark) "dark" else "light")
                    .put("tableFit", s.tableFit.name.lowercase()).put("tableFactor", s.tableFactor.toDouble())
                    .put("diffLayout", s.diffLayout.viewerValue),
            )
            .put("labels", labels)
            .put("scrollY", scrollY)
        entry.remote?.let { json.put("repo", JSONObject().put("host", it.host).put("owner", it.owner).put("name", it.name)) }
            ?: json.put("repo", JSONObject())

        // ملف محلي: يقرؤه العارض بالمرجع ~local، ولا commit له ولا نسخة («آخر قراءة» والتعليق لا يُعرضان)
        if (location is Location.File && location.local) {
            val files = local?.takeIf { it.isFile(location.path) } ?: return null
            val kind = FileKinds.kind(location.path) { files.isBinary(location.path) }
            val dir = direction(state, entry.id, location.path)
            json.put("kind", when (kind) {
                FileKind.MARKDOWN -> if (location.asSource) "code" else "markdown"
                FileKind.IMAGE -> "image"
                FileKind.BINARY -> "binary"
                FileKind.CODE -> "code"
            })
                .put("path", location.path)
                .put("rev", LocalFiles.REV)
                .put("direction", dir.name.lowercase())
                .put("tableWidths", tableWidths(state, entry.id, location.path))
            location.anchor?.let { json.put("anchor", it) }
            location.line?.let { json.put("line", it) }
            location.lineEnd?.let { json.put("lineEnd", it) }
            location.find?.takeIf { it.isNotBlank() }?.let { json.put("find", findJson(it, s.searchOptions)) }
            // وقت التعديل في المفتاح: ملف استُبدل بآخر يُعرض من جديد
            val stamp = java.io.File(files.root, location.path).lastModified()
            return ViewerSpec("$location|local|$stamp|$dir|${viewKey(s)}", json, kind, LocalFiles.REV, null)
        }
        return when (location) {
            is Location.File -> {
                val commit = repo.resolveCommit(location.rev ?: entry.branch)?.name ?: return null
                val kind = FileKinds.kind(location.path) { repo.isBinary(commit, location.path) }
                val dir = direction(state, entry.id, location.path)
                json.put("kind", when (kind) {
                    FileKind.MARKDOWN -> if (location.asSource) "code" else "markdown"
                    FileKind.IMAGE -> "image"
                    FileKind.BINARY -> "binary"
                    FileKind.CODE -> "code"
                })
                    .put("path", location.path)
                    .put("rev", commit)
                    .put("direction", dir.name.lowercase())
                    .put("tableWidths", tableWidths(state, entry.id, location.path))
                location.anchor?.let { json.put("anchor", it) }
                location.line?.let { json.put("line", it) }
                location.lineEnd?.let { json.put("lineEnd", it) }
                location.find?.takeIf { it.isNotBlank() }?.let { json.put("find", findJson(it, s.searchOptions)) }
                ViewerSpec("$location|$commit|$dir|${viewKey(s)}", json, kind, commit, repo.blobId(commit, location.path))
            }
            is Location.Diff -> {
                // جهة محلية (مقارنة ملفين): يقرؤها العارض بالمرجع ~local كما يقرأ الملف المحلي
                val commit = if (location.localNew) LocalFiles.REV.takeIf { local?.isFile(location.path) == true } ?: return null
                else repo.resolveCommit(location.rev ?: entry.branch)?.name ?: return null
                val base = if (location.localBase) LocalFiles.REV.takeIf { local?.isFile(location.basePath ?: location.path) == true }
                else location.baseRev?.let { repo.resolveCommit(it)?.name }
                val kind = FileKinds.kind(location.path) { false }
                val dir = direction(state, entry.id, location.path)
                json.put("kind", when {
                    kind == FileKind.IMAGE -> "image"
                    kind == FileKind.MARKDOWN && !location.asText -> "mdDiff"
                    else -> "codeDiff"
                })
                    .put("path", location.path)
                    .put("rev", commit)
                    .put("basePath", location.basePath ?: location.path)
                    .put("direction", dir.name.lowercase())
                    .put("tableWidths", tableWidths(state, entry.id, location.path))
                base?.let { json.put("baseRev", it) }
                // وقت تعديل الملفات المحلية في المفتاح: ملف استُبدل بآخر يُعرض من جديد
                val stamps = listOfNotNull(
                    local?.takeIf { location.localNew }?.let { java.io.File(it.root, location.path).lastModified() },
                    local?.takeIf { location.localBase }?.let { java.io.File(it.root, location.basePath ?: location.path).lastModified() },
                ).joinToString(",")
                ViewerSpec("$location|$commit|$base|$stamps|$dir|${viewKey(s)}", json, kind, commit, null)
            }
            else -> null
        }
    }
}
