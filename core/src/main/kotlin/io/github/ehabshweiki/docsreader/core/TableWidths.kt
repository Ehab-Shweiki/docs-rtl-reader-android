package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable

/**
 * عروض الأعمدة التي ثبّتها المستخدم في جداول ملف واحد.
 * المفتاح «v» ورقم الجدول في العرض، أو «d» ورقمه في المقارنة؛ القيمة عرض كل عمود بمضاعفات
 * حجم الخط، وnull للعمود الذي يتبع الجدول.
 */
@Serializable
data class FileTableWidths(val at: Long, val tables: Map<String, List<Float?>> = emptyMap())

/** حفظ العروض التي يرسلها العارض، بحدود تمنع نمو الحالة بلا نهاية. */
object TableWidths {
    /** أقصى عدد من الملفات تُحفظ لها عروض؛ يُحذف أقدمها. */
    const val MAX_FILES = 200
    const val MAX_COLUMNS = 64
    private const val MIN_EM = 0.5f
    private const val MAX_EM = 200f
    private val KEY = Regex("^[vd]\\d{1,4}$")

    /** ينظّف ما أرسله العارض: مفتاح صحيح، وعروض في حدودها؛ قائمة كلها null تعني «لا شيء». */
    fun clean(key: String, widths: List<Float?>): List<Float?>? {
        if (!KEY.matches(key) || widths.size > MAX_COLUMNS) return null
        val row = widths.map { w -> w?.takeIf { it.isFinite() }?.coerceIn(MIN_EM, MAX_EM) }
        return row.takeIf { r -> r.any { it != null } }
    }

    /** الحالة بعد حفظ عروض جدول (أو محوها حين تكون فارغة)، مع حذف أقدم الملفات فوق الحد. */
    fun set(state: AppState, repoId: String, path: String, key: String, widths: List<Float?>, now: Long): AppState {
        if (!KEY.matches(key)) return state
        val fileKey = AppState.fileKey(repoId, path)
        val old = state.tableWidths[fileKey]
        val row = clean(key, widths)
        val tables = (old?.tables ?: emptyMap()).let { if (row == null) it - key else it + (key to row) }
        var all = if (tables.isEmpty()) state.tableWidths - fileKey else state.tableWidths + (fileKey to FileTableWidths(now, tables))
        if (all.size > MAX_FILES) all = all.entries.sortedByDescending { it.value.at }.take(MAX_FILES).associate { it.key to it.value }
        return state.copy(tableWidths = all)
    }

    /** عروض جداول ملف لطلب العارض: v… للعرض، d… للمقارنة. */
    fun of(state: AppState, repoId: String, path: String): Map<String, List<Float?>> =
        state.tableWidths[AppState.fileKey(repoId, path)]?.tables ?: emptyMap()
}
