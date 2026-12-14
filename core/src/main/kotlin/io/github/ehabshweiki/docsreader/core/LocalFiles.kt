package io.github.ehabshweiki.docsreader.core

import java.io.File
import java.io.IOException
import java.io.InputStream

/** ملف أو مجلد محلي مباشرة تحت مجلد. [path] من جذر المستودع. */
data class LocalEntry(val name: String, val path: String, val isDir: Boolean)

/**
 * ملفات أضافها المستخدم بيده إلى نسخة المستودع على جهازه، **خارج git وتاريخه**. تُحفظ بمساراتها داخل
 * المستودع تحت [root] (مجلد المستودع تحت `local/`)، فلا تمسّ نسخة git ولا يمسّها تحديث أو تبديل فرع،
 * وتُحذف بحذف المستودع. لا تاريخ لها ولا مقارنة ولا تعليق.
 */
class LocalFiles(val root: File) {
    companion object {
        /** مرجع الملف المحلي في عنوان العارض: «~» لا يكون في اسم مرجع git، فلا يلتبس بفرع أو commit. */
        const val REV = "~local"

        /** الاسم الأخير من اسم ملف جاء من خارج التطبيق، بلا فواصل مسار ولا محارف تحكم؛ null إن لم يبقَ اسم صالح. */
        fun cleanName(name: String): String? {
            val last = name.replace('\\', '/').substringAfterLast('/')
            val clean = last.filterNot { it.isISOControl() }.trim()
            return clean.takeIf { it.isNotEmpty() && it != "." && it != ".." }
        }

        /** مسار داخل المستودع بلا «/» في طرفيه؛ null إن كان فيه «.» أو «..» أو جزء فارغ. "" هو الجذر. */
        fun normalize(path: String): String? {
            val p = path.replace('\\', '/').trim('/')
            if (p.isEmpty()) return ""
            val parts = p.split('/')
            if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
            return p
        }

        fun join(dir: String, name: String): String = if (dir.isEmpty()) name else "$dir/$name"

        /** ملف مؤقت أثناء الكتابة ([add]): لا يُعرض. */
        private fun partial(f: File) = f.name.startsWith(".") && f.name.endsWith(".part")

        /**
         * مسار لـ [name] في [dir] لا يأخذه شيء ([taken]: ملف محلي أو مجلد أو ملف في git): الاسم نفسه، وإلا
         * «الاسم (2).md» فـ (3)... فلا يُكتب فوق ملف ولا يُخفى ملف من git بملف محلي باسمه.
         */
        fun freePath(dir: String, name: String, taken: (String) -> Boolean): String {
            val first = join(dir, name)
            if (!taken(first)) return first
            val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
            val stem = name.substring(0, dot)
            val ext = name.substring(dot)
            var n = 2
            while (true) {
                val p = join(dir, "$stem ($n)$ext")
                if (!taken(p)) return p
                n++
            }
        }
    }

    /** الملف على القرص لمسار صالح داخل [root]، أو null. */
    private fun fileOf(path: String): File? {
        val p = normalize(path) ?: return null
        return if (p.isEmpty()) root else File(root, p)
    }

    fun isFile(path: String): Boolean = normalize(path)?.isNotEmpty() == true && fileOf(path)?.isFile == true

    fun isDir(path: String): Boolean = fileOf(path)?.isDirectory == true

    /** ما في المجلد [dir] مباشرة، بالاسم. */
    fun list(dir: String): List<LocalEntry> {
        val d = normalize(dir) ?: return emptyList()
        val files = fileOf(d)?.listFiles() ?: return emptyList()
        return files.filter { (it.isFile || it.isDirectory) && !partial(it) }
            .map { LocalEntry(it.name, join(d, it.name), it.isDirectory) }
            .sortedBy { it.name.lowercase() }
    }

    /** كل الملفات المحلية بمساراتها من جذر المستودع. */
    fun all(): List<String> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown().filter { it.isFile && !partial(it) }.map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
    }

    fun read(path: String): ByteArray? = if (isFile(path)) fileOf(path)?.readBytes() else null

    /** ثنائي إن كان في أول 8000 بايت صفر، كما يحكم git. */
    fun isBinary(path: String): Boolean {
        val f = fileOf(path)?.takeIf { it.isFile } ?: return false
        f.inputStream().use { input ->
            val buf = ByteArray(8000)
            val n = input.read(buf).coerceAtLeast(0)
            return (0 until n).any { buf[it] == 0.toByte() }
        }
    }

    /**
     * يكتب [input] في [path] (تُنشأ مجلداته). يُكتب في ملف مؤقت ثم يُسمّى، فلا يبقى ملف ناقص إن انقطع.
     * يعيد عدد البايتات.
     */
    fun add(path: String, input: InputStream): Long {
        val p = normalize(path)?.takeIf { it.isNotEmpty() } ?: throw IOException("bad path: $path")
        val target = File(root, p)
        val parent = target.parentFile ?: throw IOException("bad path: $path")
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("cannot create ${parent.path}")
        val tmp = File(parent, ".${target.name}.part")
        try {
            val n = tmp.outputStream().use { input.copyTo(it) }
            if (target.exists() && !target.delete()) throw IOException("cannot replace $p")
            if (!tmp.renameTo(target)) throw IOException("cannot write $p")
            return n
        } finally {
            tmp.delete()
        }
    }

    /** يحذف ملفاً محلياً، ثم المجلدات التي صارت فارغة فوقه (لا الجذر). */
    fun delete(path: String): Boolean {
        if (!isFile(path)) return false
        var f: File? = fileOf(path)
        if (f?.delete() != true) return false
        f = f.parentFile
        while (f != null && f != root && f.isDirectory && f.list()?.isEmpty() == true) {
            f.delete()
            f = f.parentFile
        }
        return true
    }

    fun usage(): DiskUsage = RepoStorage.measure(root)
}
