package io.github.ehabshweiki.repolens

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.ehabshweiki.repolens.core.GitHubEndpoints

/**
 * نسخة debug فقط: توجيه التطبيق إلى خادم GitHub وهمي على الجهاز المضيف، لاختبار تسجيل الدخول
 * والمستودعات الخاصة والتعليقات دون حساب حقيقي (docs/testing/README.md).
 *   adb shell am start -n io.github.ehabshweiki.docsreader/io.github.ehabshweiki.repolens.MainActivity --es fakeGitHub http://10.0.2.2:8099
 * وبقيمة off يعود إلى GitHub. نسخة الإصدار لا تحوي هذا الكود.
 */
object DebugHooks {
    private const val KEY = "fakeGitHub"

    private fun prefs(context: Context) = context.getSharedPreferences("debug", Context.MODE_PRIVATE)

    fun onIntent(context: Context, intent: Intent?) {
        val value = intent?.getStringExtra(KEY) ?: return
        prefs(context).edit { if (value.startsWith("http")) putString(KEY, value.trimEnd('/')) else remove(KEY) }
    }

    fun endpoints(context: Context): GitHubEndpoints {
        val base = prefs(context).getString(KEY, null) ?: return GitHubEndpoints()
        val host = base.toUri().host ?: return GitHubEndpoints()
        return GitHubEndpoints(apiBase = "$base/api", gitHost = host, loginBase = base)
    }

    /** معرّف تطبيق GitHub لتسجيل الدخول. الخادم الوهمي يُشغَّل بـ --client fake-client. */
    fun clientId(context: Context): String? =
        if (prefs(context).getString(KEY, null) != null) "fake-client" else BuildConfig.GITHUB_CLIENT_ID.takeIf { it.isNotBlank() }

    /** اسم تطبيق GitHub في عنوان صفحته (github.com/apps/<slug>). */
    fun appSlug(context: Context): String? =
        if (prefs(context).getString(KEY, null) != null) "fake-app" else BuildConfig.GITHUB_APP_SLUG.takeIf { it.isNotBlank() }
}
