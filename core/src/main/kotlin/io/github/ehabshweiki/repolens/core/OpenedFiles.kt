package io.github.ehabshweiki.repolens.core

import java.io.InputStream

/** ملف فُتح من خارج التطبيق (P4.51): اسمه، ووقت آخر نسخة منه، وحجمها، وعدد نسخه السابقة. */
data class OpenedFile(val name: String, val at: Long, val size: Long, val versions: Int)

/**
 * ملفات تُفتح في التطبيق من خارجه (P4.51): من مدير الملفات أو بعد تنزيلها من المتصفح أو بمشاركتها من تطبيق
 * آخر، وفي ويندوز بالنقر المزدوج أو بسحبها إلى النافذة. تُنسخ إلى مجلد خاص بالتطبيق خارج كل مستودع
 * ([RepoStorage.openedRoot])، فتبقى بعد أن يُغلق ما فتحها، وتُعرض في العارض كالملف المحلي بالمستودع الوهمي
 * [REPO]. فتح ملف بالاسم نفسه ثانيةً (نسخة أحدث من تنزيل مثلاً) يحفظ الذي قبله نسخةً سابقة تُقارن به (P4.50).
 * و«حفظ في مستودع…» ينسخه إلى الملفات المحلية لمجلد في مستودع ([saveTo]).
 */
object OpenedFiles {
    /** المستودع الوهمي للملفات المفتوحة من خارج التطبيق: لا git له ولا فرع. */
    const val REPO = "~opened"

    fun isOpened(repoId: String?): Boolean = repoId == REPO

    fun location(path: String): Location.File = Location.File(REPO, path, local = true)

    /** امتداد يُضاف إلى اسم بلا امتداد بحسب نوعه، فيُعرف كيف يُعرض. */
    private val EXTENSIONS = mapOf(
        "text/markdown" to "md",
        "text/x-markdown" to "md",
        "text/plain" to "txt",
        "text/html" to "html",
        "text/csv" to "csv",
        "application/json" to "json",
        "application/xml" to "xml",
        "text/xml" to "xml",
        "application/x-yaml" to "yaml",
        "text/yaml" to "yaml",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/gif" to "gif",
        "image/svg+xml" to "svg",
        "image/webp" to "webp",
    )

    /**
     * اسم الملف المفتوح: اسمه الأخير نظيفاً ([LocalFiles.cleanName])، وبامتداد نوعه [mime] إن لم يكن له
     * امتداد؛ و«file» إن لم يأتِ اسم. null لاسم لا يصلح.
     */
    fun nameFor(raw: String?, mime: String? = null): String? {
        val name = raw?.let(LocalFiles::cleanName) ?: if (raw.isNullOrBlank()) "file" else return null
        if (name.substringAfterLast('/').contains('.')) return name
        val ext = mime?.substringBefore(';')?.trim()?.lowercase()?.let(EXTENSIONS::get) ?: return name
        return "$name.$ext"
    }

    /** يحفظ الملف [name] في [files] ويعيد مساره: جديداً، أو نسخةً جديدة من ملف فُتح بالاسم نفسه. */
    fun open(files: LocalFiles, name: String, input: InputStream): String {
        files.addVersion(name, input)
        return name
    }

    /** الملفات المفتوحة، الأحدث أولاً. */
    fun list(files: LocalFiles): List<OpenedFile> = files.list("").filter { !it.isDir }.map { e ->
        val versions = files.versions(e.path)
        OpenedFile(e.path, files.stamp(e.path, null), files.read(e.path)?.size?.toLong() ?: 0L, versions.size)
    }.sortedByDescending { it.at }

    /**
     * ينسخ الملف المفتوح [path] (نسخته الحالية) إلى المجلد [dir] في الملفات المحلية لمستودع ([target])، كما
     * تُضاف الملفات المحلية ([LocalFiles.place]). يعيد مساره هناك، أو null إن لم يوجد.
     */
    fun saveTo(files: LocalFiles, path: String, target: LocalFiles, dir: String, inGit: (String) -> Boolean): String? {
        val bytes = files.read(path) ?: return null
        return target.place(dir, path.substringAfterLast('/'), inGit, bytes.inputStream())
    }
}
