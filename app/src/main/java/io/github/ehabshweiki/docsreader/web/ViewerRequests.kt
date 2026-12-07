package io.github.ehabshweiki.docsreader.web

import android.content.Context
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.FileKind
import io.github.ehabshweiki.docsreader.core.FileKinds
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.TextDirection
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

    fun labels(context: Context): JSONObject = JSONObject()
        .put("frontMatter", context.getString(R.string.label_front_matter))
        .put("binary", context.getString(R.string.label_binary))
        .put("fileAdded", context.getString(R.string.label_file_added))
        .put("fileDeleted", context.getString(R.string.label_file_deleted))
        .put("missing", context.getString(R.string.label_missing))
        .put("folded", context.getString(R.string.label_folded, "{n}"))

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
    ): ViewerSpec? {
        val s = state.settings
        val json = JSONObject()
            .put("rawBase", ViewerWebView.rawBase(entry.id))
            .put("granularity", s.granularity)
            .put("style", JSONObject().put("fontSize", s.fontSize).put("lineHeight", s.lineHeight.toDouble()).put("wrap", s.wrapCode).put("theme", if (dark) "dark" else "light"))
            .put("labels", labels)
            .put("scrollY", scrollY)
        entry.remote?.let { json.put("repo", JSONObject().put("host", it.host).put("owner", it.owner).put("name", it.name)) }
            ?: json.put("repo", JSONObject())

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
                location.anchor?.let { json.put("anchor", it) }
                location.line?.let { json.put("line", it) }
                location.lineEnd?.let { json.put("lineEnd", it) }
                ViewerSpec("$location|$commit|$dir|$s", json, kind, commit, repo.blobId(commit, location.path))
            }
            is Location.Diff -> {
                val commit = repo.resolveCommit(location.rev ?: entry.branch)?.name ?: return null
                val base = location.baseRev?.let { repo.resolveCommit(it)?.name }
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
                base?.let { json.put("baseRev", it) }
                ViewerSpec("$location|$commit|$base|$dir|$s", json, kind, commit, null)
            }
            else -> null
        }
    }
}
