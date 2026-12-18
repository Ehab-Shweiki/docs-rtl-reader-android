package io.github.ehabshweiki.repolens.core

/**
 * وصف مقارنة ملفين مختلفين ([Location.Diff.files]) للتطبيقين (P4.42)، بترتيب يقارب مقارنة نسختين من ملف
 * واحد ([CompareInfo]): الملفان المقارَنان «قديم → جديد» ومعهما المدى إن كانت كل جهة commit مختلفاً، ثم
 * المستودع، ثم الملف القديم بمساره ونسخته، ثم الجديد كذلك، ثم مؤلف الأحدث وتاريخه ورسالته.
 *
 * جهة محلية ([LocalFiles.REV]) لا commit لها، فيُكتفى بالجهة الأخرى في المؤلف والتاريخ والرسالة.
 */
data class FilesCompareInfo(
    /** مسار الملف القديم (الأصل) والجديد. */
    val basePath: String,
    val path: String,
    /** نسخة كل جهة؛ null لملف محلي أو لنسخة لم تُوجد في المستودع. */
    val base: CommitInfo?,
    val head: CommitInfo?,
    val baseLocal: Boolean,
    val headLocal: Boolean,
    /** المدى بين الجهتين حين تكون كلٌّ منهما commit والاثنان مختلفان؛ وإلا null. */
    val compare: CompareInfo?,
) {
    /** «a.md → b.md»: اسم القديم ثم الجديد. */
    val names: String get() = name(basePath) + " → " + name(path)

    /** الأحدث بوقته إن اختلفت النسختان، وإلا النسخة الوحيدة المعروفة؛ null إن كانت الجهتان محليتين. */
    val newer: CommitInfo? get() = compare?.newer ?: head ?: base

    /** نسختان مختلفتان: الرسالة «رسالة الأحدث» لا «الرسالة». */
    val twoVersions: Boolean get() = compare != null

    /** مسار الملف القديم وتحته نسخته («معرّف  عنوان»، أو [localLabel] لملف محلي). */
    fun baseLine(localLabel: String): String = line(basePath, base, baseLocal, localLabel)

    /** مسار الملف الجديد وتحته نسخته. */
    fun headLine(localLabel: String): String = line(path, head, headLocal, localLabel)

    companion object {
        private fun name(p: String) = p.substringAfterLast('/')

        private fun line(path: String, c: CommitInfo?, local: Boolean, localLabel: String): String {
            val version = when {
                local -> localLabel
                c != null -> c.shortId + "  " + c.shortMessage
                else -> null
            }
            return listOfNotNull(path, version).joinToString("\n")
        }

        /** وصف بلا قراءة من المستودع (قبل اكتمالها): المساران وحدهما. */
        fun unread(d: Location.Diff): FilesCompareInfo =
            FilesCompareInfo(d.basePath ?: d.path, d.path, null, null, LocalFiles.isLocalRev(d.baseRev), LocalFiles.isLocalRev(d.rev), null)

        /**
         * يقرأ جهتي [d] من المستودع. نسخة null تعني رأس الفرع [branch]، وعليه تُعدّ أرقام المدى (لا أرقام
         * في استنساخ سطحي، كما في [CompareInfo.read]).
         */
        fun read(git: GitRepo, d: Location.Diff, branch: String): FilesCompareInfo {
            fun commit(rev: String?): CommitInfo? = if (LocalFiles.isLocalRev(rev)) null else git.commit(rev ?: branch)
            val base = commit(d.baseRev)
            val head = commit(d.rev)
            val cmp = if (base != null && head != null && base.id != head.id) CompareInfo.read(git, base.id, head.id, branch) else null
            return unread(d).copy(base = base, head = head, compare = cmp)
        }
    }
}
