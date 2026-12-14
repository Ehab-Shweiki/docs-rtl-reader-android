package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.URLEncoder

/**
 * الرمز وما يلزم لتجديده. رمز وصول شخصي لصقه المستخدم: [access] وحده.
 * دخول بتطبيق GitHub: رمز قصير العمر مع رمز تجديد يُستعمل مرة واحدة.
 */
@Serializable
data class TokenSet(
    val access: String,
    val refresh: String? = null,
    /** متى ينتهي [access]، بالميلي ثانية. */
    val accessExpiresAt: Long? = null,
    val refreshExpiresAt: Long? = null,
) {
    val renewable: Boolean get() = refresh != null

    /** انتهى أو يكاد: يُجدَّد قبل استعماله. */
    fun expiresWithin(now: Long, marginMs: Long): Boolean = accessExpiresAt != null && accessExpiresAt - now <= marginMs

    /** النص الذي يُحفظ مشفَّراً. رمز بلا تجديد يُحفظ كما هو، كما كان قبل هذه الخطوة. */
    fun encode(): String = if (refresh == null && accessExpiresAt == null) access else json.encodeToString(serializer(), this)

    // الرموز لا تظهر في السجلات
    override fun toString() = "TokenSet(renewable=$renewable)"

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String?): TokenSet? {
            val t = text?.trim().orEmpty()
            if (t.isEmpty()) return null
            if (!t.startsWith("{")) return TokenSet(t)
            return runCatching { json.decodeFromString(serializer(), t) }.getOrNull()?.takeIf { it.access.isNotEmpty() }
        }
    }
}

/** ما يعرضه التطبيق للمستخدم ليأذن له على GitHub: يكتب [userCode] في الصفحة [verificationUri]. */
data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresAt: Long,
    /** أقل مدة بين سؤالين، بالثواني. */
    val interval: Int,
)

sealed interface DevicePoll {
    /** المستخدم لم يُدخل الرمز بعد. */
    data object Pending : DevicePoll

    /** السؤال أسرع مما يسمح به GitHub: يُنتظر [interval] ثانية بين كل سؤالين من الآن. */
    data class SlowDown(val interval: Int) : DevicePoll

    data class Granted(val tokens: TokenSet) : DevicePoll

    /** المستخدم ضغط «إلغاء» على GitHub. */
    data object Denied : DevicePoll

    /** انتهت مهلة الرمز قبل إدخاله. */
    data object Expired : DevicePoll
}

/**
 * تسجيل الدخول بتطبيق GitHub عبر «رمز الجهاز» (device flow): لا سرّ في التطبيق، ولا يرى التطبيق
 * كلمة المرور. [clientId] معرّف علني للتطبيق المسجَّل على GitHub، وليس سراً.
 */
