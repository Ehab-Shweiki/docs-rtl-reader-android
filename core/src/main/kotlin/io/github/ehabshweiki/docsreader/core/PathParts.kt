package io.github.ehabshweiki.docsreader.core

/**
 * أجزاء مسار داخل المستودع كما يعرضها شريط المسار: الجذر (اسم المستودع) ثم جزء لكل مجلد.
 * منطق نقي بلا أندرويد، ليستعمله تطبيق سطح المكتب بربطه بنقرة يمنى بدل الضغط المطوّل.
 */
object PathParts {
    /** الأجزاء: فارغة للجذر. */
    fun split(path: String): List<String> = if (path.isEmpty()) emptyList() else path.split('/')

    /**
     * ما يُنسخ عند الضغط المطوّل على جزء: المسار **حتى ذلك الجزء** دون ما بعده، نسبةً إلى جذر المستودع
     * وبلا `/` في أوله، كما يُنسخ مسار ملف في بقية التطبيق. [index] رقم الجزء من 0؛ سالب أو ما بعد آخر جزء
     * يُقيَّد إلى الجذر أو إلى المسار كله. الجذر نفسه ليس مساراً داخل المستودع، فيُنسخ اسم المستودع [root] الظاهر على الزر.
     */
    fun copyText(root: String, path: String, index: Int): String {
        val parts = split(path)
        if (index < 0) return root
        return parts.take(index + 1).joinToString("/")
    }
}
