package io.github.jack4b.shield.engine.web

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Lekki, rygorystyczny koder/dekoder HTTP/1.1 dla lokalnego filtra HTTPS (3.0.0).
 * Obsługuje nagłówki, `Content-Length`, `Transfer-Encoding: chunked`, odpowiedzi 100/101/204/304,
 * metody `HEAD`/`POST` oraz dekompresję `gzip`/`deflate` z twardymi limitami pamięci.
 */
object HttpCodec {
    private const val MAX_LINE_BYTES = 65_536
    private const val MAX_HEADERS = 200
    internal const val MAX_HTML_BODY_BYTES = 6 * 1024 * 1024

    class Head(var first: String, val headers: MutableList<Pair<String, String>>) {
        val method: String get() = first.substringBefore(' ').uppercase()

        var target: String
            get() = first.split(' ').getOrElse(1) { "" }
            set(v) {
                val p = first.split(' ').toMutableList()
                if (p.size > 1) p[1] = v
                first = p.joinToString(" ")
            }

        val status: Int get() = first.split(' ').getOrNull(1)?.toIntOrNull() ?: 0

        fun header(name: String): String? = headers.firstOrNull { it.first.equals(name, true) }?.second

        fun remove(name: String) {
            headers.removeAll { it.first.equals(name, true) }
        }

        fun set(name: String, value: String) {
            remove(name)
            headers += name to value
        }

        fun mapHeader(name: String, transform: (String) -> String) {
            for (i in headers.indices) {
                val (k, v) = headers[i]
                if (k.equals(name, true)) headers[i] = k to transform(v)
            }
        }

        fun bytes(): ByteArray = buildString {
            append(first).append("\r\n")
            headers.forEach { (k, v) -> append(k).append(": ").append(v).append("\r\n") }
            append("\r\n")
        }.toByteArray(Charsets.ISO_8859_1)
    }

