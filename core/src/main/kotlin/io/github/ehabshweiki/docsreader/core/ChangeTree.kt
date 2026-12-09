package io.github.ehabshweiki.docsreader.core

/** صف في شجرة التغييرات: مجلد (مع مجموع ما تحته) أو ملف. */
sealed interface ChangeRow {
    val depth: Int

    data class Folder(val path: String, override val depth: Int, val files: Int, val added: Int?, val removed: Int?, val collapsed: Boolean) : ChangeRow
    data class Leaf(val change: FileChange, override val depth: Int) : ChangeRow
}

/** كل مجلدات الملفات المتغيرة (بمساراتها الكاملة)، لطيّ الكل. */
fun changeFolders(changes: List<FileChange>): Set<String> {
    val out = HashSet<String>()
    for (c in changes) {
        val parts = c.path.split('/')
        for (i in 1 until parts.size) out += parts.take(i).joinToString("/")
    }
    return out
}

/** شجرة الملفات المتغيرة وحدها، بمجلداتها؛ ما طُوي من مجلدات لا تظهر أبناؤه. */
fun changeRows(changes: List<FileChange>, collapsed: Set<String>): List<ChangeRow> {
    val sorted = changes.sortedBy { it.path.lowercase() }
    // مجموع كل مجلد: يُحسب مرة واحدة بالمرور على الملفات
    class Sum(var files: Int = 0, var added: Int = 0, var removed: Int = 0, var counted: Boolean = false)
    val sums = HashMap<String, Sum>()
    for (c in sorted) {
        var dir = c.path.substringBeforeLast('/', "")
        while (dir.isNotEmpty()) {
            val sum = sums.getOrPut(dir) { Sum() }
            sum.files++
            c.added?.let { a -> sum.added += a; sum.removed += c.removed ?: 0; sum.counted = true }
            dir = dir.substringBeforeLast('/', "")
        }
    }
    val rows = ArrayList<ChangeRow>()
    val emitted = HashSet<String>()
    for (c in sorted) {
        val parts = c.path.split('/')
        var hidden = false
        for (i in 1 until parts.size) {
            val dir = parts.take(i).joinToString("/")
            if (emitted.add(dir)) {
                val sum = sums.getValue(dir)
                if (!hidden) rows += ChangeRow.Folder(dir, i - 1, sum.files, sum.added.takeIf { sum.counted }, sum.removed.takeIf { sum.counted }, dir in collapsed)
            }
            if (dir in collapsed) hidden = true
        }
        if (!hidden) rows += ChangeRow.Leaf(c, parts.size - 1)
    }
    return rows
}
