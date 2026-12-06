package io.github.ehabshweiki.docsreader.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * خادم GitHub وهمي للاختبارات: واجهة REST تحت /api، ومستودعات git عبر HTTP (بـ git http-backend)
 * تطلب رمز الدخول للمستودعات الخاصة كما يفعل GitHub.
 * يُشغَّل أيضاً وحده (main) ليتصل به التطبيق على المحاكي: انظر docs/testing/README.md.
 */
class FakeGitHub(
    /** مجلد فيه owner/name.git لكل مستودع، أو null لواجهة REST فقط. */
    private val reposRoot: File? = null,
    port: Int = 0,
    anyAddress: Boolean = false,
    private val verbose: Boolean = false,
) : Closeable {
    class User(val login: String, val name: String? = null, val scopes: String? = null, val expires: String? = null)

    class Seen(val method: String, val path: String, val headers: Map<String, String>, val query: String? = null) {
        val authorization: String? get() = headers["authorization"]
    }

    /** الرموز المقبولة وأصحابها. */
    val users = ConcurrentHashMap<String, User>()

    /** المستودعات الخاصة، بصيغة owner/name. */
    val privateRepos: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** مستودعات لا يصل إليها رمز معيّن (رمز دقيق لم يُمنح هذا المستودع). */
    val denied = ConcurrentHashMap<String, Set<String>>()

    /** Pull Request مفتوح: فرعه [head] وهدفه [base]، في المستودع [repo] (owner/name). */
    class Pull(val repo: String, val number: Int, val head: String, val base: String)

    /** ما أنشأه التطبيق: review أو commit أو issue، مع ما أُرسل فيه. */
    class Created(val kind: String, val repo: String, val body: JsonObject, val url: String) {
        fun string(key: String): String? = (body[key] as? JsonPrimitive)?.contentOrNull
        fun int(key: String): Int? = (body[key] as? JsonPrimitive)?.intOrNull
    }

    val pulls = CopyOnWriteArrayList<Pull>()

    /** صلاحيات لم تُمنح لرمز دقيق: pull_requests أو issues أو contents. */
    val missing = ConcurrentHashMap<String, Set<String>>()

    /** مستودعات أُطفئت فيها الـ Issues. */
    val issuesDisabled: MutableSet<String> = ConcurrentHashMap.newKeySet()

    val created = CopyOnWriteArrayList<Created>()

    private val ids = AtomicLong(1000)

    /** كل طلب وصل، ليتحقق الاختبار مما أُرسل فعلاً. */
    val requests = CopyOnWriteArrayList<Seen>()

    /** ردود خاصة باختبار، بمفتاح مثل "GET /api/user". */
    val routes = ConcurrentHashMap<String, (HttpExchange) -> Unit>()

    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "fake-github").apply { isDaemon = true } }
    private val server: HttpServer = HttpServer.create(
        InetSocketAddress(if (anyAddress) InetAddress.getByName("0.0.0.0") else InetAddress.getLoopbackAddress(), port), 0,
    )

    val port: Int get() = server.address.port

    fun endpoints(host: String = "127.0.0.1") = GitHubEndpoints(apiBase = "http://$host:$port/api", gitHost = host)

    fun repoUrl(repo: String, host: String = "127.0.0.1") = "http://$host:$port/$repo.git"

    init {
        server.executor = pool
        server.createContext("/") { ex ->
            try {
                handle(ex)
            } catch (e: Exception) {
                if (verbose) e.printStackTrace()
                runCatching { ex.reply(500, """{"message":"fake server error"}""") }
            } finally {
                ex.close()
            }
        }
        server.start()
    }

    override fun close() {
        server.stop(0)
        pool.shutdownNow()
    }

    private fun handle(ex: HttpExchange) {
        val path = ex.requestURI.path
        val headers = ex.requestHeaders.map { (k, v) -> k.lowercase() to v.joinToString(", ") }.toMap()
        requests += Seen(ex.requestMethod, path, headers, ex.requestURI.rawQuery)
        if (verbose) println("${ex.requestMethod} ${ex.requestURI} auth=${if (headers["authorization"] != null) "yes" else "no"}")

        routes["${ex.requestMethod} $path"]?.let { return it(ex) }
        GIT_PATH.matchEntire(path)?.let { return git(ex, it.groupValues[1], it.groupValues[2]) }
        if (!path.startsWith("/api/")) return ex.reply(404, """{"message":"Not Found"}""")

        val token = headers["authorization"]?.removePrefix("Bearer ")?.trim()
        val user = token?.let { users[it] }
            ?: return ex.reply(401, """{"message":"Bad credentials","documentation_url":"https://docs.github.com/rest"}""")
        REPO_API.matchEntire(path.removePrefix("/api"))?.let { return repoApi(ex, token, it.groupValues[1], it.groupValues[2]) }
        when ("${ex.requestMethod} ${path.removePrefix("/api")}") {
            "GET /user" -> {
                user.scopes?.let { ex.responseHeaders.add("X-OAuth-Scopes", it) }
                user.expires?.let { ex.responseHeaders.add("github-authentication-token-expiration", it) }
                val name = user.name?.let { "\"$it\"" } ?: "null"
                ex.reply(200, """{"login":"${user.login}","id":1,"name":$name,"type":"User"}""")
            }
            else -> ex.reply(404, """{"message":"Not Found"}""")
        }
    }

    // ───────── واجهة المستودع: ما يحتاجه إرسال التعليقات ─────────

    private fun repoApi(ex: HttpExchange, token: String, repo: String, rest: String) {
        val dir = reposRoot?.let { File(it, "$repo.git") }
        // مستودع غير موجود أو لم يُمنح للرمز: الجواب واحد، كما في GitHub
        if (dir == null || !dir.isDirectory || repo in denied[token].orEmpty()) return ex.reply(404, NOT_FOUND)
        val web = "http://${ex.requestHeaders.getFirst("Host")}/$repo"

        fun allowed(permission: String, level: String): Boolean {
            if (permission !in missing[token].orEmpty()) return true
            ex.responseHeaders.add("X-Accepted-GitHub-Permissions", "$permission=$level")
            ex.reply(403, """{"message":"Resource not accessible by personal access token","documentation_url":"https://docs.github.com/rest"}""")
            return false
        }

        fun body(): JsonObject? = runCatching { Json.parseToJsonElement(ex.requestBody.readBytes().toString(Charsets.UTF_8)) as JsonObject }.getOrNull()
        fun invalid(resource: String, field: String, message: String) = ex.reply(
            422,
            buildJsonObject {
                put("message", "Validation Failed")
                put("errors", buildJsonArray { add(buildJsonObject { put("resource", resource); put("code", "custom"); put("field", field); put("message", message) }) })
            }.toString(),
        )

        fun created(kind: String, sent: JsonObject, url: String, number: Int? = null) {
            val id = ids.incrementAndGet()
            created += Created(kind, repo, sent, url)
            if (verbose) println("created $kind in $repo: $sent")
            ex.reply(201, buildJsonObject { put("id", id); put("html_url", url); number?.let { put("number", it) } }.toString())
        }

        val method = ex.requestMethod
        PULL_COMMENTS.matchEntire(rest)?.takeIf { method == "POST" }?.let { m ->
            if (!allowed("pull_requests", "write")) return
            val pull = pulls.firstOrNull { it.repo == repo && it.number == m.groupValues[1].toInt() } ?: return ex.reply(404, NOT_FOUND)
            val sent = body() ?: return ex.reply(400, """{"message":"Problems parsing JSON"}""")
            fun string(key: String) = (sent[key] as? JsonPrimitive)?.contentOrNull
            fun int(key: String) = (sent[key] as? JsonPrimitive)?.intOrNull
            val commit = string("commit_id")
            val file = string("path")
            val line = int("line")
            if (string("body").isNullOrBlank() || commit == null || file == null || line == null) return invalid("PullRequestReviewComment", "body", "body, commit_id, path and line are required")
            // الـ commit من فرع الـ Pull Request وليس من الفرع الهدف
            if (git(dir, "merge-base", "--is-ancestor", commit, pull.head).first != 0 || git(dir, "merge-base", "--is-ancestor", commit, pull.base).first == 0) {
                return invalid("PullRequestReviewComment", "commit_id", "commit_id is not part of the pull request")
            }
            val patch = patchOf(git(dir, "diff", "--no-color", "--no-ext-diff", "-U3", "${pull.base}...$commit", "--", file).second)
            val range = runCatching { LineRange(int("start_line") ?: line, line) }.getOrNull()
            if (patch == null || range == null || !Patch.contains(patch, range)) {
                return invalid("PullRequestReviewComment", "pull_request_review_thread.line", "pull_request_review_thread.line must be part of the diff")
            }
            val id = ids.get() + 1
            return created("review", sent, "$web/pull/${pull.number}#discussion_r$id")
        }
        COMMIT_COMMENTS.matchEntire(rest)?.takeIf { method == "POST" }?.let { m ->
            if (!allowed("contents", "read")) return
            val sha = m.groupValues[1]
            val sent = body() ?: return ex.reply(400, """{"message":"Problems parsing JSON"}""")
            val file = (sent["path"] as? JsonPrimitive)?.contentOrNull
            val position = (sent["position"] as? JsonPrimitive)?.intOrNull
            if ((sent["body"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank()) return invalid("CommitComment", "body", "body is required")
            if (git(dir, "cat-file", "-e", "$sha^{commit}").first != 0) return invalid("CommitComment", "commit_id", "No commit found for SHA: $sha")
            if (file != null && position != null) {
                val lines = commitPatch(dir, sha, file)?.split('\n')?.size ?: 0
                // الموضع 1 هو السطر الذي يلي أول @@
                if (position < 1 || position > lines - 1) return invalid("CommitComment", "position", "position is not part of the diff")
            }
            val id = ids.get() + 1
            return created("commit", sent, "$web/commit/$sha#commitcomment-$id")
        }
        COMMIT.matchEntire(rest)?.takeIf { method == "GET" }?.let { m ->
            if (!allowed("contents", "read")) return
            val sha = m.groupValues[1]
            if (git(dir, "cat-file", "-e", "$sha^{commit}").first != 0) return invalid("Commit", "sha", "No commit found for SHA: $sha")
            val names = git(dir, "-c", "core.quotePath=false", "diff-tree", "--no-commit-id", "--name-only", "-r", "--root", sha).second.lines().filter { it.isNotEmpty() }
            return ex.reply(
                200,
                buildJsonObject {
                    put("sha", sha)
                    put("files", buildJsonArray {
                        for (name in names) add(buildJsonObject { put("filename", name); commitPatch(dir, sha, name)?.let { put("patch", it) } })
                    })
                }.toString(),
            )
        }
        when ("$method $rest") {
            "GET pulls" -> {
                if (!allowed("pull_requests", "read")) return
                val head = query(ex)["head"]?.substringAfter(':')
                val list = pulls.filter { it.repo == repo && (head == null || it.head == head) }
                ex.reply(
                    200,
                    JsonArray(list.map { p ->
                        buildJsonObject {
                            put("number", p.number)
                            put("html_url", "$web/pull/${p.number}")
                            put("state", "open")
                            putJsonObject("head") { put("ref", p.head); put("sha", git(dir, "rev-parse", p.head).second.trim()) }
                            putJsonObject("base") { put("ref", p.base) }
                        }
                    }).toString(),
                )
            }
            "POST issues" -> {
                if (repo in issuesDisabled) return ex.reply(410, """{"message":"Issues are disabled for this repo","documentation_url":"https://docs.github.com/v3/issues/"}""")
                if (!allowed("issues", "write")) return
                val sent = body() ?: return ex.reply(400, """{"message":"Problems parsing JSON"}""")
                if ((sent["title"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank()) return invalid("Issue", "title", "title is required")
                val number = created.count { it.kind == "issue" && it.repo == repo } + 1
                created("issue", sent, "$web/issues/$number", number)
            }
            else -> ex.reply(404, NOT_FOUND)
        }
    }

    private fun query(ex: HttpExchange): Map<String, String> = ex.requestURI.rawQuery.orEmpty().split('&').filter { '=' in it }
        .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    /** يشغّل git في مستودع، ويعيد رمز الخروج وما كتبه. */
    private fun git(dir: File, vararg args: String): Pair<Int, String> {
        val pb = ProcessBuilder(listOf("git", "-C", dir.absolutePath) + args)
        pb.environment().keys.filter { it.startsWith("GIT_") }.forEach { pb.environment().remove(it) }
        pb.redirectError(ProcessBuilder.Redirect.DISCARD)
        val process = pb.start()
        val out = process.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        return process.waitFor() to out
    }

    /** ما يلي ترويسة الملف من diff: من أول @@، كما في الحقل patch عند GitHub. null إن لم يكن فيه تغيير نصي. */
    private fun patchOf(diff: String): String? {
        val at = Regex("^@@ ", RegexOption.MULTILINE).find(diff) ?: return null
        return diff.substring(at.range.first).trimEnd('\n')
    }

    private fun commitPatch(dir: File, sha: String, file: String): String? =
        patchOf(git(dir, "diff-tree", "-p", "--no-color", "--no-ext-diff", "--no-commit-id", "--root", "-U3", sha, "--", file).second)

    /** خدمة git الذكية عبر HTTP: يتحقق من الدخول كما يفعل GitHub ثم يسلّم الطلب إلى git http-backend. */
    private fun git(ex: HttpExchange, repo: String, service: String) {
        val root = reposRoot ?: return ex.reply(404, "Repository not found.")
        if (!File(root, "$repo.git").isDirectory) {
            // GitHub يطلب الدخول حتى لمستودع غير موجود، كي لا يكشف وجود المستودعات الخاصة
            return if (basicPassword(ex) == null) ex.askForLogin() else ex.reply(404, "Repository not found.")
        }
        if (repo in privateRepos) {
            val token = basicPassword(ex) ?: return ex.askForLogin()
            if (!users.containsKey(token)) return ex.askForLogin()
            if (repo in denied[token].orEmpty()) return ex.reply(404, "Repository not found.")
        }
        val pb = ProcessBuilder("git", "http-backend")
        pb.environment().apply {
            keys.filter { it.startsWith("GIT_") }.forEach { remove(it) }
            put("GIT_PROJECT_ROOT", root.absolutePath)
            put("GIT_HTTP_EXPORT_ALL", "1")
            put("REQUEST_METHOD", ex.requestMethod)
            put("PATH_INFO", "/$repo.git/$service")
            put("QUERY_STRING", ex.requestURI.rawQuery.orEmpty())
            put("REMOTE_ADDR", "127.0.0.1")
            ex.requestHeaders.getFirst("Content-Type")?.let { put("CONTENT_TYPE", it) }
            ex.requestHeaders.getFirst("Content-Encoding")?.let { put("HTTP_CONTENT_ENCODING", it) }
            ex.requestHeaders.getFirst("Git-Protocol")?.let { put("HTTP_GIT_PROTOCOL", it) }
        }
        pb.redirectError(if (verbose) ProcessBuilder.Redirect.INHERIT else ProcessBuilder.Redirect.DISCARD)
        val process = pb.start()
        val feeder = Thread {
            runCatching { process.outputStream.use { ex.requestBody.copyTo(it) } }
        }.apply { isDaemon = true; start() }
        process.inputStream.use { out ->
            var status = 200
            while (true) {
                val line = out.readLine() ?: break
                if (line.isEmpty()) break
                val name = line.substringBefore(':').trim()
                val value = line.substringAfter(':').trim()
                if (name.equals("Status", ignoreCase = true)) status = value.substringBefore(' ').toInt()
                else ex.responseHeaders.add(name, value)
            }
            ex.sendResponseHeaders(status, 0)
            ex.responseBody.use { out.copyTo(it) }
        }
        feeder.join(5_000)
        process.waitFor()
    }

    private fun basicPassword(ex: HttpExchange): String? {
        val header = ex.requestHeaders.getFirst("Authorization") ?: return null
        if (!header.startsWith("Basic ")) return null
        val decoded = runCatching { String(Base64.getDecoder().decode(header.substring(6).trim())) }.getOrNull() ?: return null
        return decoded.substringAfter(':', "").takeIf { it.isNotEmpty() }
    }

    private fun HttpExchange.askForLogin() {
        responseHeaders.add("WWW-Authenticate", "Basic realm=\"GitHub\"")
        reply(401, "Repository not found or login required.")
    }

    private fun InputStream.readLine(): String? {
        val sb = StringBuilder()
        while (true) {
            val b = read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().removeSuffix("\r")
            sb.append(b.toChar())
        }
    }

    companion object {
        private val GIT_PATH = Regex("""^/([^/]+/[^/]+?)(?:\.git)?/(info/refs|git-upload-pack)$""")
        private val REPO_API = Regex("""^/repos/([^/]+/[^/]+)/(.+)$""")
        private val PULL_COMMENTS = Regex("""^pulls/(\d+)/comments$""")
        private val COMMIT_COMMENTS = Regex("""^commits/([0-9a-f]+)/comments$""")
        private val COMMIT = Regex("""^commits/([0-9a-f]+)$""")
        private const val NOT_FOUND = """{"message":"Not Found","documentation_url":"https://docs.github.com/rest"}"""

        fun gitAvailable(): Boolean = runCatching {
            ProcessBuilder("git", "http-backend").redirectErrorStream(true).start().apply { outputStream.close() }.waitFor()
            true
        }.getOrDefault(false)

        /**
         * تشغيل مستقل: --port 8099 --repos <dir> --user <token>=<login> --private owner/name --deny <token>=owner/name
         *   --pull owner/name=<head>:<base> (Pull Request مفتوح) --without <token>=<permission> --no-issues owner/name
         * الرموز تُعطى عند التشغيل، ولا يُكتب أي رمز في المستودع.
         */
        @JvmStatic
        fun main(args: Array<String>) {
            fun values(flag: String) = args.toList().windowed(2).filter { it[0] == flag }.map { it[1] }
            val fake = FakeGitHub(
                reposRoot = values("--repos").firstOrNull()?.let(::File),
                port = values("--port").firstOrNull()?.toInt() ?: 8099,
                anyAddress = true,
                verbose = true,
            )
            values("--user").forEach { fake.users[it.substringBefore('=')] = User(it.substringAfter('='), "Fake ${it.substringAfter('=')}") }
            fake.privateRepos += values("--private")
            values("--deny").forEach { fake.denied[it.substringBefore('=')] = setOf(it.substringAfter('=')) }
            values("--pull").forEach { v ->
                val repo = v.substringBefore('=')
                val number = fake.pulls.count { it.repo == repo } + 1
                fake.pulls += Pull(repo, number, v.substringAfter('=').substringBefore(':'), v.substringAfter(':'))
            }
            values("--without").forEach { v -> fake.missing.merge(v.substringBefore('='), setOf(v.substringAfter('='))) { a, b -> a + b } }
            fake.issuesDisabled += values("--no-issues")
            println("fake GitHub on port ${fake.port}: api at /api, repositories at /<owner>/<name>.git")
            Thread.currentThread().join()
        }
    }
}

fun HttpExchange.reply(status: Int, body: String, contentType: String = "application/json; charset=utf-8") {
    val bytes = body.toByteArray()
    responseHeaders.add("Content-Type", contentType)
    sendResponseHeaders(status, bytes.size.toLong().let { if (it == 0L) -1 else it })
    if (bytes.isNotEmpty()) responseBody.use { it.write(bytes) }
}
