package com.dchernykh.healthyalice.core.net

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.TimeUnit

data class HttpRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** JSON, sent with POST. Without one the request is a GET. */
    val body: String? = null,
)

data class HttpAnswer(
    val status: Int,
    val body: String,
) {
    val isSuccess get() = status in 200..299
}

/** Throws [IOException] when no answer came at all: no network, no such host, or silence. */
fun interface Http {
    fun ask(request: HttpRequest): HttpAnswer
}

/**
 * The platform's own client, which is all a few JSON calls need.
 *
 * A request with headers of its own follows a redirect only within its host: a key travels in them, and would be handed
 * to whatever host the answer names.
 */
class PlatformHttp(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 60_000,
) : Http {
    override fun ask(request: HttpRequest): HttpAnswer {
        val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(readTimeoutMs.toLong())
        return open(request) { connection ->
            val stream = if (connection.responseCode < 400) connection.inputStream else connection.errorStream
            HttpAnswer(connection.responseCode, stream?.use { it.readUpTo(MAX_BODY_BYTES, until) }.orEmpty())
        }
    }

    /** Hands the connection over once it has answered, for a body too large to hold; closes it afterwards. */
    fun <T> open(
        request: HttpRequest,
        read: (HttpURLConnection) -> T,
    ): T = open(request, MOST_REDIRECTS, read)

    private fun <T> open(
        request: HttpRequest,
        redirectsLeft: Int,
        read: (HttpURLConnection) -> T,
    ): T {
        val connection = URL(request.url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = request.headers.isEmpty()
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.setHeaders(request.headers)
            request.body?.let { body ->
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val moved = if (redirectsLeft > 0 && request.body == null) connection.movedWithinHost() else null
            return if (moved == null) read(connection) else open(request.copy(url = moved), redirectsLeft - 1, read)
        } catch (e: SocketTimeoutException) {
            // A slow service. For Java it is an interruption too.
            throw e
        } catch (e: InterruptedIOException) {
            // Android's client takes the interruption back as it throws this, and the owner's "stop" would be lost.
            Thread.currentThread().interrupt()
            throw e
        } finally {
            connection.disconnect()
        }
    }

    private fun HttpURLConnection.movedWithinHost(): String? {
        val location = getHeaderField("Location").takeIf { responseCode in 300..399 } ?: return null
        val moved = URL(url, location)
        return moved.toString().takeIf { moved.protocol == url.protocol && moved.authority == url.authority }
    }

    private fun HttpURLConnection.setHeaders(headers: Map<String, String>) =
        headers.forEach { (name, value) ->
            // The platform's own complaint is a crash that quotes the value, and the value is most often a key.
            if (!value.all { it in ' '..'~' }) throw IOException("$name holds a character that cannot be sent")
            setRequestProperty(name, value)
        }

    // By hand, for InputStream.readNBytes came to Android two versions after the oldest this app runs on.
    private fun InputStream.readUpTo(
        limit: Int,
        until: Long,
    ): String {
        val body = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (body.size() < limit) {
            // A language model under load sends empty lines for minutes, and no single read takes too long then.
            if (System.nanoTime() > until) throw SocketTimeoutException("The answer did not come in time")
            val count = read(buffer, 0, minOf(buffer.size, limit - body.size()))
            if (count < 0) break
            body.write(buffer, 0, count)
        }
        return body.toString(Charsets.UTF_8.name())
    }

    private companion object {
        const val MAX_BODY_BYTES = 1024 * 1024
        const val MOST_REDIRECTS = 5
    }
}
