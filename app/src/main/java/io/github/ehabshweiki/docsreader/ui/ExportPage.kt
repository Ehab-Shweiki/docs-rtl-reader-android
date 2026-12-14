package io.github.ehabshweiki.docsreader.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.CommitInfo
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.LocalFiles
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.PageExport
import io.github.ehabshweiki.docsreader.core.RepoEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * ما يخص أندرويد في تصدير المعروض صفحةً (الصفحة نفسها يبنيها العارض، واسمها في [PageExport]):
 * رأسها بلغة التطبيق، وكتابتها في مجلد مؤقت تُشارَك منه، أو في ملف اختاره المستخدم.
 */
internal object PageExporter {
    private const val DIR = "exports"
    private const val KEEP_MS = 24 * 60 * 60 * 1000L
    private val SHA = Regex("^[0-9a-f]{40}$")

    /**
     * طلب التصدير للعارض: عنوان الصفحة وسطر آخرها، وأسماء ما تغيّر، وشكل المقارنة [layout] («inline»
     * أو «split»، null كما تُعرض). ومع تفاصيل المستودع ([details]): سطور الرأس (المستودع والمسار، ونسخة
     * كل جهة بمعرّفها ورسالتها وتاريخها) وروابط ملفاته إلى المنصة. يقرأ git، فيُستدعى خارج الخيط الرئيسي.
     */
    fun request(context: Context, git: GitRepo?, repo: RepoEntry, loc: Location, title: String, rtl: Boolean, details: Boolean, layout: String?): JSONObject {
        val lines = ArrayList<String>()
        if (details) lines += repo.remote?.let { "${it.host}/${it.owner}/${it.name}" } ?: repo.name
        // جهة: مسارها، واسم فرعها أو وسمها إن لم تكن commit بعينه، ثم commit بمعرّفه ورسالته وتاريخه
        fun side(path: String, rev: String?): String {
            if (rev == LocalFiles.REV) return "$path · ${context.getString(R.string.local_badge)}"
            val named = rev ?: repo.branch
            val parts = arrayListOf(path)
            if (!SHA.matches(named)) parts += named
            git?.commit(named)?.let { parts += commitLine(it) }
            return parts.joinToString(" · ")
        }
        if (details) when (loc) {
            is Location.File -> lines += side(loc.path, if (loc.local) LocalFiles.REV else loc.rev)
            is Location.Diff -> {
                lines += context.getString(R.string.export_new_side, side(loc.path, loc.rev))
                lines += context.getString(
                    R.string.export_base_side,
                    loc.baseRev?.let { side(loc.basePath ?: loc.path, it) } ?: context.getString(R.string.export_no_base),
                )
            }
            else -> Unit
        }
        val now = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
        val head = JSONObject()
            .put("title", title)
            .put("lines", JSONArray(lines))
            .put("footer", context.getString(R.string.export_footer, context.getString(R.string.app_name), now))
            .put("lang", Locale.getDefault().toLanguageTag())
            .put("dir", if (rtl) "rtl" else "ltr")
        val stats = JSONObject()
            .put("added", context.getString(R.string.added))
            .put("removed", context.getString(R.string.removed))
            .put("modified", context.getString(R.string.modified))
        return JSONObject().put("head", head).put("statLabels", stats).put("details", details).apply { if (layout != null) put("layout", layout) }
    }

    private fun commitLine(c: CommitInfo): String =
        listOf(c.shortId, c.shortMessage, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(c.time * 1000))).joinToString(" · ")

    /** يكتب الصفحة في المجلد المؤقت المشترَك (ويمحو ما صُدّر قبل يوم) ويعيد عنوانها للمشاركة. */
    fun writeShared(context: Context, name: String, html: String): Uri {
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val now = System.currentTimeMillis()
        dir.listFiles()?.filter { now - it.lastModified() > KEEP_MS }?.forEach { it.delete() }
        val file = File(dir, name)
        file.writeText(html, Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
    }

    /** يكتب الصفحة في ملف اختاره المستخدم (نافذة الحفظ في النظام). */
    fun writeTo(context: Context, uri: Uri, html: String) {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("no output for $uri")
        out.use { it.write(html.toByteArray(Charsets.UTF_8)) }
    }

    fun share(context: Context, uri: Uri, name: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType(PageExport.MIME)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, name.removeSuffix(PageExport.EXTENSION))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // بعض التطبيقات تقرأ الإذن من ClipData وحدها
        send.clipData = ClipData.newRawUri(name, uri)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
