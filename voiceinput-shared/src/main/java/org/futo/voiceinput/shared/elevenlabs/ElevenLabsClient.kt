package org.futo.voiceinput.shared.elevenlabs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import java.util.concurrent.TimeUnit

/**
 * Streaming client for ElevenLabs realtime STT.
 *
 * Every audio message is a JSON text frame carrying base64 PCM; the server answers
 * with `partial_transcript` (revised, replace) and `committed_transcript` (final,
 * append) messages for each segment.
 *
 * No Android dependencies: unit-testable, and the backend owns lifecycle/UI.
 */
class ElevenLabsClient(
    private val apiKey: String,
    private val listener: Listener,
    private val url: String,
    private val sampleRate: Int = 16000,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    interface Listener {
        /** The server accepted the session; audio may flow. */
        fun onSessionStarted()
        fun onPartial(text: String)
        fun onCommitted(text: String)
        fun onError(messageType: String, message: String?)
        fun onFailure(error: Throwable)
        fun onClosed(code: Int, reason: String)
    }

    companion object {
        private const val NORMAL_CLOSURE = 1000
        private val json = Json { ignoreUnknownKeys = true }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
    }

    private var webSocket: WebSocket? = null

    @Volatile
    private var ready = false

    @Volatile
    private var closing = false

    private val accumulator = TranscriptAccumulator()

    val text: String get() = accumulator.text
    val committedText: String get() = accumulator.committedText

    fun connect() {
        if (closing) return

        val request = Request.Builder()
            .url(url)
            .header("xi-api-key", apiKey)
            .build()

        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                // The session starts only after `session_started`; audio sent before is buffered upstream.
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                dispatch(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ready = false
                listener.onFailure(t)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                ready = false
                listener.onClosed(code, reason)
            }
        })
    }

    fun sendAudio(pcm16le: ByteArray, commit: Boolean): Boolean {
        if (closing || !ready) return false

        val payload = buildJsonObject {
            put("message_type", ElevenLabsProtocol.MESSAGE_INPUT_AUDIO_CHUNK)
            put("audio_base_64", pcm16le.toByteString().base64())
            put("commit", commit)
            put("sample_rate", sampleRate)
        }

        return webSocket?.send(payload.toString()) ?: false
    }

    fun close() {
        if (closing) return
        closing = true
        ready = false
        webSocket?.close(NORMAL_CLOSURE, "client closed")
        webSocket = null
    }

    /**
     * Visible for tests: the caller only needs a listener, not a socket.
     *
     * Partial transcripts are per segment, so every callback carries the accumulated
     * transcript instead. A caller that replaces its composing text with the last
     * segment would otherwise drop everything already dictated.
     */
    internal fun dispatch(raw: String) {
        val obj: JsonObject = try {
            json.parseToJsonElement(raw) as JsonObject
        } catch (e: Exception) {
            listener.onFailure(e)
            return
        }

        val type = obj["message_type"]?.jsonPrimitive?.content
        when (type) {
            ElevenLabsProtocol.MESSAGE_SESSION_STARTED -> {
                ready = true
                listener.onSessionStarted()
            }

            ElevenLabsProtocol.MESSAGE_PARTIAL -> {
                val text = obj["text"]?.jsonPrimitive?.content ?: return
                accumulator.onPartial(text)
                listener.onPartial(accumulator.text)
            }

            ElevenLabsProtocol.MESSAGE_COMMITTED,
            ElevenLabsProtocol.MESSAGE_COMMITTED_TIMESTAMPS -> {
                val text = obj["text"]?.jsonPrimitive?.content ?: return
                accumulator.onCommitted(text)
                listener.onCommitted(text)
            }

            ElevenLabsProtocol.MESSAGE_COMMIT_THROTTLED -> {
                // The segment is already being committed; not an error for the caller.
                return
            }

            else -> {
                // Every error family carries `error` alongside a distinct message_type.
                val message = obj["error"]?.jsonPrimitive?.content
                listener.onError(type ?: "unknown", message)
            }
        }
    }
}
