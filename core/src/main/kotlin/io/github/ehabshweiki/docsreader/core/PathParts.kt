package io.github.ehabshweiki.docsreader.core

/**
 * أجزاء مسار داخل المستودع كما يعرضها شريط المسار: الجذر (اسم المستودع) ثم جزء لكل مجلد.
 * منطق نقي بلا أندرويد، ليستعمله تطبيق سطح المكتب بربطه بنقرة يمنى بدل الضغط المطوّل.
 */
object PathParts {
    /** الأجزاء: فارغة للجذر. */
    fun split(path: String): List<String> = if (path.isEmpty()) emptyList() else path.split('/')

    /**
     * المسار كما يُنسخ في كل التطبيق (P4.33): اسم المستودع [repo] أولاً ثم المسار داخله، فيُعرف من أي
     * مستودع هو. والجذر وحده اسم المستودع.
     */
    fun withRepo(repo: String, path: String): String = if (path.isEmpty()) repo else "$repo/$path"

    /**
     * ما يُنسخ عند الضغط المطوّل على جزء: المسار **حتى ذلك الجزء** دون ما بعده، مسبوقاً باسم المستودع
     * [root] الظاهر على زر الجذر، كما يُنسخ مسار ملف في بقية التطبيق ([withRepo]). [index] رقم الجزء من 0؛
     * سالب أو ما بعد آخر جزء يُقيَّد إلى الجذر أو إلى المسار كله.
     */
    fun copyText(root: String, path: String, index: Int): String {
        val parts = split(path)
        if (index < 0) return root
        return withRepo(root, parts.take(index + 1).joinToString("/"))
    }
}
