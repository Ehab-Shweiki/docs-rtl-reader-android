package io.github.ehabshweiki.repolens

import android.content.Context
import android.content.Intent
import io.github.ehabshweiki.repolens.core.GitHubEndpoints

/** نسخة الإصدار: GitHub الحقيقي دائماً. خطافات الاختبار في app/src/debug فقط. */
object DebugHooks {
    @Suppress("UNUSED_PARAMETER")
    fun onIntent(context: Context, intent: Intent?) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun endpoints(context: Context): GitHubEndpoints = GitHubEndpoints()

    @Suppress("UNUSED_PARAMETER")
    fun clientId(context: Context): String? = BuildConfig.GITHUB_CLIENT_ID.takeIf { it.isNotBlank() }

    @Suppress("UNUSED_PARAMETER")
    fun appSlug(context: Context): String? = BuildConfig.GITHUB_APP_SLUG.takeIf { it.isNotBlank() }
}
