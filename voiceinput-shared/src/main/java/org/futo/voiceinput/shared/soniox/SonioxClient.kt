package org.futo.voiceinput.shared.soniox

import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.concurrent.TimeUnit

/**
 * Thin wrapper over the Soniox real-time WebSocket.
 *
 * Deliberately free of Android dependencies: it is unit-testable on the JVM and
 * the backend layer is the only thing that knows about lifecycle, VAD and UI.
 *
 * Threading: OkHttp delivers [WebSocketListener] callbacks on its own reader
 * thread. Callers must marshal to their own dispatcher.
 */
class SonioxClient(
    private val apiKey: String,
    private val listener: Listener,
    private val endpoint: String = SONIOX_DEFAULT_ENDPOINT,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    interface Listener {
        /** Socket is open and the start request has been sent. This is NOT proof the key was accepted. */
        fun onConnected()

        /** Progressive text; [finalized] turns true once the `<fin>` marker has been seen. */
        fun onText(text: String, finalized: Boolean)

        /** The server finished the stream (`finished: true`). No more text will arrive. */
        fun onFinished()

        /** Post-open error frame (bad key, quota, malformed request). The server closes after it. */
        fun onError(code: Int, type: String?, message: String?)

        /** Transport failure: DNS, TLS, timeout, connection reset. */
        fun onFailure(error: Throwable)

        fun onClosed(code: Int, reason: String)
    }

    private val accumulator = TokenAccumulator()
    private var webSocket: WebSocket? = null

    @Volatile
    private var closing = false

    private val connected = java.util.concurrent.atomic.AtomicBoolean(false)

    /** True once the server reported `finished`. */
    @Volatile
    var isFinished: Boolean = false
        private set

    fun connect(request: SonioxStartRequest) {
        if (closing) return

        val httpRequest = Request.Builder()
            .url(endpoint)
            // The key goes with the connection; `api_key` inside the start request is deprecated.
            .header("Authorization", "Bearer $apiKey")
            .build()

        val payload = SonioxJson.json.encodeToString(request)

        webSocket = httpClient.newWebSocket(httpRequest, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected.set(true)
                webSocket.send(payload)
                listener.onConnected()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connected.set(false)
                listener.onFailure(t)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connected.set(false)
                listener.onClosed(code, reason)
            }
        })
    }

    fun sendAudio(pcm16le: ByteArray): Boolean {
        if (closing || !connected.get()) return false
        return webSocket?.send(pcm16le.toByteString()) ?: false
    }

    /** Ask the server to finalize everything sent so far; the response carries `<fin>`. */
    fun finalizeStream(): Boolean = sendControl("""{"type":"finalize"}""")

    /** Ends the audio side of the stream. The server still answers with `finished`. */
    fun endAudio(): Boolean {
        if (!connected.get()) return false
        return webSocket?.send("") ?: false
    }

    /** Keeps the stream alive during pauses (idle timeout is 20 s by default). */
    fun ping(id: Long): Boolean = sendControl("""{"type":"ping","id":$id}""")

    private fun sendControl(json: String): Boolean {
        if (closing || !connected.get()) return false
        return webSocket?.send(json) ?: false
    }

    fun close() {
        if (closing) return
        closing = true
        connected.set(false)
        webSocket?.close(NORMAL_CLOSURE, "client closed")
        webSocket = null
    }

    private fun handleMessage(text: String) {
        val response = try {
            SonioxJson.json.decodeFromString(SonioxResponse.serializer(), text)
        } catch (e: Exception) {
            listener.onFailure(e)
            return
        }

        if (response.isError) {
            listener.onError(
                response.errorCode ?: -1,
                response.errorType,
                response.errorMessage
            )
            return
        }

        accumulator.apply(response)
        listener.onText(accumulator.text, accumulator.sawFinalizeMarker)

        if (response.finished) {
            isFinished = true
            listener.onFinished()
        }
    }

    companion object {
        private const val NORMAL_CLOSURE = 1000

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
    }
}
