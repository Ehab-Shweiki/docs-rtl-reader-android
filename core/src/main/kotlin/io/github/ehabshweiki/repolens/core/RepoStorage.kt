package io.github.ehabshweiki.repolens.core

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** ما يشغله مجلد على القرص: مجموع أحجام ملفاته وعددها. */
data class DiskUsage(val bytes: Long = 0, val files: Int = 0) {
    operator fun plus(other: DiskUsage) = DiskUsage(bytes + other.bytes, files + other.files)
}

/**
 * أين تُحفظ المستودعات تحت مجلد بيانات التطبيق ([base])، وكم يشغل كل منها. التخطيط نفسه لأندرويد
 * (`filesDir`) ولسطح المكتب (مجلد بيانات المستخدم).
 */
object RepoStorage {
    /** مجلد نسخ git المجرّدة (bare): مستودع في مجلد باسم [RepoEntry.dirName]. */
    const val REPOS = "repos"

    fun reposRoot(base: File): File = File(base, REPOS)

    fun gitDir(base: File, entry: RepoEntry): File = File(reposRoot(base), entry.dirName)

    /** مجلد الملفات المحلية (خارج git) لكل مستودع، بالاسم نفسه: [LocalFiles]. */
    const val LOCAL = "local"

    fun localRoot(base: File): File = File(base, LOCAL)

    fun localDir(base: File, entry: RepoEntry): File = File(localRoot(base), entry.dirName)

    /** الملفات المفتوحة من خارج التطبيق (P4.51)، خارج كل مستودع. */
    const val OPENED = "opened"

    fun openedRoot(base: File): File = File(base, OPENED)

    /**
     * يجمع أحجام الملفات تحت [dir] وعددها. الروابط الرمزية لا تُتبع ولا تُعدّ (لا يُحسب ما خارج المجلد)،
     * ومجلد غير موجود صفر. يُستدعى خارج الخيط الرئيسي: مستودع كبير فيه آلاف الملفات.
     */
    fun measure(dir: File): DiskUsage {
        val root = dir.toPath()
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return if (Files.isRegularFile(root, LinkOption.NOFOLLOW_LINKS)) DiskUsage(Files.size(root), 1) else DiskUsage()
        }
        var bytes = 0L
        var files = 0
        dir.walkTopDown()
            .onEnter { it == dir || !Files.isSymbolicLink(it.toPath()) }
            .forEach { f ->
                val p = f.toPath()
                if (Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) {
                    bytes += runCatching { Files.size(p) }.getOrDefault(0L)
                    files++
                }
            }
        return DiskUsage(bytes, files)
    }
}
