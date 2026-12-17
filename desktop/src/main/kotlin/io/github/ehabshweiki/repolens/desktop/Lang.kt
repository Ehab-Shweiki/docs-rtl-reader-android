package io.github.ehabshweiki.repolens.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ehabshweiki.repolens.core.AppLanguage

/**
 * لغة واجهة سطح المكتب (P4.48): العربية، لغته منذ بدايته (ومنها «النظام»)، أو الإنجليزية، من الإعدادات. حالة
 * Compose: تغييرها يعيد رسم كل نص يُقرأ بـ [tr]، ويغيّر اتجاه الواجهة.
 */
object Lang {
    var english by mutableStateOf(false)
        private set

    fun apply(language: AppLanguage) {
        english = language == AppLanguage.ENGLISH
    }
}

/** النص بلغة الواجهة: [ar] بالعربية، أو [en] بالإنجليزية. */
fun tr(ar: String, en: String): String = if (Lang.english) en else ar
