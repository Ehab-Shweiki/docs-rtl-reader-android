package io.github.ehabshweiki.docsreader.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * بدائل لدوال Java 9+ تستدعيها JGit ولا توجد في Android قبل الإصدار 13.
 * يعيد البناء توجيه استدعاءات JGit إليها (buildSrc/JavaApiCompat.kt)؛ لا تُغيّر أسماءها أو تواقيعها.
 */
object JavaCompat {
    @JvmStatic
    fun readAllBytes(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        transferTo(input, out)
        return out.toByteArray()
    }

    @JvmStatic
    fun readNBytes(input: InputStream, len: Int): ByteArray {
        require(len >= 0) { "len < 0" }
        val out = ByteArrayOutputStream(minOf(len, 8192))
        val buf = ByteArray(minOf(len, 8192).coerceAtLeast(1))
        var remaining = len
        while (remaining > 0) {
            val r = input.read(buf, 0, minOf(buf.size, remaining))
            if (r < 0) break
            out.write(buf, 0, r)
            remaining -= r
        }
        return out.toByteArray()
    }

    @JvmStatic
    fun readNBytes(input: InputStream, b: ByteArray, off: Int, len: Int): Int {
        if (off < 0 || len < 0 || len > b.size - off) throw IndexOutOfBoundsException()
        var n = 0
        while (n < len) {
            val r = input.read(b, off + n, len - n)
            if (r < 0) break
            n += r
        }
        return n
    }

    @JvmStatic
    fun transferTo(input: InputStream, out: OutputStream): Long {
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val r = input.read(buf)
            if (r < 0) return total
            out.write(buf, 0, r)
            total += r
        }
    }

    @JvmStatic
    fun nullInputStream(): InputStream = object : InputStream() {
        override fun read(): Int = -1
    }

    @JvmStatic
    fun nullOutputStream(): OutputStream = object : OutputStream() {
        override fun write(b: Int) = Unit
    }

    @JvmStatic
    fun equals(a: ByteArray, aFrom: Int, aTo: Int, b: ByteArray, bFrom: Int, bTo: Int): Boolean {
        if (aTo - aFrom != bTo - bFrom) return false
        for (i in 0 until aTo - aFrom) if (a[aFrom + i] != b[bFrom + i]) return false
        return true
    }
}
