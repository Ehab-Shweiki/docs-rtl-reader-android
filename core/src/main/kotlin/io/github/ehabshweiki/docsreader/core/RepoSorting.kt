package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable
import java.util.Locale

/** بمَ تُرتَّب المستودعات في الصفحة الرئيسية. */
@Serializable
enum class RepoSort { ADDED, OPENED, NAME }

/** ترتيب المستودعات: دالة نقية بلا أندرويد، لتُختبر على JVM. */
object RepoSorting {
    /**
     * الاتجاه الذي يبدأ به كل ترتيب حين يختاره المستخدم: الإضافة من الأقدم (كما كانت القائمة دائماً)،
     * والفتح من الأحدث (ما فتحه للتو أولاً)، والاسم من الألف إلى الياء.
     */
    fun defaultAscending(sort: RepoSort): Boolean = sort != RepoSort.OPENED

    /**
     * يرتّب [repos] بمفتاح [sort]. مستودع لم يُفتح قط يُعدّ فتحه وقت إضافته، فيبقى قريباً ممّا أُضيف حديثاً.
     * عند تساوي المفتاح يُفصل بوقت الإضافة ثم بالمعرّف، فلا يتبدّل ترتيب المتساويين من مرة لأخرى.
     */
    fun sort(repos: List<RepoEntry>, sort: RepoSort, ascending: Boolean): List<RepoEntry> {
        val key: Comparator<RepoEntry> = when (sort) {
            RepoSort.ADDED -> compareBy { it.addedAt }
            RepoSort.OPENED -> compareBy { it.lastOpenedAt ?: it.addedAt }
            RepoSort.NAME -> compareBy { it.name.lowercase(Locale.ROOT) }
        }
        val tie = compareBy<RepoEntry>({ it.addedAt }, { it.id })
        val ordered = if (ascending) key else key.reversed()
        return repos.sortedWith(ordered.then(tie))
    }
}
