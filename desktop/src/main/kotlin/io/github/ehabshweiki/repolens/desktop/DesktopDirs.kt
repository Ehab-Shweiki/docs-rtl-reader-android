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

    /**
     * مجلد بيانات 0.3.3 وما قبله (`%LOCALAPPDATA%\DocsRtlReader`)، أو null حين يُحدَّد المجلد بـ [OVERRIDE].
     */
    fun legacyDir(osName: String, env: Map<String, String>, home: String): File? {
        if (!env[OVERRIDE].isNullOrBlank()) return null
        val os = osName.lowercase()
        return when {
            os.startsWith("windows") -> File(env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Local", "DocsRtlReader")
            os.startsWith("mac") -> File("$home/Library/Application Support", "DocsRtlReader")
            else -> File(env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "docs-rtl-reader")
        }
    }

    /**
     * ينقل بيانات 0.3.3 من [old] إلى [base] إن لم يكن في [base] مستودع ولا حساب (P4.44): المستودعات والحالة
     * والتعليقات والملاحظات ورمز الدخول، بنقل داخل القرص نفسه لا بنسخ. ملفات Chromium القديمة لا تُنقل: يُفكّ
     * الجديد منها. ثم يُحذف ما بقي في [old]. true إن نُقل شيء.
     */
    fun adoptLegacy(old: File?, base: File): Boolean {
        if (old == null || !File(old, "state.json").isFile || old.canonicalFile == base.canonicalFile) return false
        val current = File(base, "state.json")
        if (current.isFile) {
            val state = io.github.ehabshweiki.repolens.core.StateStore(current).load()
            if (state.repos.isNotEmpty() || state.accounts.isNotEmpty()) return false
        }
        base.mkdirs()
        var moved = false
        old.listFiles()?.forEach { f ->
            if (f.name == "chromium" || f.name == "chromium-cache" || f.name.endsWith(".tmp")) return@forEach
            runCatching {
                val target = File(base, f.name)
                if (target.exists()) target.deleteRecursively()
                java.nio.file.Files.move(f.toPath(), target.toPath())
                moved = true
            }
        }
        if (moved) runCatching { old.deleteRecursively() }
        return moved
    }

    /** ملفات Chromium المفكوكة (مئات الميغابايتات، تُفكّ مرة واحدة لكل إصدار). */
    fun chromium(base: File): File = File(base, "chromium")

    /** ذاكرة Chromium المؤقتة وتخزينه. */
    fun chromiumCache(base: File): File = File(base, "chromium-cache")
}
