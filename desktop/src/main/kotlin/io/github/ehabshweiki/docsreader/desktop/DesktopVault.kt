package io.github.ehabshweiki.docsreader.desktop

import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.WinCrypt
import io.github.ehabshweiki.docsreader.core.TokenVault
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties

/**
 * أين يُحفظ رمز GitHub على سطح المكتب ([TokenVault] نفسه الذي يستعمله أندرويد مع Keystore).
 *
 * - في ويندوز يُشفَّر بـ DPAPI (`CryptProtectData`) بمفتاح حساب المستخدم في النظام: لا يفكّه إلا هذا
 *   المستخدم على هذا الجهاز، ولا يُرى نصه في الملف. ومعه نص ثابت ([ENTROPY]) فلا يفكّه برنامج آخر
 *   للمستخدم نفسه بنداء عام.
 * - في غيره (لينكس وماك، للتطوير والفحص الآلي فقط) يُكتب في ملف لا يقرؤه إلا صاحبه (600). هذا أضعف من
 *   مخزن النظام، ولا يُوزَّع التطبيق لغير ويندوز.
 *
 * الكتابة إلى ملف مؤقت ثم نقله، فلا يبقى ملف نصف مكتوب إن انقطع التطبيق.
 */
class DesktopVault(private val file: File, private val windows: Boolean = isWindows()) : TokenVault {

    override fun load(): String? {
        if (!file.exists()) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val plain = if (windows) {
            // ملف من حساب آخر أو جهاز آخر لا يُفكّ: كأن لا دخول
            runCatching { Crypt32Util.cryptUnprotectData(bytes, ENTROPY, FLAGS, null) }.getOrNull() ?: return null
        } else {
            bytes
        }
        return String(plain, Charsets.UTF_8).takeIf { it.isNotBlank() }
    }

    override fun save(text: String) {
        val plain = text.toByteArray(Charsets.UTF_8)
        val bytes = if (windows) Crypt32Util.cryptProtectData(plain, ENTROPY, FLAGS, DESCRIPTION, null) else plain
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.delete()
        if (!windows) ownerOnly(tmp)
        tmp.appendBytes(bytes)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun clear() {
        file.delete()
    }

    /** الملف لا يقرؤه ولا يكتبه إلا صاحبه، من قبل أن يُكتب فيه شيء. */
    private fun ownerOnly(f: File) {
        runCatching {
            Files.createFile(f.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        }.onFailure {
            f.createNewFile()
            f.setReadable(false, false); f.setReadable(true, true)
            f.setWritable(false, false); f.setWritable(true, true)
        }
    }

    companion object {
        private val ENTROPY = "io.github.ehabshweiki.docsreader/github".toByteArray(Charsets.UTF_8)
        private const val DESCRIPTION = "Docs RTL Reader: GitHub sign-in"

        /** لا يسأل ويندوز المستخدم شيئاً: التطبيق يعمل في الخلفية أيضاً. */
        private const val FLAGS = WinCrypt.CRYPTPROTECT_UI_FORBIDDEN

        fun isWindows(): Boolean = System.getProperty("os.name").orEmpty().lowercase().startsWith("windows")

        /** ملف الدخول بجانب state.json، باسمه في أندرويد. */
        fun at(base: File): DesktopVault = DesktopVault(File(base, "account.bin"))
    }
}

/**
 * ما يُكتب في البناء من gradle.properties، كما يكتبه أندرويد في BuildConfig: معرّف تطبيق GitHub العلني
 * واسمه. معرّف فارغ يعني أن هذا البناء لا يعرف الدخول برمز قصير، والرمز الشخصي يعمل وحده.
 */
object DesktopBuild {
    private val props: Properties by lazy {
        Properties().apply { DesktopBuild::class.java.getResourceAsStream("/desktop/build.properties")?.use { load(it.reader(Charsets.UTF_8)) } }
    }

    val clientId: String? get() = props.getProperty("githubAppClientId")?.trim()?.takeIf { it.isNotEmpty() }

    val appSlug: String? get() = props.getProperty("githubAppSlug")?.trim()?.takeIf { it.isNotEmpty() }
}
