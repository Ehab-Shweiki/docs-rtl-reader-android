package io.github.ehabshweiki.repolens.desktop

import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.HexFormat

/**
 * نسخة واحدة من التطبيق (P4.51): ملف يُفتح بالنقر المزدوج (ارتباط .md في ويندوز) والتطبيق يعمل يُرسل إلى
 * النافذة المفتوحة بدل تشغيل ثانٍ (يتعارض Chromium الثاني مع الأول في مجلد ذاكرته). تستمع النسخة الأولى على
 * منفذ في الجهاز نفسه (127.0.0.1) وتكتب رقمه ورمزاً عشوائياً في ملف في مجلد البيانات؛ والثانية تقرأهما
 * وترسل المسارات سطراً سطراً بعد الرمز، ثم تخرج. رسالة بلا الرمز الصحيح تُهمل.
 */
object SingleInstance {
    private const val FILE = "instance"
    private const val TIMEOUT_MS = 2_000

    private fun file(base: File) = File(base, FILE)

    /**
     * يرسل [paths] (مطلقة) إلى نسخة تعمل، وطلب إظهار نافذتها. true إن استلمتها، فتخرج هذه النسخة.
     */
    fun forward(base: File, paths: List<String>): Boolean {
        val (port, token) = read(base) ?: return false
        return runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), TIMEOUT_MS)
                s.soTimeout = TIMEOUT_MS
                val w = s.getOutputStream().bufferedWriter(Charsets.UTF_8)
                w.write(token)
                w.write("\n")
                paths.forEach { w.write(it.replace('\n', ' ')); w.write("\n") }
                w.flush()
                s.shutdownOutput()
                // الأولى تجيب «ok» بعد أن تقرأ الرسالة كلها
                s.getInputStream().bufferedReader(Charsets.UTF_8).readLine() == "ok"
            }
        }.getOrDefault(false)
    }

    /**
     * يستمع لرسائل النسخ التالية في خيط خلفي ما دام التطبيق يعمل، ويستدعي [onOpen] بالمسارات (قد تكون فارغة:
     * إظهار النافذة وحده). يعيد ما يوقف الاستماع، أو null إن تعذّر.
     */
    fun listen(base: File, onOpen: (List<String>) -> Unit): AutoCloseable? {
        val server = runCatching { ServerSocket(0, 8, InetAddress.getLoopbackAddress()) }.getOrNull() ?: return null
        val token = HexFormat.of().formatHex(ByteArray(16).also(SecureRandom()::nextBytes))
        runCatching {
            base.mkdirs()
            file(base).writeText("${server.localPort} $token", Charsets.UTF_8)
        }.onFailure {
            server.close()
            return null
        }
        val thread = Thread({
            while (!server.isClosed) {
                val s = runCatching { server.accept() }.getOrNull() ?: continue
                runCatching {
                    s.use {
                        it.soTimeout = TIMEOUT_MS
                        // لا readLines: تُغلق المجرى، وإغلاقه يُغلق الاتصال قبل الردّ
                        val reader = it.getInputStream().bufferedReader(Charsets.UTF_8)
                        val lines = generateSequence { reader.readLine() }.toList()
                        if (lines.firstOrNull() != token) return@use
                        it.getOutputStream().write("ok\n".toByteArray())
                        onOpen(lines.drop(1).filter { p -> p.isNotBlank() })
                    }
                }
            }
        }, "single-instance")
        thread.isDaemon = true
        thread.start()
        return AutoCloseable {
            runCatching { server.close() }
            // ملف لنسخة أخرى بدأت بعدنا لا يُحذف
            runCatching { if (file(base).readText().startsWith("${server.localPort} ")) file(base).delete() }
        }
    }

    private fun read(base: File): Pair<Int, String>? {
        val parts = runCatching { file(base).readText(Charsets.UTF_8).trim().split(' ') }.getOrNull() ?: return null
        val port = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val token = parts.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return null
        return port to token
    }
}
