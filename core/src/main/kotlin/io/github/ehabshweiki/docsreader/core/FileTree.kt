package io.github.ehabshweiki.docsreader.core

/** صف في شجرة الملفات بجانب ملف مفتوح: مجلد يُفتح ويُطوى، أو ملف. */
sealed interface TreeRow {
    val path: String
    val depth: Int
    val name: String get() = path.substringAfterLast('/')

    /** محلي: أُضيف باليد خارج git ([LocalFiles])؛ المجلد محلي إن لم يكن فيه ملف من git. */
    val local: Boolean
}

data class TreeFolder(override val path: String, override val depth: Int, val open: Boolean, val files: Int, override val local: Boolean = false) : TreeRow

data class TreeFile(override val path: String, override val depth: Int, override val local: Boolean = false) : TreeRow

/**
 * شجرة كل ملفات نسخة من المستودع، من أسمائها ([GitRepo.allFiles]) ومعها الملفات المحلية إن كانت
 * (على رأس الفرع وحده). المجلدات مطويّة إلا ما فُتح، المجلدات قبل الملفات وكلٌّ بالاسم، كما في
 * شاشة الملفات. تُبنى مرة لكل نسخة، والصفوف تُحسب لكل فتح أو طيّ بالمرور على المفتوح وحده.
 */
class FileTree(files: Collection<String>, local: Collection<String> = emptyList()) {
    private class Node(val path: String) {
        val dirs = sortedMapOf<String, Node>(ORDER)
        val files = sortedMapOf<String, Boolean>(ORDER) // الاسم -> محلي
        var count = 0
        var gitFiles = 0
    }

    private val root = Node("")
    private val folderSet = HashSet<String>()

    /** عدد الملفات كلها، من git ومحلية. */
    val size: Int

    init {
        val seen = HashSet<String>()
        for (f in files) add(f, false, seen)
        for (f in local) add(f, true, seen)
        size = seen.size
    }

    private fun add(path: String, isLocal: Boolean, seen: MutableSet<String>) {
        val p = path.trim('/')
        // ملف محلي بمسار ملف في git (أضافه تحديث لاحق) يبقى في شاشة الملفات؛ هنا يظهر ما في git
        if (p.isEmpty() || !seen.add(p)) return
        val parts = p.split('/')
        var node = root
        for (i in 0 until parts.size - 1) {
            node.count++
            if (!isLocal) node.gitFiles++
            val dir = parts.take(i + 1).joinToString("/")
            folderSet += dir
            node = node.dirs.getOrPut(parts[i]) { Node(dir) }
        }
        node.count++
        if (!isLocal) node.gitFiles++
        node.files[parts.last()] = isLocal
    }

    /** كل المجلدات (لطيّها كلها مثلاً). */
    val folders: Set<String> get() = folderSet

    fun contains(path: String): Boolean {
        val parts = path.trim('/').split('/')
        var node = root
        for (i in 0 until parts.size - 1) node = node.dirs[parts[i]] ?: return false
        return parts.last() in node.files
    }

    /** الصفوف الظاهرة: أبناء كل مجلد في [open] تحته، وما سواه مطويّ. */
    fun rows(open: Set<String>): List<TreeRow> {
        val out = ArrayList<TreeRow>()
        fun walk(node: Node, depth: Int) {
            for (d in node.dirs.values) {
                val isOpen = d.path in open
                out += TreeFolder(d.path, depth, isOpen, d.count, local = d.gitFiles == 0)
                if (isOpen) walk(d, depth + 1)
            }
            for ((name, isLocal) in node.files) out += TreeFile(if (node.path.isEmpty()) name else "${node.path}/$name", depth, isLocal)
        }
        walk(root, 0)
        return out
    }

    companion object {
        /** ترتيب شاشة الملفات: بالاسم بلا فرق بين الأحرف الكبيرة والصغيرة، ثم الاسم نفسه ليثبت. */
        private val ORDER: Comparator<String> = compareBy<String> { it.lowercase() }.thenBy { it }

        /** المجلدات التي تُفتح ليظهر الملف: «a» و«a/b» لـ a/b/c.md. */
        fun ancestors(path: String): Set<String> {
            val parts = path.trim('/').split('/')
            return (1 until parts.size).mapTo(LinkedHashSet()) { parts.take(it).joinToString("/") }
        }
    }
}
