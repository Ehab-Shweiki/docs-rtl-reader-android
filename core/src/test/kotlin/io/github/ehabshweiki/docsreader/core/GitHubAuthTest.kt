package io.github.ehabshweiki.docsreader.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.UUID

/** تسجيل الدخول بتطبيق GitHub برمز الجهاز، وتجديد الرمز، أمام الخادم الوهمي. */
class GitHubAuthTest {
    private lateinit var fake: FakeGitHub

    // معرّف وهمي يُبنى عند التشغيل
    private val client = "Iv23" + UUID.randomUUID().toString().replace("-", "").take(16)
    private var clock = 1_800_000_000_000L

    private class MemoryVault(var text: String? = null) : TokenVault {
        var saves = 0
        override fun load() = text
        override fun save(text: String) {
            this.text = text
            saves++
        }
        override fun clear() {
            text = null
        }
    }

    @Before
    fun setUp() {
        fake = FakeGitHub()
        fake.clients += client
    }

    @After
    fun tearDown() = fake.close()

    private fun auth(id: String = client, transport: HttpTransport = UrlConnectionTransport()) = GitHubAuth(id, fake.endpoints(), transport) { clock }

    private fun failure(block: () -> Unit): GitHubException = try {
        block()
        fail("expected a GitHubException")
        throw AssertionError()
    } catch (e: GitHubException) {
        e
    }

    private fun signIn(login: String = "octo"): TokenSet {
        val code = auth().start()
        assertTrue(fake.approve(code.userCode, login))
        return (auth().poll(code) as DevicePoll.Granted).tokens
    }

    @Test
    fun fromTheCodeToTheToken() {
        val code = auth().start()
        assertTrue("a code the user can type", Regex("[A-Z]{4}-[A-Z]{4}").matches(code.userCode))
        assertEquals(40, code.deviceCode.length)
        assertEquals("http://127.0.0.1:${fake.port}/login/device", code.verificationUri)
        assertEquals(clock + 900_000, code.expiresAt)
        assertEquals(5, code.interval)
        val asked = fake.requests.single()
        assertEquals("POST /login/device/code", "${asked.method} ${asked.path}")
        assertNull("no token and no secret is sent to get a code", asked.authorization)
        assertEquals("application/json", asked.headers["accept"])

        // المستخدم لم يكتب الرمز بعد
        assertEquals(DevicePoll.Pending, auth().poll(code))
        // سؤال أسرع من المسموح: GitHub يزيد المهلة ويعلنها
        fake.slowDownOnce = true
        assertEquals(DevicePoll.SlowDown(10), auth().poll(code))
        assertEquals(DevicePoll.Pending, auth().poll(code))

        assertTrue(fake.approve(code.userCode, "octo"))
        val tokens = (auth().poll(code) as DevicePoll.Granted).tokens
        assertTrue(tokens.renewable)
        assertEquals(clock + 28_800_000, tokens.accessExpiresAt)
        assertEquals(clock + 15_897_600_000, tokens.refreshExpiresAt)
        assertEquals("octo", GitHubApi(tokens.access, fake.endpoints()).user().login)
        assertFalse("tokens are not printed", tokens.toString().contains(tokens.access))

        // الرمز يُصرف مرة واحدة
        assertEquals(GitHubErrorKind.INVALID, failure { auth().poll(code) }.kind)
        assertFalse(fake.approve("XXXX-XXXX", "octo"))
    }

    @Test
    fun theUserSaysNoOrTakesTooLong() {
        val refused = auth().start()
        assertTrue(fake.deny(refused.userCode))
        assertEquals(DevicePoll.Denied, auth().poll(refused))

        fake.deviceLifetime = 0
        val late = auth().start()
        assertEquals(clock, late.expiresAt)
        assertEquals(DevicePoll.Expired, auth().poll(late))
    }

    @Test
    fun aBuildThatIsNotSetUpForSignIn() {
        val unknown = failure { auth("Iv23unknown").start() }
        assertEquals(GitHubErrorKind.FORBIDDEN, unknown.kind)
        assertTrue(unknown.message!!.startsWith("incorrect_client_credentials"))

        fake.deviceFlowDisabled = true
        val off = failure { auth().start() }
        assertEquals(GitHubErrorKind.FORBIDDEN, off.kind)
        assertTrue(off.message!!.startsWith("device_flow_disabled"))

        val down = failure { auth(transport = { throw IOException("no route") }).start() }
        assertEquals(GitHubErrorKind.NETWORK, down.kind)
    }

    @Test
    fun aRefreshReplacesBothTokens() {
        val first = signIn()
        fake.requests.clear()
        val second = auth().refresh(first.refresh!!)
        assertNotEquals(first.access, second.access)
        assertNotEquals(first.refresh, second.refresh)
        assertNull("no secret and no token in a header", fake.requests.single().authorization)
        assertEquals("octo", GitHubApi(second.access, fake.endpoints()).user().login)

        // القديمان بطلا
        assertEquals(GitHubErrorKind.UNAUTHORIZED, failure { GitHubApi(first.access, fake.endpoints()).user() }.kind)
        assertEquals(GitHubErrorKind.UNAUTHORIZED, failure { auth().refresh(first.refresh!!) }.kind)
    }

