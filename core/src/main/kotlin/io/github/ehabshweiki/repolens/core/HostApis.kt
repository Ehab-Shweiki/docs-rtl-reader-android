package io.github.ehabshweiki.repolens.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.Base64
import java.util.Locale

/** صاحب الرمز كما يعيده الموقع عند الدخول (P4.43). */
data class HostUser(
    val login: String,
    val name: String? = null,
    /** اسم المستخدم الذي يُرسَل مع الرمز في git عبر https. */
    val gitUser: String,
    val tokenExpiresAt: Long? = null,
    val scopes: List<String>? = null,
)

/** ما يحتاجه التطبيق من موقع git لحساب عليه: التحقق من الرمز، ومستودعات الحساب. */
interface HostApi {
    fun user(): HostUser

    /** المستودعات التي يصل إليها الحساب، الأحدث تغييراً أولاً. */
    fun reachable(): Reachable

    /**
     * اسم المستودع [owner]/[name] الكامل على الموقع الآن (P4.47): المواقع الأربعة تحوّل اسماً قديماً إلى الجديد
     * بعد إعادة التسمية أو النقل.
     */
    fun fullName(owner: String, name: String): String
}

/**
 * عملاء المواقع (P4.43). كلٌّ يرسل الرمز إلى أساس واجهة موقعه وحده: تحويل إلى خادم آخر يُرفض، والرمز لا يظهر
 * في رسائل الأخطاء. الأخطاء بأنواع [GitHubErrorKind] نفسها لكل المواقع.
 */
object HostApis {
    /** عميل لموقع [site] برمز لم يُتحقق منه بعد (عند الإضافة). [email] لـ Bitbucket وحده. */
    fun forSite(site: HostSite, token: String, email: String? = null, transport: HttpTransport = UrlConnectionTransport(), viaApp: Boolean = false): HostApi =
        when (site.kind) {
            WebHostKind.GITHUB -> GitHubHostApi(GitHubApi(token, endpoints(site.webBase, site.apiBase), transport), viaApp)
            WebHostKind.GITLAB -> GitLabApi(site.apiBase, token, transport)
            WebHostKind.GITEA -> GiteaApi(site.apiBase, token, transport)
            WebHostKind.BITBUCKET -> BitbucketApi(site.apiBase, email.orEmpty(), token, transport)
            WebHostKind.OTHER -> throw GitHubException(GitHubErrorKind.INVALID, "No sign-in for this site")
        }

    fun forAccount(account: HostAccount, token: String, transport: HttpTransport = UrlConnectionTransport()): HostApi =
        forSite(HostSite.of(account), token, account.email, transport, account.viaApp)

    /**
     * عميل بلا رمز لموقع المستودع [site] (P4.47)، لمستودع عام بلا حساب: لا يُرسَل إليه رمز أيّ حساب. null لموقع
     * لا تُعرف واجهته.
     */
    fun anonymous(site: RepoSite, endpoints: GitHubEndpoints, transport: HttpTransport = UrlConnectionTransport()): HostApi? = when (site.kind) {
        WebHostKind.GITHUB -> GitHubHostApi(GitHubApi("", endpoints, transport), false)
        WebHostKind.GITLAB -> GitLabApi("${site.base}/api/v4", "", transport)
        WebHostKind.GITEA -> GiteaApi("${site.base}/api/v1", "", transport)
        WebHostKind.BITBUCKET -> BitbucketApi(HostSite.BITBUCKET.apiBase, "", "", transport)
        WebHostKind.OTHER -> null
    }

    /** عناوين GitHub لحساب GitHub (الحقيقي، أو الخادم الوهمي في نسخة الاختبار). */
    fun endpoints(account: HostAccount): GitHubEndpoints = endpoints(account.webBase, account.apiBase)

    private fun endpoints(webBase: String, apiBase: String): GitHubEndpoints =
        GitHubEndpoints(apiBase = apiBase, gitHost = runCatching { URI(webBase).host }.getOrNull().orEmpty(), loginBase = webBase)
}

