package io.github.ehabshweiki.docsreader.core

import java.util.Locale

/** نتيجة بحث بالاسم: ملف أو مجلد، و[deleted] إن لم يعد في النسخة المفتوحة (يظهر في مقارنة معلَّمة فقط). */
data class PathHit(val path: String, val isDir: Boolean, val deleted: Boolean = false) {
    val name: String get() = path.substringAfterLast('/')
}

/** نتيجة البحث: ما يُعرض ([hits] مقيّد بالحد) وعدد المطابقات كلها ([total]). */
data class PathFound(val hits: List<PathHit>, val total: Int)

/**
 * البحث عن ملف أو مجلد بالاسم داخل مسار مفتوح. دالة نقية بلا git ولا أندرويد: تُغذّى بأسماء الملفات
 * (من `GitRepo.allFiles`) فتُختبر على JVM، ويستعملها تطبيق سطح المكتب كما هي.
 */
object PathSearch {
    const val DEFAULT_LIMIT = 200

    /**
     * @param files مسارات الملفات الموجودة في النسخة المفتوحة (بـ `/`)
     * @param deleted مسارات ملفات حُذفت في مقارنة معلَّمة، وتبقى قابلة للبحث كما تُعرض أشباحاً في الشجرة
     * @param dir المسار المفتوح ("" للجذر): لا يُبحث إلا تحته، ولا يُعدّ هو نفسه نتيجة
     * @param query كلمات يفصلها فراغ، كلها مطلوبة؛ الكلمة بلا `/` تُطابَق على الاسم وحده، والتي فيها `/`
     * تُطابَق على المسار النسبي إلى [dir]. بلا اعتبار لحالة الأحرف. فارغ: لا نتائج.
     */
    fun find(
        files: Collection<String>,
        deleted: Collection<String> = emptyList(),
        dir: String,
        query: String,
        limit: Int = DEFAULT_LIMIT,
    ): PathFound {
        val terms = query.trim().split(WHITESPACE).filter { it.isNotEmpty() }.map { it.lowercase(Locale.ROOT) }
        if (terms.isEmpty()) return PathFound(emptyList(), 0)
        val prefix = if (dir.isEmpty()) "" else "$dir/"

        // المجلدات تُشتقّ من مسارات الملفات: مجلد فيه ملف حي حيّ، ومجلد ملفاته كلها محذوفة محذوف
        val fileSet = files.toHashSet()
        val gone = deleted.filter { it !in fileSet }
        val candidates = ArrayList<PathHit>()
        val dirs = LinkedHashMap<String, Boolean>() // مسار المجلد -> هل هو محذوف
        fun addFile(path: String, isGone: Boolean) {
            if (!path.startsWith(prefix) || path.length == prefix.length) return
            candidates += PathHit(path, isDir = false, deleted = isGone)
            var slash = path.indexOf('/', prefix.length)
            while (slash > 0) {
                val d = path.substring(0, slash)
                dirs[d] = (dirs[d] ?: true) && isGone
                slash = path.indexOf('/', slash + 1)
            }
        }
        for (f in files) addFile(f, false)
        for (f in gone) addFile(f, true)
        for ((d, isGone) in dirs) candidates += PathHit(d, isDir = true, deleted = isGone)

        class Scored(val hit: PathHit, val rank: Int, val depth: Int, val key: String)
        val scored = ArrayList<Scored>()
        for (h in candidates) {
            val rel = h.path.substring(prefix.length)
            val name = h.name.lowercase(Locale.ROOT)
            val relLower = rel.lowercase(Locale.ROOT)
            val ok = terms.all { t -> if ('/' in t) t in relLower else t in name }
            if (!ok) continue
            val first = terms.first()
            val rank = when {
                '/' in first -> 2
                name == first -> 0
                name.startsWith(first) -> 1
                else -> 2
            }
            scored += Scored(h, rank, rel.count { it == '/' }, relLower)
        }
        val ordered = scored.sortedWith(compareBy<Scored>({ it.rank }, { it.depth }, { it.key }, { it.hit.path }))
        return PathFound(ordered.take(limit).map { it.hit }, ordered.size)
    }

    private val WHITESPACE = Regex("\\s+")
}
