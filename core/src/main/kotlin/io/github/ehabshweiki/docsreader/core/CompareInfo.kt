package io.github.ehabshweiki.docsreader.core

/**
 * وصف مقارنة نسختين كما يظهر في رأسها، للتطبيقين (P4.38): المستودع، ثم المدى من [base] إلى [head] برقم
 * كلٍّ منهما على الفرع وما بينهما من commits، ثم كل جهة بمعرّفها وعنوانها، ثم ما بقي ورسالة الأحدث كاملة.
 */
data class CompareInfo(
    val base: CommitInfo,
    val head: CommitInfo,
    /** رقم كل جهة على الفرع (الأقدم 1)؛ null في استنساخ سطحي أو لنسخة ليست على الفرع. */
    val baseNumber: Int?,
    val headNumber: Int?,
    /** عدد الـ commits بين الطرفين دونهما؛ null إن لم تكن إحداهما سلفاً للأخرى. */
    val between: Int?,
) {
    /** الأحدث من الجهتين بوقته: رسالته الكاملة ومؤلفه وتاريخه في آخر الوصف. */
    val newer: CommitInfo get() = if (head.time >= base.time) head else base

    /** «‎#12 abc1234 → #15 def5678»: كل جهة برقمها إن عُرف ثم معرّفها القصير، الأصل أولاً. */
    val range: String get() = side(base, baseNumber) + " → " + side(head, headNumber)

    /** «معرّف  عنوان» لجهة واحدة. */
    fun line(c: CommitInfo): String = c.shortId + "  " + c.shortMessage

    companion object {
        private fun side(c: CommitInfo, n: Int?): String = (n?.let { "#$it " } ?: "") + c.shortId

        /**
         * يقرأ الجهتين من المستودع. [branch] الفرع الذي تُعدّ عليه الأرقام؛ لا أرقام بدونه ولا في استنساخ
         * سطحي (يبدأ العدّ من حدّه فيكون مضلِّلاً). null إن لم تُوجد إحدى النسختين.
         */
        fun read(git: GitRepo, base: String, head: String, branch: String?): CompareInfo? {
            val b = git.commit(base) ?: return null
            val h = git.commit(head) ?: return null
            val numbers = if (branch == null || git.isShallow) emptyMap() else git.commitNumbers(branch)
            return CompareInfo(b, h, numbers[b.id], numbers[h.id], git.commitsBetween(b.id, h.id))
        }
    }
}
