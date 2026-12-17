package io.github.ehabshweiki.repolens.desktop

import java.io.File

/**
 * أين يحفظ تطبيق سطح المكتب بياناته: الحالة (`state.json`)، والمستودعات تحت `repos/` والملفات المحلية تحت
 * `local/` بالتخطيط نفسه الذي في أندرويد ([io.github.ehabshweiki.repolens.core.RepoStorage])، وملفات Chromium.
 */
object DesktopDirs {
    const val APP = "RepoLensRTL"

    /** يغلب كل ما سواه: للفحوص، ولنسخة محمولة تحفظ بياناتها بجانبها. */
    const val OVERRIDE = "REPO_LENS_HOME"

    /**
     * مجلد بيانات المستخدم بحسب النظام. في ويندوز `%LOCALAPPDATA%\RepoLensRTL` لا `%APPDATA%`:
     * المستودعات كبيرة فلا تنتقل مع ملف المستخدم المتجوّل بين الأجهزة.
     */
    fun dataDir(osName: String, env: Map<String, String>, home: String): File {
        env[OVERRIDE]?.takeIf { it.isNotBlank() }?.let { return File(it) }
        val os = osName.lowercase()
        return when {
            os.startsWith("windows") -> File(env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Local", APP)
            os.startsWith("mac") -> File("$home/Library/Application Support", APP)
            else -> File(env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "repo-lens-rtl")
        }
    }

    fun current(): File = dataDir(System.getProperty("os.name"), System.getenv(), System.getProperty("user.home"))

    /** ملفات Chromium المفكوكة (مئات الميغابايتات، تُفكّ مرة واحدة لكل إصدار). */
    fun chromium(base: File): File = File(base, "chromium")

    /** ذاكرة Chromium المؤقتة وتخزينه. */
    fun chromiumCache(base: File): File = File(base, "chromium-cache")
}
