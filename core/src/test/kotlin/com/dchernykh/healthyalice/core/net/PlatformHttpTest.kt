package com.dchernykh.healthyalice.core.net

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformHttpTest {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply { start() }
    private val address = "http://${server.address.hostString}:${server.address.port}"
    private val http = PlatformHttp(connectTimeoutMs = 2_000, readTimeoutMs = 300)

    private fun on(
        path: String,
        answer: (HttpExchange) -> Unit,
    ) = server.createContext(path) { exchange -> exchange.use(answer) }

    private fun HttpExchange.send(
        status: Int,
        body: String,
    ) {
        sendResponseHeaders(
            status,
            body
                .toByteArray()
                .size
                .toLong()
                .takeIf { it > 0 } ?: -1,
        )
        if (body.isNotEmpty()) responseBody.write(body.toByteArray())
    }

    @AfterTest
    fun stop() = server.stop(0)

    @Test
    fun aBodyIsPostedAsJsonWithItsHeaders() {
        on("/echo") {
            val body = it.requestBody.readBytes().decodeToString()
            val headers = it.requestHeaders
            it.send(200, "${it.requestMethod} ${headers.getFirst("Content-Type")} ${headers.getFirst("X-Key")} $body")
        }

        val answer = http.ask(HttpRequest("$address/echo", mapOf("X-Key" to "k"), "{\"a\":\"\u044f\"}"))

        assertEquals(HttpAnswer(200, "POST application/json k {\"a\":\"\u044f\"}"), answer)
    }

    @Test
    fun aKeyThatCannotBeSentIsNotQuotedInTheError() {
        on("/echo") { it.send(200, "") }

        for (key in listOf("k\u0435y", "ke\ny")) {
            val error = assertFailsWith<IOException> { http.ask(HttpRequest("$address/echo", mapOf("X-Key" to key))) }
            assertEquals("X-Key holds a character that cannot be sent", error.message)
        }
    }

    @Test
    fun whatTheServiceSaysAboutARefusalIsKept() {
        on("/refused") { it.send(401, "wrong key") }
        on("/silent") { it.send(500, "") }

        assertEquals(HttpAnswer(401, "wrong key"), http.ask(HttpRequest("$address/refused")))
        assertEquals(HttpAnswer(500, ""), http.ask(HttpRequest("$address/silent")))
    }

    @Test
    fun aKeyGoesAlongWithARedirectWithinItsHostAndNoFurther() {
        val keys = CopyOnWriteArrayList<String?>()
        // The same server under another name.
        val otherHost = "http://localhost:${server.address.port}"
        val withKey = mapOf("Authorization" to "Bearer k")

        fun move(
            path: String,
            to: String,
        ) = on(path) {
            it.responseHeaders.add("Location", to)
            it.send(301, "")
        }
        on("/here") {
            keys += it.requestHeaders.getFirst("Authorization")
            it.send(200, "")
        }
        move("/renamed", "$address/here")
        move("/shortened", "/here")
        move("/away", "$otherHost/here")
        move("/round", "$address/round")

        fun status(
            path: String,
            headers: Map<String, String> = withKey,
            body: String? = null,
        ) = http.ask(HttpRequest("$address$path", headers, body)).status

        assertEquals(200, status("/renamed"))
        assertEquals(200, status("/shortened"))
        assertEquals(listOf<String?>("Bearer k", "Bearer k"), keys)

        assertEquals(301, status("/away"))
        assertEquals(301, status("/renamed", body = "{}"), "what is posted is not posted twice")
        assertEquals(301, status("/round"), "it does not go in a circle for ever")
        assertEquals(2, keys.size)

        assertEquals(200, status("/away", headers = emptyMap()), "with nothing to lose it goes anywhere")
        assertEquals(null, keys.last())
    }

    @Test
    fun anEndlessAnswerIsCutOffInsteadOfFillingTheMemory() {
        on("/long") {
            it.sendResponseHeaders(200, 0)
            val piece = ByteArray(64 * 1024) { 'a'.code.toByte() }
            // The client hangs up in the middle, which is what this test is about.
            runCatching { repeat(64) { _ -> it.responseBody.write(piece) } }
        }

        assertEquals(1024 * 1024, http.ask(HttpRequest("$address/long")).body.length)
    }

    @Test
    fun aRequestCutOffByStopLeavesTheStopToBeSeen() {
        on("/song") { it.send(200, "") }
        on("/slow") { Thread.sleep(900) }

        // What Android's client does on a thread that is interrupted: it throws this, and takes the interruption back.
        assertFailsWith<InterruptedIOException> {
            http.open(HttpRequest("$address/song")) { throw InterruptedIOException("thread interrupted") }
        }
        assertTrue(Thread.interrupted())

        assertFailsWith<SocketTimeoutException> { http.ask(HttpRequest("$address/slow")) }
        assertFalse(Thread.interrupted(), "a slow service is not an owner who said stop")
    }

    @Test
    fun aServiceThatOnlySaysItIsStillBusyIsNotWaitedForForEver() {
        fun busy(
            path: String,
            lines: Int,
        ) = on(path) {
            it.sendResponseHeaders(200, 0)
            // The client hangs up in the middle, which is what this test is about.
            runCatching {
                repeat(lines) { _ ->
                    it.responseBody.write("\n".toByteArray())
                    it.responseBody.flush()
                    Thread.sleep(20)
                }
                it.responseBody.write("{}".toByteArray())
            }
        }
        busy("/busy", lines = 100)
        busy("/soon", lines = 3)

        assertFailsWith<SocketTimeoutException> { http.ask(HttpRequest("$address/busy")) }
        // With all the time in the world, for a busy computer is slow to send even these three.
        assertEquals("\n\n\n{}", PlatformHttp().ask(HttpRequest("$address/soon")).body)
    }

    @Test
    fun silenceAndAClosedDoorAreBothNoAnswer() {
        on("/slow") { Thread.sleep(900) }

        assertFailsWith<IOException> { http.ask(HttpRequest("$address/slow")) }
        server.stop(0)
        assertFailsWith<IOException> { http.ask(HttpRequest("$address/slow")) }
    }
}
