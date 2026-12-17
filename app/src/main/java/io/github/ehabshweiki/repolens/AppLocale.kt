package io.github.ehabshweiki.repolens

import android.content.Context
import android.content.res.Configuration
import io.github.ehabshweiki.repolens.core.AppLanguage
import java.util.Locale

/**
 * لغة الواجهة المختارة في التطبيق (P4.48): سياق بإعدادات تلك اللغة واتجاهها، للنشاط ونصوص النموذج والإشعارات.
 * «النظام» يترك السياق كما هو.
 */
object AppLocale {
    fun wrap(base: Context, language: AppLanguage): Context {
        val tag = language.tag ?: return base
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    /** اللغة المحفوظة في حالة التطبيق. */
    fun saved(context: Context): AppLanguage =
        (context.applicationContext as? RepoLensApp)?.state?.value?.settings?.language ?: AppLanguage.SYSTEM
}