private class GitHubHostApi(private val api: GitHubApi, private val viaApp: Boolean) : HostApi {
    override fun user(): HostUser = api.user().let { HostUser(it.login, it.name, "x-access-token", it.tokenExpiresAt, it.scopes) }

    override fun reachable(): Reachable = api.reachable(viaApp)

    override fun fullName(owner: String, name: String): String = api.fullName(RemoteIdentity("", owner, name))
}

/**
 * طلبات REST إلى [apiBase] بترويسة الدخول [auth]. تحويل داخل الخادم نفسه يُتبع، وإلى خادم آخر يُرفض فلا تذهب
 * الترويسة إليه. روابط الصفحات التالية المطلقة (Bitbucket) تُقبل على الخادم نفسه فقط.
 */
internal class RestClient(
    private val apiBase: String,
    private val auth: Pair<String, String>?,
    private val transport: HttpTransport,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun get(pathOrUrl: String): HttpResponse {
        var url = if (pathOrUrl.startsWith("https://") || pathOrUrl.startsWith("http://")) pathOrUrl else apiBase + pathOrUrl
        if (!sameOrigin(url, apiBase)) throw GitHubException(GitHubErrorKind.INVALID, "Link to another server refused")
        val headers = buildMap {
            auth?.let { (k, v) -> put(k, v) }
            put("Accept", "application/json")
            put("User-Agent", GitHubApi.USER_AGENT)
        }
        repeat(MAX_REDIRECTS + 1) {
            val res = try {
                transport.execute(HttpRequest("GET", url, headers))
            } catch (e: GitHubException) {
                throw e
            } catch (e: IOException) {
                throw GitHubException(GitHubErrorKind.NETWORK, e.message ?: e.javaClass.simpleName, cause = e)
            }
            if (res.status !in 300..399 || res.status == 304) return check(res)
            val next = res.headers["location"]?.let { runCatching { URI(url).resolve(it).toString() }.getOrNull() }
            if (next == null || !sameOrigin(next, apiBase)) throw GitHubException(GitHubErrorKind.INVALID, "Redirect to another server refused", res.status)
            url = next
        }
        throw GitHubException(GitHubErrorKind.INVALID, "Too many redirects")
    }

    fun obj(pathOrUrl: String): JsonObject = parse(get(pathOrUrl)) as? JsonObject
        ?: throw GitHubException(GitHubErrorKind.INVALID, "Unexpected answer")

    fun parse(res: HttpResponse): JsonElement = try {
        json.parseToJsonElement(res.body)
    } catch (e: Exception) {
        throw GitHubException(GitHubErrorKind.INVALID, "Unexpected answer", res.status, cause = e)
    }

    private fun check(res: HttpResponse): HttpResponse {
        if (res.status in 200..299) return res
        val o = runCatching { json.parseToJsonElement(res.body) as? JsonObject }.getOrNull()
        // GitLab وGitea: message؛ Bitbucket: error.message. نص الموقع لا يحوي الرمز
        val message = o?.str("message") ?: (o?.get("error") as? JsonObject)?.str("message") ?: o?.str("error") ?: "HTTP ${res.status}"
        val kind = when {
            res.status == 429 -> GitHubErrorKind.RATE_LIMITED
            res.status == 401 -> GitHubErrorKind.UNAUTHORIZED
            res.status == 403 -> GitHubErrorKind.FORBIDDEN
            res.status == 404 || res.status == 410 -> GitHubErrorKind.NOT_FOUND
            res.status >= 500 -> GitHubErrorKind.SERVER
            else -> GitHubErrorKind.INVALID
        }
        throw GitHubException(kind, message, res.status)
    }

    companion object {
        private const val MAX_REDIRECTS = 3

        fun sameOrigin(a: String, b: String): Boolean {
            val x = runCatching { URI(a) }.getOrNull() ?: return false
            val y = runCatching { URI(b) }.getOrNull() ?: return false
            return x.scheme.equals(y.scheme, true) && x.host.equals(y.host, true) && x.port == y.port
        }
    }
}

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

