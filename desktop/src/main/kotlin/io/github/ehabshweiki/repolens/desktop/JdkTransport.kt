package io.github.ehabshweiki.repolens.desktop

import io.github.ehabshweiki.repolens.core.HttpRequest
import io.github.ehabshweiki.repolens.core.HttpResponse
import io.github.ehabshweiki.repolens.core.HttpTransport
import java.io.IOException
import java.net.ProxySelector
import java.net.URI
import java.net.http.HttpClient
import java.time.Duration
import java.util.Locale

/**
 * نقل فوق java.net.http لما لا يعرفه HttpURLConnection في JVM: PATCH، لتعديل gist الملاحظات (P4.52). يُوضع
 * في [io.github.ehabshweiki.repolens.core.UrlConnectionTransport.fallback] عند التشغيل. لا يتبع التحويلات،
 * كالنقل الأصلي: العميل يقرّر.
 */
class JdkTransport : HttpTransport {
    private val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(15))
        .proxy(ProxySelector.getDefault())
        .build()

    override fun execute(request: HttpRequest): HttpResponse {
        val b = java.net.http.HttpRequest.newBuilder(URI(request.url)).timeout(Duration.ofSeconds(30))
        request.headers.forEach { (k, v) -> if (k.lowercase(Locale.ROOT) !in RESTRICTED) b.header(k, v) }
        val body = request.body?.let { java.net.http.HttpRequest.BodyPublishers.ofString(it) } ?: java.net.http.HttpRequest.BodyPublishers.noBody()
        b.method(request.method, body)
        val res = try {
            client.send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString())
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("interrupted", e)
        }
        val headers = res.headers().map().map { (k, v) -> k.lowercase(Locale.ROOT) to v.joinToString(", ") }.toMap()
        return HttpResponse(res.statusCode(), headers, res.body().orEmpty())
    }

    private companion object {
        /** ترويسات يضعها java.net.http بنفسه ويرفض أن تُكتب. */
        val RESTRICTED = setOf("connection", "content-length", "expect", "host", "upgrade")
    }
}
