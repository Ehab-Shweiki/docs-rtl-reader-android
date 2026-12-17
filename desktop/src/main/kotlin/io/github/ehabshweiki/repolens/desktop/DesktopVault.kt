package io.github.ehabshweiki.repolens.desktop

import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.WinCrypt
import io.github.ehabshweiki.repolens.core.TokenVault
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties

/**
 * أين يُحفظ رمز حساب على سطح المكتب ([TokenVault] نفسه الذي يستعمله أندرويد مع Keystore). لكل حساب ملفه
 * ([forAccount]، P4.43).
 *
 * - في ويندوز يُشفَّر بـ DPAPI (`CryptProtectData`) بمفتاح حساب المستخدم في النظام: لا يفكّه إلا هذا
 *   المستخدم على هذا الجهاز، ولا يُرى نصه في الملف. ومعه نص خاص بالحساب ([entropy]) فلا يفكّه برنامج آخر
 *   للمستخدم نفسه بنداء عام، ولا يُفكّ ملف حساب نُقل إلى مكان حساب آخر.
 * - في غيره (لينكس وماك، للتطوير والفحص الآلي فقط) يُكتب في ملف لا يقرؤه إلا صاحبه (600). هذا أضعف من
 *   مخزن النظام، ولا يُوزَّع التطبيق لغير ويندوز.
 *
 * الكتابة إلى ملف مؤقت ثم نقله، فلا يبقى ملف نصف مكتوب إن انقطع التطبيق.
 */
class DesktopVault(
    private val file: File,
    private val windows: Boolean = isWindows(),
    private val entropy: ByteArray = ENTROPY,
) : TokenVault {

    override fun load(): String? {
        if (!file.exists()) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val plain = if (windows) {
            // ملف من حساب آخر أو جهاز آخر لا يُفكّ: كأن لا دخول
            runCatching { Crypt32Util.cryptUnprotectData(bytes, entropy, FLAGS, null) }.getOrNull() ?: return null
        } else {
            bytes
        }
        return String(plain, Charsets.UTF_8).takeIf { it.isNotBlank() }
    }

    override fun save(text: String) {
        val plain = text.toByteArray(Charsets.UTF_8)
        val bytes = if (windows) Crypt32Util.cryptProtectData(plain, entropy, FLAGS, DESCRIPTION, null) else plain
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
        private val ENTROPY = "io.github.ehabshweiki.repolens/github".toByteArray(Charsets.UTF_8)
        private const val DESCRIPTION = "RepoLens RTL: account token"

        /** معرّف الحساب اسمُ ملف: حروف وأرقام وشرطة فقط، فلا يخرج المسار من مجلد الحسابات. */
        private val ID = Regex("[A-Za-z0-9-]{1,64}")

        /** لا يسأل ويندوز المستخدم شيئاً: التطبيق يعمل في الخلفية أيضاً. */
        private const val FLAGS = WinCrypt.CRYPTPROTECT_UI_FORBIDDEN

        fun isWindows(): Boolean = System.getProperty("os.name").orEmpty().lowercase().startsWith("windows")

        /**
         * رمز الحساب [id]: في `accounts/<id>.bin` بجانب state.json، باسمه في أندرويد، وبنص DPAPI خاص به.
         * حذف حساب يحذف ملفه وحده.
         */
        fun forAccount(base: File, id: String, windows: Boolean = isWindows()): DesktopVault {
            require(ID.matches(id)) { "bad account id" }
            return DesktopVault(File(File(base, "accounts"), "$id.bin"), windows, "io.github.ehabshweiki.repolens/account/$id".toByteArray(Charsets.UTF_8))
        }

        /**
         * رمز GitHub الوحيد كما حفظه 0.3.3 (`account.bin` بنصه القديم)، ليُنقل إلى حساب (P4.44،
         * [io.github.ehabshweiki.repolens.core.LegacyAccount]).
         */
        fun legacy(base: File, windows: Boolean = isWindows()): DesktopVault =
            DesktopVault(File(base, "account.bin"), windows, "io.github.ehabshweiki.docsreader/github".toByteArray(Charsets.UTF_8))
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
