package io.github.ehabshweiki.docsreader.core

import org.eclipse.jgit.lib.Config
import org.eclipse.jgit.storage.file.FileBasedConfig
import org.eclipse.jgit.util.FS
import org.eclipse.jgit.util.SystemReader

/**
 * قارئ نظام لـ JGit يعمل على أندرويد:
 * - لا يقرأ ملفات إعداد Git العامة (~/.gitconfig و/etc/gitconfig) ولا يشغّل الأمر `git` لاكتشافها.
 * - يعطّل الصيانة التلقائية (gc.auto) لكل المستودعات، لأنها تستخدم ProcessHandle غير الموجود في أندرويد.
 * - لا يستعلم عن اسم الجهاز عبر الشبكة.
 */
internal class AndroidSafeSystemReader(private val delegate: SystemReader) : SystemReader() {

    companion object {
        @Volatile
        private var installed = false

        fun install() {
            if (installed) return
            synchronized(this) {
                if (installed) return
                SystemReader.setInstance(AndroidSafeSystemReader(SystemReader.getInstance()))
                installed = true
            }
        }
    }

    private class MemoryConfig(parent: Config?, fs: FS, init: (Config) -> Unit = {}) : FileBasedConfig(parent, null, fs) {
        init {
            init(this)
        }

        override fun load() = Unit
        override fun save() = Unit
        override fun isOutdated(): Boolean = false
        override fun toString(): String = "MemoryConfig"
    }

    override fun getHostname(): String = "localhost"
    override fun getenv(variable: String?): String? = delegate.getenv(variable)
    override fun getProperty(key: String?): String? = delegate.getProperty(key)
    override fun openUserConfig(parent: Config?, fs: FS): FileBasedConfig = MemoryConfig(parent, fs) {
        it.setInt("gc", null, "auto", 0)
        it.setInt("gc", null, "autoPackLimit", 0)
        it.setBoolean("core", null, "logAllRefUpdates", false)
    }
    override fun openSystemConfig(parent: Config?, fs: FS): FileBasedConfig = MemoryConfig(parent, fs)
    override fun openJGitConfig(parent: Config?, fs: FS): FileBasedConfig = MemoryConfig(parent, fs)
    override fun getCurrentTime(): Long = delegate.currentTime
    override fun getTimezone(`when`: Long): Int = delegate.getTimezone(`when`)
}
