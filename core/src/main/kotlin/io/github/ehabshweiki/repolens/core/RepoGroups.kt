package io.github.ehabshweiki.repolens.core

import java.util.Locale

/** مستودعات حساب واحد في الصفحة الرئيسية (P4.46)؛ [account] null: المستودعات بلا حساب. */
data class RepoGroup(val account: HostAccount?, val repos: List<RepoEntry>)

/**
 * جمع المستودعات بحسابها (P4.46): الخيار الافتراضي في الصفحة الرئيسية وداخل المجلد، ويُلغى من قائمة الترتيب
 * ([ViewSettings.groupByAccount]). دوالّ نقية، تُستعمل في التطبيقين كما هي.
 */
object RepoGroups {
    /**
     * [repos] كما رُتّبت ([RepoSorting])، مقسومةً بحساب كلٍّ منها ([AccountBinding.of]) دون أن يتغيّر ترتيبها داخل
     * المجموعة. والمجموعات نفسها بالترتيب المختار واتجاهه: بالاسم ([HostAccount.label])، أو بالإضافة (وقت إضافة
     * الحساب)، أو بآخر فتح (أحدث مستودع فُتح فيها). مجموعة «بلا حساب» آخراً دائماً.
     */
    fun of(repos: List<RepoEntry>, accounts: List<HostAccount>, sort: RepoSort, ascending: Boolean): List<RepoGroup> {
        val byAccount = LinkedHashMap<String?, MutableList<RepoEntry>>()
        val found = HashMap<String, HostAccount>()
        for (r in repos) {
            val a = AccountBinding.of(accounts, r)
            if (a != null) found[a.id] = a
            byAccount.getOrPut(a?.id) { mutableListOf() }.add(r)
        }
        val groups = byAccount.filterKeys { it != null }.map { (id, list) -> RepoGroup(found.getValue(id!!), list) }
        val key: Comparator<RepoGroup> = when (sort) {
            RepoSort.NAME -> compareBy { it.account!!.label.lowercase(Locale.ROOT) }
            RepoSort.ADDED -> compareBy { it.account!!.addedAt }
            RepoSort.OPENED -> compareBy { g -> g.repos.maxOf { it.lastOpenedAt ?: it.addedAt } }
        }
        val tie = compareBy<RepoGroup>({ it.account!!.label.lowercase(Locale.ROOT) }, { it.account!!.id })
        val ordered = groups.sortedWith((if (ascending) key else key.reversed()).then(tie))
        return ordered + listOfNotNull(byAccount[null]?.let { RepoGroup(null, it) })
    }

    /**
     * رابط المستودع للمشاركة (P4.46): صفحته على موقعه إن عُرف ([WebLinks.site])، وإلا رابط استنساخه بلا اسم مستخدم
     * أو كلمة مرور فيه.
     */
    fun shareLink(entry: RepoEntry, site: RepoSite?): String =
        site?.let { WebLinks.at(it, entry, Location.Dir(entry.id)) } ?: entry.url.trim().replace(USER_INFO, "$1")

    private val USER_INFO = Regex("""^([a-z][a-z0-9+.-]*://)[^@/]+@""", RegexOption.IGNORE_CASE)
}
