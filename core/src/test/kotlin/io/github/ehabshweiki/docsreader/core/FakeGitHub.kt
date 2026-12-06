package io.github.ehabshweiki.docsreader.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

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

    class Seen(val method: String, val path: String, val headers: Map<String, String>) {
        val authorization: String? get() = headers["authorization"]
    }

    /** الرموز المقبولة وأصحابها. */
    val users = ConcurrentHashMap<String, User>()

    /** المستودعات الخاصة، بصيغة owner/name. */
    val privateRepos: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** مستودعات لا يصل إليها رمز معيّن (رمز دقيق لم يُمنح هذا المستودع). */
    val denied = ConcurrentHashMap<String, Set<String>>()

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
        requests += Seen(ex.requestMethod, path, headers)
        if (verbose) println("${ex.requestMethod} ${ex.requestURI} auth=${if (headers["authorization"] != null) "yes" else "no"}")

        routes["${ex.requestMethod} $path"]?.let { return it(ex) }
        GIT_PATH.matchEntire(path)?.let { return git(ex, it.groupValues[1], it.groupValues[2]) }
        if (!path.startsWith("/api/")) return ex.reply(404, """{"message":"Not Found"}""")

        val token = headers["authorization"]?.removePrefix("Bearer ")?.trim()
        val user = token?.let { users[it] }
            ?: return ex.reply(401, """{"message":"Bad credentials","documentation_url":"https://docs.github.com/rest"}""")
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

        fun gitAvailable(): Boolean = runCatching {
            ProcessBuilder("git", "http-backend").redirectErrorStream(true).start().apply { outputStream.close() }.waitFor()
            true
        }.getOrDefault(false)

        /**
         * تشغيل مستقل: --port 8099 --repos <dir> --user <token>=<login> --private owner/name --deny <token>=owner/name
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
