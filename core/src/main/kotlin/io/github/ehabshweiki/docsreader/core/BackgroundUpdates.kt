package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable

/**
 * التحديث في الخلفية: هل يعمل، وكل كم ساعة، وهل على شبكة غير محسوبة (Wi-Fi) فقط. الجدولة نفسها
 * للمنصة (JobScheduler في أندرويد، مؤقّت في سطح المكتب)؛ ما يُفحص وما يُخبَر به المستخدم هنا.
 */
@Serializable
data class BackgroundUpdates(
    val enabled: Boolean = false,
    val everyHours: Int = 6,
    val unmeteredOnly: Boolean = false,
) {
    /** المدة بين فحصين، في حدود ما يُعرض من خيارات. */
    val intervalMs: Long get() = everyHours.coerceIn(HOURS.first(), HOURS.last()) * HOUR

    /**
     * يُفحص المستودع إن مضى على آخر تحديث له نصف المدة على الأقل: ما حدّثه المستخدم للتو لا يُجلب
     * مرة ثانية. واستنساخ لم يكتمل (بلا تحديث قط) لا يُفحص.
     */
    fun due(entry: RepoEntry, now: Long): Boolean {
        val last = entry.lastFetchedAt ?: return false
        return now - last >= intervalMs / 2
    }

    companion object {
        /** المدد المعروضة في الإعدادات، بالساعات. */
        val HOURS = listOf(1, 3, 6, 12, 24)
        const val HOUR = 3_600_000L
    }
}

/**
 * من أين يبدأ ما تغيّر في تحديث جديد للفرع. إن كان التحديث السابق لم يره المستخدم بعد (جاء في الخلفية
 * ولم يفتح المستودع منذ ذلك) وانتهى حيث يبدأ هذا، يتصل به: فيبقى «ما تغيّر» منذ آخر مرة نظر فيها
 * المستخدم، لا منذ آخر فحص فقط.
 */
fun updateStart(previous: UpdateRecord?, branch: String, oldId: String?): String? =
    if (previous != null && previous.unseen && previous.branch == branch && previous.toRev == oldId) previous.fromRev else oldId

/** مستودع جاءه جديد لم يره المستخدم، بما تغيّر فيه منذ آخر مرة فتحه. */
data class RepoChange(val repoId: String, val name: String, val record: UpdateRecord)

/** ما يُخبَر به المستخدم بعد فحص في الخلفية: كل مستودع فيه جديد لم يره، الأحدث أولاً. */
data class UpdateNotice(val changes: List<RepoChange>) {
    /** المستودع الوحيد إن كان واحداً: يفتح الإشعار تغييراته مباشرة. */
    val single: RepoChange? get() = changes.singleOrNull()
    val files: Int get() = changes.sumOf { it.record.changedFiles }
}

/**
 * يقرر الإشعار بعد فحص: لا إشعار إلا إن جاء هذا الفحص بجديد في مستودع واحد على الأقل، فلا يتكرر
 * الإشعار نفسه في كل فحص. وإن جاء جديد، يذكر الإشعار كل ما لم يُرَ بعد، ولو جاء في فحص سابق.
 */
fun updateNotice(before: List<RepoEntry>, after: List<RepoEntry>): UpdateNotice? {
    val old = before.associate { it.id to it.lastUpdate?.toRev }
    val unseen = after.filter { it.lastUpdate?.unseen == true }
    if (unseen.none { old[it.id] != it.lastUpdate!!.toRev }) return null
    return UpdateNotice(unseen.sortedByDescending { it.lastUpdate!!.at }.map { RepoChange(it.id, it.name, it.lastUpdate!!) })
}
