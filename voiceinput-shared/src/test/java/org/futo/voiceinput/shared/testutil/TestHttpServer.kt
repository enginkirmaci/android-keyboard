package org.futo.voiceinput.shared.testutil

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * A tiny loopback HTTP/1.1 server for JVM unit tests. The Android unit-test
 * classpath has no `com.sun.net.httpserver` and the module does not depend on
 * MockWebServer, so the tests carry this minimal server instead.
 */
class TestHttpServer(
    private val responses: List<Pair<Int, String>>,
) : AutoCloseable {
    data class Captured(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val serverThread: Thread

    val captured = CopyOnWriteArrayList<Captured>()
    val port: Int = socket.localPort
    val endpoint: String get() = "http://127.0.0.1:$port/v1/speech-to-text"

    init {
        serverThread = thread(name = "test-http-server", isDaemon = true) {
            try {
                while (!socket.isClosed) {
                    val client = socket.accept()
                    client.use { handle(it) }
                }
            } catch (_: Exception) {
                // Closing the server socket ends the accept loop.
            }
        }
    }

    private fun handle(client: Socket) {
        val input = client.getInputStream()
        val headerBytes = ByteArrayOutputStream()
        var matched = 0
        while (matched < 4) {
            val next = input.read()
            if (next == -1) return
            headerBytes.write(next)
            matched = when {
                next == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                next == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                else -> 0
            }
        }
        val headerText = headerBytes.toString(Charsets.ISO_8859_1.name())
        val lines = headerText.split("\r\n")
        val requestLine = lines.firstOrNull().orEmpty().split(" ")
        val method = requestLine.getOrNull(0).orEmpty()
        val path = requestLine.getOrNull(1).orEmpty()
        val headers = lines.drop(1)
            .filter { it.contains(':') }
            .associate {
                val (name, value) = it.split(":", limit = 2)
                name.trim().lowercase() to value.trim()
            }
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(contentLength)
        var read = 0
        while (read < contentLength) {
            val count = input.read(body, read, contentLength - read)
            if (count == -1) break
            read += count
        }
        captured += Captured(method, path, headers, body)

        val index = (captured.size - 1).coerceAtMost(responses.lastIndex)
        val (status, response) = responses[index]
        val payload = response.toByteArray()
        val head = "HTTP/1.1 $status ${reason(status)}\r\n" +
            "Content-Type: application/json\r\n" +
            "Content-Length: ${payload.size}\r\n" +
            "Connection: close\r\n\r\n"
        val output = client.getOutputStream()
        output.write(head.toByteArray(Charsets.US_ASCII))
        output.write(payload)
        output.flush()
    }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        402 -> "Payment Required"
        404 -> "Not Found"
        422 -> "Unprocessable Entity"
        429 -> "Too Many Requests"
        else -> "Error"
    }

    override fun close() {
        socket.close()
        serverThread.join(1_000)
    }
}