class GitHubAuth(
    private val clientId: String,
    private val endpoints: GitHubEndpoints = GitHubEndpoints(),
    private val transport: HttpTransport = UrlConnectionTransport(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** يطلب رمزاً يكتبه المستخدم على GitHub. */
    fun start(): DeviceCode {
        val o = post("/login/device/code", mapOf("client_id" to clientId))
        o.string("error")?.let { throw failure(it, o) }
        val device = o.string("device_code")
        val user = o.string("user_code")
        val uri = o.string("verification_uri")
        if (device == null || user == null || uri == null) throw GitHubException(GitHubErrorKind.INVALID, "GitHub's answer has no code")
        return DeviceCode(
            deviceCode = device,
            userCode = user,
            verificationUri = uri,
            expiresAt = now() + (o.long("expires_in") ?: DEFAULT_CODE_LIFETIME) * 1000,
            interval = (o.long("interval") ?: DEFAULT_INTERVAL).toInt().coerceAtLeast(1),
        )
    }

    /** سؤال واحد: هل أذن المستخدم؟ */
    fun poll(code: DeviceCode): DevicePoll {
        val o = post(
            "/login/oauth/access_token",
            mapOf("client_id" to clientId, "device_code" to code.deviceCode, "grant_type" to DEVICE_GRANT),
        )
        return when (val error = o.string("error")) {
            null -> DevicePoll.Granted(tokens(o))
            "authorization_pending" -> DevicePoll.Pending
            "slow_down" -> DevicePoll.SlowDown((o.long("interval")?.toInt() ?: (code.interval + SLOW_DOWN_STEP)).coerceAtLeast(1))
            "access_denied" -> DevicePoll.Denied
            // التوثيق يسمّيه بالاسمين
            "expired_token", "token_expired" -> DevicePoll.Expired
            else -> throw failure(error, o)
        }
    }

    /**
     * رمز جديد برمز التجديد. بعد نجاحه يبطل الرمز القديم ورمز تجديده معاً: يجب حفظ ما يعود.
     * رمز تجديد مرفوض يرمي [GitHubErrorKind.UNAUTHORIZED]: يُطلب الدخول من جديد.
     */
    fun refresh(refreshToken: String): TokenSet {
        val o = post(
            "/login/oauth/access_token",
            mapOf("client_id" to clientId, "grant_type" to "refresh_token", "refresh_token" to refreshToken),
        )
        o.string("error")?.let { throw failure(it, o) }
        return tokens(o)
    }

    private fun tokens(o: JsonObject): TokenSet {
        val access = o.string("access_token") ?: throw GitHubException(GitHubErrorKind.INVALID, "GitHub's answer has no token")
        val at = now()
        return TokenSet(
            access = access,
            refresh = o.string("refresh_token"),
            accessExpiresAt = o.long("expires_in")?.let { at + it * 1000 },
            refreshExpiresAt = o.long("refresh_token_expires_in")?.let { at + it * 1000 },
        )
    }

    private fun failure(error: String, o: JsonObject): GitHubException {
        val kind = when (error) {
            "bad_refresh_token" -> GitHubErrorKind.UNAUTHORIZED
            // التطبيق المسجَّل على GitHub غير مهيأ لهذا الدخول، أو المعرّف خاطئ
            "device_flow_disabled", "incorrect_client_credentials", "unsupported_grant_type" -> GitHubErrorKind.FORBIDDEN
            else -> GitHubErrorKind.INVALID
        }
        // وصف GitHub للخطأ لا يحوي رمزاً. اسم الخطأ يسبقه ليُعرف في الرسالة
        return GitHubException(kind, listOfNotNull(error, o.string("error_description")).joinToString(": "))
    }

    private fun post(path: String, form: Map<String, String>): JsonObject {
        val body = form.entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val headers = mapOf(
            "Accept" to "application/json",
            "Content-Type" to "application/x-www-form-urlencoded",
            "User-Agent" to GitHubApi.USER_AGENT,
        )
        val res = try {
            transport.execute(HttpRequest("POST", endpoints.loginBase + path, headers, body))
        } catch (e: GitHubException) {
            throw e
        } catch (e: IOException) {
            throw GitHubException(GitHubErrorKind.NETWORK, e.message ?: e.javaClass.simpleName, cause = e)
        }
        val parsed = runCatching { json.parseToJsonElement(res.body) as? JsonObject }.getOrNull()
        // GitHub يجيب 200 حتى للأخطاء، والخطأ في الحقل error
        if (parsed != null && (res.status in 200..299 || parsed.containsKey("error"))) return parsed
        val kind = when {
            res.status == 429 -> GitHubErrorKind.RATE_LIMITED
            res.status == 404 -> GitHubErrorKind.NOT_FOUND
            res.status >= 500 -> GitHubErrorKind.SERVER
            else -> GitHubErrorKind.INVALID
        }
        throw GitHubException(kind, "HTTP ${res.status}", res.status)
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    companion object {
        const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
        private const val DEFAULT_CODE_LIFETIME = 900L
        private const val DEFAULT_INTERVAL = 5L
        private const val SLOW_DOWN_STEP = 5
    }
}

/** أين يُحفظ نص الرموز: على الجهاز مخزن مشفَّر، وفي الاختبارات ذاكرة. */
interface TokenVault {
    fun load(): String?
    fun save(text: String)
    fun clear()
}

/**
 * الرمز الحالي للحساب. يُقرأ من المخزن مرة ويبقى في الذاكرة، ويُجدَّد قبل انتهائه إن كان يتجدد.
 * كل النداءات متزامنة: رمز التجديد يُستعمل مرة واحدة، فلا يجوز أن يجدّد خيطان معاً.
 */
class GitHubSession(
    private val vault: TokenVault,
    /** null إن لم يُهيَّأ هذا البناء للدخول بتطبيق GitHub: الرمز الملصوق يعمل وحده. */
    private val auth: () -> GitHubAuth?,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var loaded = false
    private var tokens: TokenSet? = null

    /** صحيح بعد أن رفض GitHub رمز التجديد: الحساب خرج دون طلب المستخدم، إلى أن يدخل من جديد. */
    @get:Synchronized
    var lapsed: Boolean = false
        private set

    private fun current(): TokenSet? {
        if (!loaded) {
            tokens = TokenSet.decode(vault.load())
            loaded = true
        }
        return tokens
    }

    @Synchronized
    fun signedIn(): Boolean = current() != null

    /**
     * الرمز الذي يُرسَل الآن، أو null إن لم يكن دخول. قد يتصل بـ GitHub ليجدّده: لا يُستدعى من الخيط الرئيسي.
     * إن تعذّر التجديد لانقطاع الاتصال يعود الرمز الحالي: الطلب الذي يليه سيفشل للسبب نفسه.
     */
    @Synchronized
    fun token(): String? {
        val t = current() ?: return null
        if (!t.renewable || !t.expiresWithin(now(), RENEW_MARGIN_MS)) return t.access
        return renew(t)?.access
    }

    /**
     * يُستدعى حين يرفض GitHub الرمز [rejected] (401): إن كان يتجدد جُدّد وعاد الرمز الجديد ليُعاد الطلب،
     * وإلا null.
     */
    @Synchronized
    fun renewAfterRejection(rejected: String): String? {
        val t = current() ?: return null
        // خيط آخر جدّده في الأثناء
        if (t.access != rejected) return t.access
        if (!t.renewable) return null
        return renew(t)?.access?.takeIf { it != rejected }
    }

    private fun renew(t: TokenSet): TokenSet? {
        val client = auth() ?: return t
        val fresh = try {
            client.refresh(t.refresh ?: return t)
        } catch (e: GitHubException) {
            if (e.kind != GitHubErrorKind.UNAUTHORIZED) return t
            // رمز التجديد لم يعد مقبولاً (مرّت ستة أشهر، أو أُلغي الإذن على GitHub)
            lapsed = true
            tokens = null
            vault.clear()
            return null
        }
        // يُحفظ قبل أن يُستعمل: القديم بطل عند GitHub
        vault.save(fresh.encode())
        tokens = fresh
        return fresh
    }

    @Synchronized
    fun set(fresh: TokenSet) {
        vault.save(fresh.encode())
        tokens = fresh
        loaded = true
        lapsed = false
    }

    @Synchronized
    fun clear() {
        tokens = null
        loaded = true
        vault.clear()
    }

    companion object {
        /** يُجدَّد الرمز إن بقي من عمره أقل من هذا: طلب طويل (استنساخ) لا ينتهي رمزه في أثنائه. */
        const val RENEW_MARGIN_MS = 10 * 60 * 1000L
    }
}

/**
 * ينفّذ استنساخاً أو تحديثاً ببيانات الدخول لعنوان المستودع: للمستودعات على GitHub فقط، وعبر https.
 * رمز رُفض قبل موعده يُجدَّد وتُعاد العملية مرة واحدة. تشترك فيه الواجهة والتحديث في الخلفية، بجلسة
 * واحدة: رمز التجديد لا يصلح إلا مرة، فجلستان في الذاكرة كانت إحداهما ستُخرج الحساب. لا يُستدعى من
 * الخيط الرئيسي.
 */
fun <T> GitHubSession.withGit(url: String, endpoints: GitHubEndpoints, token: String?, block: (GitCredentials?) -> T): T {
    val credentials = GitCredentials.forUrl(url, token, endpoints)
    return try {
        block(credentials)
    } catch (e: Exception) {
        if (token == null || credentials == null || gitErrorKind(e) != GitErrorKind.AUTH) throw e
        val fresh = renewAfterRejection(token) ?: throw e
        block(GitCredentials.forUrl(url, fresh, endpoints))
    }
}
