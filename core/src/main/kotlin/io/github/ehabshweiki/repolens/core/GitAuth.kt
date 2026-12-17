package io.github.ehabshweiki.repolens.core

import org.eclipse.jgit.api.errors.TransportException as ApiTransportException
import org.eclipse.jgit.errors.NoRemoteRepositoryException
import org.eclipse.jgit.errors.TransportException
import org.eclipse.jgit.transport.CredentialItem
import org.eclipse.jgit.transport.CredentialsProvider
import org.eclipse.jgit.transport.URIish
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * رمز الدخول لمستودع خاص، مقيَّداً بخادم واحد: JGit يطلب بيانات الدخول لكل عنوان يتصل به
 * (ومنه عناوين التحويل)، فلا يُعطى الرمز إلا إن كان العنوان على [host] وعبر https.
 */
data class GitCredentials(
    val token: String,
    val host: String = "github.com",
    val username: String = "x-access-token",
    /** للخادم الوهمي في الاختبارات فقط: يسمح بـ http. */
    val allowHttp: Boolean = false,
    /** منفذ الخادم إن لم يكن المنفذ المعتاد (خادم ذاتي)؛ -1: أيّ منفذ على [host]، كما كان. */
    val port: Int = -1,
) {
    fun accepts(uri: URIish): Boolean {
        val scheme = uri.scheme?.lowercase()
        if (!uri.host.equals(host, ignoreCase = true) || !(scheme == "https" || (allowHttp && scheme == "http"))) return false
        if (port <= 0) return true
        val actual = if (uri.port > 0) uri.port else if (scheme == "http") 80 else 443
        return actual == port
    }

    fun provider(): CredentialsProvider = object : CredentialsProvider() {
        override fun isInteractive() = false

        override fun supports(vararg items: CredentialItem) =
            items.all { it is CredentialItem.Username || it is CredentialItem.Password }

        override fun get(uri: URIish, vararg items: CredentialItem): Boolean {
            if (!accepts(uri)) return false
            for (item in items) {
                when (item) {
                    is CredentialItem.Username -> item.value = username
                    is CredentialItem.Password -> item.value = token.toCharArray()
                    else -> return false
                }
            }
            return true
        }
    }

    // الرمز لا يظهر في السجلات ولا في رسائل الأخطاء
    override fun toString() = "GitCredentials(host=$host)"

    companion object {
        /**
         * بيانات الدخول لـ [url] برمز الحساب [account] (P4.43)، أو null إن لم يكن [url] على خادم الحساب نفسه
         * (الخادم والمنفذ، عبر https) أو لا رمز. اسم المستخدم ما يطلبه موقع الحساب.
         */
        fun forAccount(url: String, account: HostAccount, token: String?): GitCredentials? {
            if (token.isNullOrEmpty() || !account.serves(url)) return null
            val port = if (account.port > 0) account.port else if (account.insecure) 80 else 443
            return GitCredentials(token, account.host, account.gitUser, allowHttp = account.insecure, port = port)
        }

        /** بيانات الدخول لعنوان مستودع، أو null إن لم يكن على خادم GitHub المحدَّد أو لا رمز. */
        fun forUrl(url: String, token: String?, endpoints: GitHubEndpoints = GitHubEndpoints()): GitCredentials? {
            if (token.isNullOrEmpty()) return null
            val creds = GitCredentials(token, endpoints.gitHost, allowHttp = endpoints.insecure)
            val uri = runCatching { URIish(url) }.getOrNull() ?: return null
            return creds.takeIf { it.accepts(uri) }
        }
    }
}

enum class GitErrorKind {
    /** الخادم طلب تسجيل الدخول أو رفض بيانات الدخول. */
    AUTH,
    /** المستودع غير موجود (أو مخفي عن هذا الحساب: GitHub لا يفرّق). */
    NOT_FOUND,
    NETWORK,
    OTHER,
}

/** يصنّف فشل استنساخ أو تحديث ليُعرض للمستخدم ما يستطيع فعله، لا نص الاستثناء. */
fun gitErrorKind(error: Throwable): GitErrorKind {
    var found = GitErrorKind.OTHER
    var c: Throwable? = error
    val seen = HashSet<Throwable>()
    while (c != null && seen.add(c)) {
        when (c) {
            is UnknownHostException, is ConnectException, is NoRouteToHostException, is SocketTimeoutException, is SSLException ->
                return GitErrorKind.NETWORK
            is NoRemoteRepositoryException -> found = GitErrorKind.NOT_FOUND
            is TransportException, is ApiTransportException -> if (found == GitErrorKind.OTHER) {
                val m = c.message.orEmpty()
                when {
                    AUTH_WORDS.any { m.contains(it, ignoreCase = true) } -> found = GitErrorKind.AUTH
                    m.contains("not found", ignoreCase = true) || m.contains(" 404 ") -> found = GitErrorKind.NOT_FOUND
                }
            }
        }
        c = c.cause
    }
    return found
}

private val AUTH_WORDS = listOf("not authorized", "authentication is required", "authentication not supported", "not permitted", " 401 ", " 403 ")