    private fun readLine(i: InputStream): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = i.read()
            if (c < 0) return if (b.size() == 0) null else b.toString(Charsets.ISO_8859_1)
            if (c == '\n'.code) return b.toString(Charsets.ISO_8859_1).trimEnd('\r')
            b.write(c)
            if (b.size() > MAX_LINE_BYTES) error("HTTP line exceeds limit")
        }
    }

    fun readHead(i: InputStream): Head? {
        var first = readLine(i) ?: return null
        while (first.isEmpty()) first = readLine(i) ?: return null
        val headers = mutableListOf<Pair<String, String>>()
        while (true) {
            val l = readLine(i) ?: break
            if (l.isEmpty()) break
            val c = l.indexOf(':')
            if (c > 0) headers += l.substring(0, c).trim() to l.substring(c + 1).trim()
            if (headers.size > MAX_HEADERS) error("Too many HTTP headers")
        }
        return Head(first, headers)
    }

    fun readResponseHead(i: InputStream): Head? {
        while (true) {
            val h = readHead(i) ?: return null
            // 100 Continue / 102 / 103 Early Hints — pomijamy i czekamy na właściwą odpowiedź (101 przepuszczamy!).
            if (h.status in 100..199 && h.status != 101) continue
            return h
        }
    }

    fun hasBody(h: Head, isRequest: Boolean, method: String?): Boolean = when {
        isRequest -> h.header("content-length")?.toLongOrNull()?.let { it > 0 } == true ||
            h.header("transfer-encoding")?.contains("chunked", true) == true
        method.equals("HEAD", true) || h.status in 100..199 || h.status == 204 || h.status == 304 -> false
        else -> true
    }

    /** Przekazuje treść komunikatu bez zmian (także `chunked` — bajt w bajt). */
    fun copyBody(i: InputStream, o: OutputStream, h: Head, isRequest: Boolean, method: String? = null) {
        if (!hasBody(h, isRequest, method)) return
        when {
            h.header("transfer-encoding")?.contains("chunked", true) == true -> chunked(i, o, null)
            h.header("content-length") != null -> {
                val len = h.header("content-length")?.trim()?.toLongOrNull() ?: 0L
                if (len > 0) copyN(i, o, len)
            }
            !isRequest -> i.copyTo(o)
        }
    }

    fun closeDelimited(h: Head, method: String?): Boolean =
        hasBody(h, false, method) &&
            h.header("content-length") == null &&
            h.header("transfer-encoding")?.contains("chunked", true) != true

    fun skipBody(i: InputStream, h: Head, isRequest: Boolean) = copyBody(i, NullOutputStream, h, isRequest)

    /** Odczytuje całą treść (rozkodowane `chunked`), maks. 16 MB; null = za duża lub błąd. */
    fun readBody(i: InputStream, h: Head, method: String?): ByteArray? = runCatching {
        val b = ByteArrayOutputStream()
        if (!hasBody(h, false, method)) return@runCatching b.toByteArray()
        when {
            h.header("transfer-encoding")?.contains("chunked", true) == true -> chunked(i, NullOutputStream, b, MAX_HTML_BODY_BYTES)
            h.header("content-length") != null -> {
                val len = h.header("content-length")!!.trim().toLong()
                require(len in 0..MAX_HTML_BODY_BYTES)
                copyN(i, b, len)
            }
            else -> copyLimited(i, b, MAX_HTML_BODY_BYTES)
        }
        require(b.size() <= MAX_HTML_BODY_BYTES)
        b.toByteArray()
    }.getOrNull()

    fun decodeBody(raw: ByteArray, encoding: String?): ByteArray? = runCatching {
        when (encoding?.lowercase()?.trim()) {
            null, "", "identity" -> raw
            "gzip", "x-gzip" -> GZIPInputStream(raw.inputStream()).use { readLimited(it, MAX_HTML_BODY_BYTES) }
            "deflate" -> runCatching { InflaterInputStream(raw.inputStream()).use { readLimited(it, MAX_HTML_BODY_BYTES) } }
                .getOrElse { InflaterInputStream(raw.inputStream(), Inflater(true)).use { readLimited(it, MAX_HTML_BODY_BYTES) } }
            else -> null
        }
    }.getOrNull()

    fun writeSimple(
        o: OutputStream,
        code: Int,
        reason: String,
        body: String,
        type: String = "text/plain; charset=utf-8",
        keepAlive: Boolean = false,
        cache: Boolean = false,
    ) = writeBytes(o, code, reason, body.toByteArray(Charsets.UTF_8), type, keepAlive, cache, null)

    fun writeBytes(
        o: OutputStream,
        code: Int,
        reason: String,
        body: ByteArray,
        type: String = "text/plain; charset=utf-8",
        keepAlive: Boolean = false,
        cache: Boolean = false,
        contentEncoding: String? = null,
    ) {
        val h = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            if (code != 204) {
                append("Content-Type: $type\r\nContent-Length: ${body.size}\r\n")
                if (!contentEncoding.isNullOrBlank()) append("Content-Encoding: $contentEncoding\r\nVary: Accept-Encoding\r\n")
            }
            append(if (cache) "Cache-Control: max-age=3600\r\n" else "Cache-Control: no-store\r\n")
            append(if (keepAlive) "Connection: keep-alive\r\n" else "Connection: close\r\n")
            append("\r\n")
        }
        o.write(h.toByteArray(Charsets.ISO_8859_1))
        if (code != 204 && body.isNotEmpty()) o.write(body)
        o.flush()
    }

    private fun readLimited(i: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        copyLimited(i, out, maxBytes)
        return out.toByteArray()
    }

    private fun copyLimited(i: InputStream, o: OutputStream, maxBytes: Int) {
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val r = i.read(buf)
            if (r < 0) break
            total += r
            require(total <= maxBytes) { "Body exceeds $maxBytes bytes" }
            o.write(buf, 0, r)
        }
    }

    private fun copyN(i: InputStream, o: OutputStream, n: Long) {
        var left = n
        val buf = ByteArray(32 * 1024)
        while (left > 0) {
            val r = i.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r < 0) break
            o.write(buf, 0, r)
            left -= r
        }
    }

    private fun chunked(i: InputStream, raw: OutputStream, decoded: ByteArrayOutputStream?, maxDecoded: Int = Int.MAX_VALUE) {
        while (true) {
            val line = readLine(i) ?: return
            raw.write((line + "\r\n").toByteArray(Charsets.ISO_8859_1))
            val size = line.substringBefore(';').trim().toLongOrNull(16) ?: return
            if (size == 0L) {
                while (true) {
                    val t = readLine(i) ?: return
                    raw.write((t + "\r\n").toByteArray(Charsets.ISO_8859_1))
                    if (t.isEmpty()) return
                }
            }
            if (decoded != null) {
                require(decoded.size() + size <= maxDecoded) { "Chunked body exceeds limit" }
                copyN(i, TeeOut(raw, decoded), size)
            } else {
                copyN(i, raw, size)
            }
            val crlf = readLine(i) ?: return
            raw.write((crlf + "\r\n").toByteArray(Charsets.ISO_8859_1))
        }
    }

    private object NullOutputStream : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    private class TeeOut(val a: OutputStream, val b: OutputStream) : OutputStream() {
        override fun write(x: Int) { a.write(x); b.write(x) }
        override fun write(x: ByteArray, off: Int, len: Int) { a.write(x, off, len); b.write(x, off, len) }
    }
}
