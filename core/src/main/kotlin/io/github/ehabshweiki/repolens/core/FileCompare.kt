package io.github.ehabshweiki.repolens.core

import kotlinx.serialization.Serializable

/**
 * ملف في جهة من مقارنة: مساره في مستودع ونسخته ([rev] null: رأس الفرع)، أو ملف محلي أضافه المستخدم
 * بيده ([local]، و[rev] null للحالي أو مرجع نسخة سابقة منه، P4.50).
 */
@Serializable
data class CompareSide(
    val repoId: String,
    val path: String,
    val rev: String? = null,
    val local: Boolean = false,
) {
    companion object {
        /** الملف المفتوح في [location]، إن كان ملفاً. */
        fun of(location: Location): CompareSide? = when (location) {
            is Location.File -> CompareSide(location.repoId, location.path, if (location.local) location.rev?.takeIf { LocalFiles.versionOf(it) != null } else location.rev, location.local)
            else -> null
        }
    }
}

/**
 * مقارنة أي ملفين في المستودع نفسه، لا نسختين من ملف واحد: يبدأ المستخدم من ملف ([CompareSide]) ثم
 * يختار الآخر. **الملف الذي بدأ منه هو الجهة الجديدة** والمختار هو الأصل، كما في «مقارنة مع» نسخة:
 * المقارنة تقرأ «هذا الملف مقارنةً بذاك». والجهتان تُبدَّلان بـ [swap].
 */
object FileCompare {

    /**
     * المقارنة بين [main] (الجهة الجديدة) و[other] (الأصل)، أو null إن كانا في مستودعين مختلفين أو
     * كانا الملف نفسه بالنسخة نفسها. رأس الفرع في جهة الأصل يُكتب باسم [branch]: الأصل null في
     * [Location.Diff] يعني ملفاً مضافاً لا أصل له.
     */
    fun diff(main: CompareSide, other: CompareSide, branch: String): Location.Diff? {
        if (main.repoId != other.repoId) return null
        if (sameFile(main, other, branch)) return null
        return Location.Diff(
            repoId = main.repoId,
            path = main.path,
            rev = if (main.local) main.rev ?: LocalFiles.REV else main.rev?.takeIf { it != branch },
            baseRev = if (other.local) other.rev ?: LocalFiles.REV else other.rev ?: branch,
            basePath = other.path,
            baseLabel = label(other),
            files = true,
        )
    }

    /**
     * ملف تغيّر بين نسختين ([from] إلى [to]) مفتوحاً مقارنةً، كما في قائمة «الملفات المتغيرة» لتحديث أو
     * لـ Pull Request: المحذوف يُقارَن بما كان، والمنقول بمساره القديم. [from] null: لا أصل (أول commit).
     */
    fun ofChange(repoId: String, change: FileChange, from: String?, to: String, baseLabel: String?): Location.Diff =
        if (change.kind == ChangeKind.DELETED) {
            Location.Diff(repoId, change.path, to, baseRev = from, basePath = change.path, baseLabel = baseLabel, deleted = true)
        } else {
            Location.Diff(repoId, change.path, to, baseRev = from, basePath = change.oldPath ?: change.path, baseLabel = baseLabel)
        }

    /**
     * كل جهة من مقارنة مفتوحةً وحدها بنسختها (P4.38): (القديمة، الجديدة). لنسختين من ملف واحد كما لملفين؛
     * القديمة null إن لم يكن للملف أصل ([baseExists] false، أو ملف مضاف بلا أصل)، والجديدة null لملف محذوف.
     * رأس الفرع [branch] يُفتح بلا نسخة، كما يُفتح الملف من شجرته.
     */
    fun sides(d: Location.Diff, branch: String, baseExists: Boolean): Pair<Location.File?, Location.File?> {
        fun file(path: String, rev: String?) = when {
            LocalFiles.isLocalRev(rev) -> Location.File(d.repoId, path, rev.takeIf { it != LocalFiles.REV }, local = true)
            rev == null || rev == branch -> Location.File(d.repoId, path)
            else -> Location.File(d.repoId, path, rev)
        }
        val old = d.baseRev?.takeIf { baseExists }?.let { file(d.basePath ?: d.path, it) }
        val new = if (d.deleted) null else file(d.path, d.rev)
        return old to new
    }

    /** الجهتان مبدّلتان: الأصل يصير الجهة الجديدة. لمقارنة ملفين ([Location.Diff.files]) وحدها. */
    fun swap(d: Location.Diff, branch: String): Location.Diff? {
        if (!d.files) return null
        val base = d.baseRev ?: return null
        return diff(main = sideOf(d.repoId, d.basePath ?: d.path, base), other = sideOf(d.repoId, d.path, d.rev), branch = branch)
            ?.copy(asText = d.asText)
    }

    /** الجهتان الملف نفسه بالنسخة نفسها (رأس الفرع null أو باسمه). */
    fun sameFile(a: CompareSide, b: CompareSide, branch: String): Boolean =
        a.repoId == b.repoId && a.path == b.path && a.local == b.local &&
            (if (a.local) a.rev == b.rev else (a.rev ?: branch) == (b.rev ?: branch))

    /** اسم الملف، ومعه أول سبعة من commit إن كان نسخة محددة (لا فرعاً). */
    fun label(side: CompareSide): String {
        val name = side.path.substringAfterLast('/')
        LocalFiles.versionOf(side.rev)?.takeIf { side.local }?.let { return "$name · v$it" }
        val rev = side.rev?.takeIf { !side.local && SHA.matches(it) } ?: return name
        return "$name · ${rev.take(7)}"
    }

    private fun sideOf(repoId: String, path: String, rev: String?): CompareSide =
        if (LocalFiles.isLocalRev(rev)) CompareSide(repoId, path, rev.takeIf { it != LocalFiles.REV }, local = true) else CompareSide(repoId, path, rev)

    private val SHA = Regex("[0-9a-f]{40}")
}