    @Test
    fun theStoredTextOfEachKindOfSignIn() {
        // رمز ملصوق: يُحفظ كما هو، وما حُفظ قبل هذه الخطوة يُقرأ
        assertEquals("ghp_abc", TokenSet("ghp_abc").encode())
        assertEquals(TokenSet("ghp_abc"), TokenSet.decode(" ghp_abc\n"))
        assertFalse(TokenSet("ghp_abc").renewable)
        assertNull(TokenSet.decode(null))
        assertNull(TokenSet.decode(""))
        assertNull("a broken file asks for a new sign-in", TokenSet.decode("{ not json"))

        val full = TokenSet("ghu_a", "ghr_b", 10, 20)
        assertEquals(full, TokenSet.decode(full.encode()))
        assertTrue(full.expiresWithin(now = 5, marginMs = 5))
        assertFalse(full.expiresWithin(now = 4, marginMs = 5))
        assertFalse("a pasted token has no known end", TokenSet("ghp_abc").expiresWithin(Long.MAX_VALUE, 0))
    }

    @Test
    fun theSessionRenewsTheTokenBeforeItEnds() {
        val vault = MemoryVault()
        val session = GitHubSession(vault, { auth() }) { clock }
        assertNull(session.token())
        assertFalse(session.signedIn())

        val first = signIn()
        session.set(first)
        assertEquals(first, TokenSet.decode(vault.text))
        fake.requests.clear()

        // بعيد عن نهايته: لا اتصال
        clock += 7 * 3_600_000L
        assertEquals(first.access, session.token())
        assertTrue(fake.requests.isEmpty())

        // بقي أقل من عشر دقائق: يُجدَّد ويُحفظ الجديد قبل استعماله
        clock += 51 * 60_000L
        val renewed = session.token()!!
        assertNotEquals(first.access, renewed)
        assertEquals(renewed, TokenSet.decode(vault.text)!!.access)
        assertNotEquals(first.refresh, TokenSet.decode(vault.text)!!.refresh)
        assertEquals(1, fake.requests.size)
        assertEquals("octo", GitHubApi(renewed, fake.endpoints()).user().login)

        // جلسة جديدة (التطبيق أُعيد فتحه) تقرأ ما حُفظ ولا تجدّد من جديد
        fake.requests.clear()
        assertEquals(renewed, GitHubSession(vault, { auth() }) { clock }.token())
        assertTrue(fake.requests.isEmpty())

        // رمز ملصوق لا يُجدَّد أبداً
        val pasted = GitHubSession(MemoryVault("ghp_pasted"), { auth() }) { Long.MAX_VALUE }
        assertEquals("ghp_pasted", pasted.token())
        assertNull(pasted.renewAfterRejection("ghp_pasted"))
        assertTrue(fake.requests.isEmpty())
    }

    @Test
    fun withoutAConnectionTheSignInIsKept() {
        val vault = MemoryVault()
        val first = signIn()
        val offline = GitHubSession(vault, { auth(transport = { throw IOException("no route") }) }) { clock }
        offline.set(first)
        clock += 9 * 3_600_000L
        assertEquals("the old token is returned; the request after it fails for the same reason", first.access, offline.token())
        assertFalse(offline.lapsed)
        assertEquals(first, TokenSet.decode(vault.text))

        // بناء بلا معرّف تطبيق: الرمز يبقى كما هو
        assertEquals(first.access, GitHubSession(vault, { null }) { clock }.token())

        // عاد الاتصال: يُجدَّد
        assertNotEquals(first.access, GitHubSession(vault, { auth() }) { clock }.token())
    }

    @Test
    fun theSessionEndsWhenTheRefreshIsRefused() {
        val vault = MemoryVault()
        val session = GitHubSession(vault, { auth() }) { clock }
        session.set(signIn())
        // مرّت ستة أشهر بلا استعمال، أو أُلغي الإذن على GitHub
        fake.refreshTokens.clear()
        clock += 9 * 3_600_000L
        assertNull(session.token())
        assertTrue(session.lapsed)
        assertFalse(session.signedIn())
        assertNull("nothing is left on the device", vault.text)

        session.set(signIn())
        assertFalse(session.lapsed)
    }

    @Test
    fun aTokenRefusedBeforeItsTimeIsRenewedOnce() {
        val vault = MemoryVault()
        val session = GitHubSession(vault, { auth() }) { clock }
        val first = signIn()
        session.set(first)
        // GitHub أنهى الرمز قبل موعده (ساعة الجهاز متأخرة مثلاً)
        fake.expire(first.access)
        assertEquals(first.access, session.token())
        assertEquals(GitHubErrorKind.UNAUTHORIZED, failure { GitHubApi(first.access, fake.endpoints()).user() }.kind)

        val second = session.renewAfterRejection(first.access)!!
        assertNotEquals(first.access, second)
        assertEquals("octo", GitHubApi(second, fake.endpoints()).user().login)
        // خيط آخر سأل عن الرمز المرفوض نفسه: يأخذ الجديد دون تجديد ثانٍ
        fake.requests.clear()
        assertEquals(second, session.renewAfterRejection(first.access))
        assertTrue(fake.requests.isEmpty())

        // الإذن أُلغي على GitHub: لا رمز جديد، والحساب يخرج
        fake.expire(second)
        fake.refreshTokens.clear()
        assertNull(session.renewAfterRejection(second))
        assertTrue(session.lapsed)

        session.clear()
        assertNull(vault.text)
    }
}
