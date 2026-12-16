package io.github.ehabshweiki.docsreader.desktop

import java.io.File

/**
 * أين يحفظ تطبيق سطح المكتب بياناته: الحالة (`state.json`)، والمستودعات تحت `repos/` والملفات المحلية تحت
 * `local/` بالتخطيط نفسه الذي في أندرويد ([io.github.ehabshweiki.docsreader.core.RepoStorage])، وملفات Chromium.
 */
object DesktopDirs {
    // باقٍ بعد تسمية التطبيق RepoLens RTL (ADR-0011): فيه المستودعات والحساب والإعدادات، فلا تضيع بالترقية
    const val APP = "DocsRtlReader"

    /** يغلب كل ما سواه: للفحوص، ولنسخة محمولة تحفظ بياناتها بجانبها. */
    const val OVERRIDE = "DOCS_READER_HOME"

    /**
     * مجلد بيانات المستخدم بحسب النظام. في ويندوز `%LOCALAPPDATA%\DocsRtlReader` لا `%APPDATA%`:
     * المستودعات كبيرة فلا تنتقل مع ملف المستخدم المتجوّل بين الأجهزة.
     */
    fun dataDir(osName: String, env: Map<String, String>, home: String): File {
        env[OVERRIDE]?.takeIf { it.isNotBlank() }?.let { return File(it) }
        val os = osName.lowercase()
        return when {
            os.startsWith("windows") -> File(env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Local", APP)
            os.startsWith("mac") -> File("$home/Library/Application Support", APP)
            else -> File(env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "docs-rtl-reader")
        }
    }

    fun current(): File = dataDir(System.getProperty("os.name"), System.getenv(), System.getProperty("user.home"))

    /** ملفات Chromium المفكوكة (مئات الميغابايتات، تُفكّ مرة واحدة لكل إصدار). */
    fun chromium(base: File): File = File(base, "chromium")

    /** ذاكرة Chromium المؤقتة وتخزينه. */
    fun chromiumCache(base: File): File = File(base, "chromium-cache")
}
