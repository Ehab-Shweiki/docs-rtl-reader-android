package io.github.ehabshweiki.repolens.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.ehabshweiki.repolens.core.TokenVault
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * يحفظ رمز حساب (ورمز تجديده إن وُجد) مشفَّراً بـ AES-GCM. المفتاح يُولَّد داخل Android Keystore
 * ولا يخرج منه، فالملف وحده (من نسخة احتياطية أو جهاز آخر) لا يُفتح. الرمز لا يُكتب في state.json ولا في السجلات.
 */
class TokenStore(private val file: File, private val alias: String = "github-token") : TokenVault {

    companion object {
        private val ID = Regex("[A-Za-z0-9-]{1,64}")

        /**
         * مخزن الحساب [id] (P4.43): ملفه ومفتاحه وحدهما، فلا يفتح مفتاحُ حساب رمزَ غيره، وحذف الحساب يحذف مفتاحه.
         * المعرّف من حالة التطبيق: ما ليس حروفاً وأرقاماً وشرطات يُرفض، فلا يخرج الملف من مجلده.
         */
        fun forAccount(filesDir: File, id: String): TokenStore {
            require(ID.matches(id)) { "bad account id" }
            return TokenStore(File(File(filesDir, "accounts"), "$id.bin"), "account-token-$id")
        }
    }

    @Synchronized
    override fun save(text: String) {
        val cipher = Cipher.getInstance(Spec.TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        val iv = cipher.iv
        val encrypted = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use {
            it.write(Spec.VERSION)
            it.write(iv.size)
            it.write(iv)
            it.write(encrypted)
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    /** الرمز المحفوظ، أو null إن لم يوجد أو تعذّر فتحه (مفتاح مفقود، ملف تالف): حينها يُطلب الدخول من جديد. */
    @Synchronized
    override fun load(): String? {
        if (!file.exists()) return null
        return try {
            val bytes = file.readBytes()
            require(bytes.size > 2 && bytes[0].toInt() == Spec.VERSION)
            val ivSize = bytes[1].toInt()
            val key = key(create = false) ?: return null
            val cipher = Cipher.getInstance(Spec.TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(Spec.TAG_BITS, bytes, 2, ivSize))
            String(cipher.doFinal(bytes, 2 + ivSize, bytes.size - 2 - ivSize), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    /** تسجيل الخروج: يُحذف الملف والمفتاح معاً. */
    @Synchronized
    override fun clear() {
        file.delete()
        runCatching { keyStore().deleteEntry(alias) }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(Spec.KEYSTORE).apply { load(null) }

    private fun key(create: Boolean): SecretKey? {
        (keyStore().getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, Spec.KEYSTORE).apply { init(spec) }.generateKey()
    }

    private object Spec {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val VERSION = 1
    }
}
