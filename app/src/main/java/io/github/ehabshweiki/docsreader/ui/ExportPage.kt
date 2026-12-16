package io.github.ehabshweiki.docsreader.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.ehabshweiki.docsreader.R
import io.github.ehabshweiki.docsreader.core.ExportLabels
import io.github.ehabshweiki.docsreader.core.GitRepo
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.PageExport
import io.github.ehabshweiki.docsreader.core.RepoEntry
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

    /**
     * طلب التصدير للعارض: يبنيه [PageExport.request] في core، بنصوص التطبيق ولغته ووقته. يقرأ git،
     * فيُستدعى خارج الخيط الرئيسي.
     */
    fun request(context: Context, git: GitRepo?, repo: RepoEntry, loc: Location, title: String, rtl: Boolean, details: Boolean, layout: String?): JSONObject {
        val now = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
        val labels = ExportLabels(
            local = context.getString(R.string.local_badge),
            newSide = { context.getString(R.string.export_new_side, it) },
            baseSide = { context.getString(R.string.export_base_side, it) },
            noBase = context.getString(R.string.export_no_base),
            footer = context.getString(R.string.export_footer, context.getString(R.string.app_name), now),
            added = context.getString(R.string.added),
            removed = context.getString(R.string.removed),
            modified = context.getString(R.string.modified),
            commitDate = { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it * 1000)) },
        )
        val json = PageExport.request(git, repo, loc, title, rtl, details, layout, Locale.getDefault().toLanguageTag(), labels)
        return JSONObject(json.toString())
    }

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

    /** يفتح الصفحة المحفوظة في تطبيق يعرض HTML، المتصفح عادة (P4.36). false إن لم يوجد. */
    fun open(context: Context, uri: Uri): Boolean {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, PageExport.MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        view.clipData = ClipData.newRawUri(null, uri)
        return try {
            context.startActivity(view)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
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