/** أقصى عدد صفحات تُقرأ من قائمة المستودعات: حساب بآلاف المستودعات لا يعلّق التطبيق. */
private const val MAX_PAGES = 20

/** GitLab (gitlab.com أو خادم ذاتي): رمز وصول شخصي في ترويسة PRIVATE-TOKEN. */
internal class GitLabApi(apiBase: String, token: String, transport: HttpTransport) : HostApi {
    // بلا رمز: طلب عام، بلا ترويسة دخول فارغة
    private val rest = RestClient(apiBase, token.takeIf { it.isNotBlank() }?.let { "PRIVATE-TOKEN" to it }, transport)

    override fun fullName(owner: String, name: String): String =
        rest.obj("/projects/" + enc("$owner/$name")).str("path_with_namespace") ?: throw GitHubException(GitHubErrorKind.INVALID, "No path_with_namespace")

    override fun user(): HostUser {
        val o = rest.obj("/user")
        val login = o.str("username") ?: throw GitHubException(GitHubErrorKind.INVALID, "GitLab's answer has no username")
        // موعد انتهاء الرمز نفسه، إن أذنت صلاحياته بقراءته
        val expires = runCatching { rest.obj("/personal_access_tokens/self").str("expires_at") }.getOrNull()?.let(::dayEnd)
        return HostUser(login, o.str("name"), gitUser = login, tokenExpiresAt = expires)
    }

    override fun reachable(): Reachable {
        val out = ArrayList<RepoInfo>()
        for (page in 1..MAX_PAGES) {
            val list = rest.parse(rest.get("/projects?membership=true&simple=true&per_page=100&order_by=last_activity_at&page=$page")) as? JsonArray ?: break
            for (e in list) {
                val o = e as? JsonObject ?: continue
                val full = o.str("path_with_namespace") ?: continue
                val clone = o.str("http_url_to_repo") ?: continue
                out += RepoInfo(
                    fullName = full,
                    private = o.str("visibility") != "public",
                    cloneUrl = clone,
                    defaultBranch = o.str("default_branch"),
                    description = o.str("description"),
                    pushedAt = o.str("last_activity_at")?.let { GitHubApi.parseTime(it) },
                )
            }
            if (list.size < 100) break
        }
        return Reachable(out.sortedByDescending { it.pushedAt ?: 0 })
    }
}

/** Gitea وForgejo (ومنها Codeberg): الرمز في ترويسة Authorization بكلمة token. */
internal class GiteaApi(apiBase: String, token: String, transport: HttpTransport) : HostApi {
    private val rest = RestClient(apiBase, token.takeIf { it.isNotBlank() }?.let { "Authorization" to "token $it" }, transport)

    override fun fullName(owner: String, name: String): String =
        rest.obj("/repos/${enc(owner)}/${enc(name)}").str("full_name") ?: throw GitHubException(GitHubErrorKind.INVALID, "No full_name")

    override fun user(): HostUser {
        val o = rest.obj("/user")
        val login = o.str("login") ?: throw GitHubException(GitHubErrorKind.INVALID, "The answer has no login")
        return HostUser(login, o.str("full_name"), gitUser = login)
    }

    override fun reachable(): Reachable {
        val out = ArrayList<RepoInfo>()
        for (page in 1..MAX_PAGES) {
            val list = rest.parse(rest.get("/user/repos?limit=50&page=$page")) as? JsonArray ?: break
            for (e in list) {
                val o = e as? JsonObject ?: continue
                val full = o.str("full_name") ?: continue
                val clone = o.str("clone_url") ?: continue
                out += RepoInfo(
                    fullName = full,
                    private = (o["private"] as? JsonPrimitive)?.contentOrNull == "true",
                    cloneUrl = clone,
                    defaultBranch = o.str("default_branch"),
                    description = o.str("description"),
                    pushedAt = o.str("updated_at")?.let { GitHubApi.parseTime(it) },
                )
            }
            if (list.size < 50) break
        }
        return Reachable(out.sortedByDescending { it.pushedAt ?: 0 })
    }
}

