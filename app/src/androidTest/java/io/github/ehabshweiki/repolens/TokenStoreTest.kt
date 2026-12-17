package io.github.ehabshweiki.repolens

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ehabshweiki.repolens.data.TokenStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** مخزن الرمز على Android Keystore الحقيقي: يُحفظ مشفَّراً، ويبقى بعد إعادة التشغيل، ويزول بالخروج. */
@RunWith(AndroidJUnit4::class)
class TokenStoreTest {
    private lateinit var file: File
    private val alias = "test-token-" + UUID.randomUUID()

    // رمز وهمي يُبنى عند التشغيل
    private val token = "github_pat_" + UUID.randomUUID().toString().replace("-", "") + "_رمز"

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        file = File(context.cacheDir, "token-test-${System.nanoTime()}.bin")
    }

    @After
    fun tearDown() {
        TokenStore(file, alias).clear()
    }

    @Test
    fun savedTokenComesBackAndIsNotStoredInTheClear() {
        val store = TokenStore(file, alias)
        assertNull(store.load())
        store.save(token)
        assertEquals(token, store.load())

        val bytes = file.readBytes()
        assertFalse("the file must not contain the token", String(bytes, Charsets.ISO_8859_1).contains("github_pat_"))
        assertTrue(bytes.size > token.toByteArray().size)

        // كائن جديد على الملف نفسه: كما بعد إعادة تشغيل التطبيق
        assertEquals(token, TokenStore(file, alias).load())
    }

    @Test
    fun savingAgainReplacesTheToken() {
        val store = TokenStore(file, alias)
        store.save(token)
        val first = file.readBytes()
        store.save(token)
        assertFalse("each save uses a fresh nonce", first.contentEquals(file.readBytes()))
        store.save("ghp_other")
        assertEquals("ghp_other", store.load())
    }

    @Test
    fun signOutDeletesTheTokenAndTheKey() {
        val store = TokenStore(file, alias)
        store.save(token)
        val copy = file.readBytes()
        store.clear()
        assertFalse(file.exists())
        assertNull(store.load())

        // الملف القديم لا يُفتح بعد حذف المفتاح، ولو أُعيد إلى مكانه
        file.writeBytes(copy)
        assertNull(store.load())
        // ولا بمفتاح جديد
        TokenStore(File(file.parentFile, file.name + ".other"), alias).apply { save("x") }.clear()
        assertNull(store.load())
    }

    @Test
    fun eachAccountHasItsOwnFileAndKey() {
        // حسابان (P4.43): لكلٍّ ملفه ومفتاحه في Keystore؛ ملف أحدهما لا يُفتح بمفتاح الآخر، وحذف أحدهما لا يمس الآخر
        val dir = File(file.parentFile, "accounts-test-${System.nanoTime()}")
        val a = TokenStore.forAccount(dir, "a-" + UUID.randomUUID().toString().take(8))
        val b = TokenStore.forAccount(dir, "b-" + UUID.randomUUID().toString().take(8))
        try {
            a.save("token-a")
            b.save("token-b")
            assertEquals("token-a", a.load())
            assertEquals("token-b", b.load())
            val files = File(dir, "accounts").listFiles()!!
            assertEquals(2, files.size)
            // ملف الحساب الأول في مكان الثاني: مفتاح الثاني لا يفكّه
            val aFile = files.first { it.name.startsWith("a-") }
            val bFile = files.first { it.name.startsWith("b-") }
            bFile.writeBytes(aFile.readBytes())
            assertNull(b.load())
            a.clear()
            assertNull(a.load())
            assertFalse(aFile.exists())
            // معرّف يخرج من مجلد الحسابات لا يُقبل
            assertTrue(runCatching { TokenStore.forAccount(dir, "../x") }.isFailure)
        } finally {
            a.clear()
            b.clear()
            dir.deleteRecursively()
        }
    }

    @Test
    fun aDamagedFileReadsAsSignedOut() {
        val store = TokenStore(file, alias)
        store.save(token)
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        file.writeBytes(bytes)
        assertNull("a tampered file must not decrypt", store.load())

        file.writeBytes(byteArrayOf(1))
        assertNull(store.load())
        file.writeBytes(ByteArray(0))
        assertNull(store.load())
    }
}