/**
 * Bitbucket Cloud برمز API من Atlassian: الواجهة ببريد الحساب والرمز (Basic)، وgit باسم
 * x-bitbucket-api-token-auth والرمز. القائمة الشاملة لكل المستودعات أُزيلت من Bitbucket (2026)، فتُقرأ
 * مساحات العمل ثم مستودعات كل منها.
 */
internal class BitbucketApi(apiBase: String, email: String, token: String, transport: HttpTransport) : HostApi {
    private val rest = RestClient(
        apiBase,
        token.takeIf { it.isNotBlank() }?.let { "Authorization" to "Basic " + Base64.getEncoder().encodeToString("$email:$it".toByteArray()) },
        transport,
    )

    override fun fullName(owner: String, name: String): String =
        rest.obj("/repositories/${enc(owner)}/${enc(name)}").str("full_name") ?: throw GitHubException(GitHubErrorKind.INVALID, "No full_name")

    override fun user(): HostUser {
        val o = rest.obj("/user")
        val login = o.str("username") ?: o.str("nickname") ?: throw GitHubException(GitHubErrorKind.INVALID, "Bitbucket's answer has no username")
        return HostUser(login, o.str("display_name"), gitUser = GIT_USER)
    }

    override fun reachable(): Reachable {
        val slugs = LinkedHashSet<String>()
        runCatching {
            values("/user/workspaces?pagelen=100").forEach { v -> (v["workspace"] as? JsonObject)?.str("slug")?.let(slugs::add) }
        }
        // مساحة عمل المستخدم الشخصية باسمه، إن لم تُقرأ القائمة
        if (slugs.isEmpty()) slugs += user().login.lowercase(Locale.ROOT)
        val out = ArrayList<RepoInfo>()
        var failure: Exception? = null
        for (slug in slugs) {
            try {
                values("/repositories/${enc(slug)}?pagelen=100&sort=-updated_on").forEach { o -> repo(o)?.let(out::add) }
            } catch (e: GitHubException) {
                failure = e
            }
        }
        if (out.isEmpty()) failure?.let { throw it }
        return Reachable(out.distinctBy { it.fullName.lowercase(Locale.ROOT) }.sortedByDescending { it.pushedAt ?: 0 })
    }

    /** عناصر قائمة بصفحاتها: رابط الصفحة التالية مطلق في الحقل next. */
    private fun values(first: String): List<JsonObject> {
        val out = ArrayList<JsonObject>()
        var next: String? = first
        var pages = 0
        while (next != null && pages++ < MAX_PAGES) {
            val o = rest.obj(next)
            (o["values"] as? JsonArray)?.forEach { (it as? JsonObject)?.let(out::add) }
            next = o.str("next")
        }
        return out
    }

    private fun repo(o: JsonObject): RepoInfo? {
        val full = o.str("full_name") ?: return null
        val clone = ((o["links"] as? JsonObject)?.get("clone") as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.str("name") == "https" }
            ?.str("href")
            // الرابط يحمل اسم المستخدم (https://user@bitbucket.org/…): يُحذف، فاسم git يأتي من الحساب
            ?.replace(Regex("^(https://)[^@/]+@"), "$1")
            ?: "https://bitbucket.org/$full.git"
        return RepoInfo(
            fullName = full,
            private = (o["is_private"] as? JsonPrimitive)?.contentOrNull == "true",
            cloneUrl = clone,
            defaultBranch = (o["mainbranch"] as? JsonObject)?.str("name"),
            description = o.str("description"),
            pushedAt = o.str("updated_on")?.let { GitHubApi.parseTime(it) },
        )
    }

    companion object {
        /** اسم المستخدم في git مع رمز API، كما توثّقه Atlassian. */
        const val GIT_USER = "x-bitbucket-api-token-auth"
    }
}

/** «2026-12-31» نهاية ذلك اليوم بتوقيت UTC، بالميلي ثانية. */
private fun dayEnd(date: String): Long? =
    runCatching { java.time.LocalDate.parse(date.trim()).plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() - 1 }.getOrNull()
