package org.futo.voiceinput.shared.speech

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.futo.voiceinput.shared.elevenlabs.ElevenLabsClient
import org.futo.voiceinput.shared.elevenlabs.ElevenLabsProtocol
import org.futo.voiceinput.shared.soniox.PcmFormat
import org.futo.voiceinput.shared.types.toWhisperString
import java.util.concurrent.atomic.AtomicInteger

/**
 * ElevenLabs realtime backend.
 *
 * Simpler than a finalize-based protocol: the last chunk carries `commit = true`,
 * and the server answers with a `committed_transcript` for the final segment.
 * Text is committed segments plus whatever the current partial says.
 */
class ElevenLabsBackend(
    private val apiKey: String,
    private val scope: CoroutineScope,
    private val model: String = ElevenLabsProtocol.MODEL_SCRIBE_V3_LIVE,
    private val endpoint: String = ElevenLabsProtocol.DEFAULT_ENDPOINT,
    private val sampleRate: Int = 16000,
    private val commitStrategy: String = ElevenLabsProtocol.DEFAULT_COMMIT_STRATEGY,
    private val silenceThresholdSecs: Double = ElevenLabsProtocol.DEFAULT_SILENCE_THRESHOLD_SECS,
    private val filterBackgroundAudio: Boolean = false,
    private val multilangMode: Boolean = false,
    private val keepaliveIntervalMs: Long = 0,
) : SpeechBackend {
    companion object {
        private const val TAG = "ElevenLabsBackend"
        private const val CONNECT_TIMEOUT_MS = 8_000L
        private const val COMMIT_TIMEOUT_MS = 4_000L
    }

    private val lock = Any()
    private val pending = ArrayDeque<ByteArray>()
    private var pendingBytes = 0
    private val droppedFrames = AtomicInteger(0)

    private var client: ElevenLabsClient? = null
    private var connectJob: Job? = null

    private val started = CompletableDeferred<Unit>()
    private val committed = CompletableDeferred<Unit>()

    @Volatile
    private var ready = false

    @Volatile
    private var cancelled = false

    @Volatile
    private var failure: BackendError? = null

    private var callbacks: BackendCallbacks? = null
    private var languageCode: String? = null
    private val sentBytes = AtomicInteger(0)

    private val listener = object : ElevenLabsClient.Listener {
        override fun onSessionStarted() {
            ready = true
            started.complete(Unit)
            flushPending()
        }

        override fun onPartial(text: String) {
            callbacks?.onPartial(text)
        }

        override fun onCommitted(text: String) {
            callbacks?.onPartial(client?.text ?: text)
            if (!committed.isCompleted) committed.complete(Unit)
        }

        override fun onError(messageType: String, message: String?) {
            failure = when (messageType) {
                ElevenLabsProtocol.MESSAGE_AUTH_ERROR -> BackendError.Auth
                ElevenLabsProtocol.MESSAGE_QUOTA_EXCEEDED -> BackendError.Billing
                else -> BackendError.Unknown
            }
            Log.w(TAG, "server error $messageType: $message")
            if (!started.isCompleted) started.completeExceptionally(IllegalStateException(messageType))
        }

        override fun onFailure(error: Throwable) {
            failure = BackendError.Network
            Log.w(TAG, "transport failure", error)
            if (!started.isCompleted) started.completeExceptionally(error)
        }

        override fun onClosed(code: Int, reason: String) {
            ready = false
            if (!committed.isCompleted) committed.completeExceptionally(IllegalStateException("closed $code $reason"))
        }
    }

    override fun start(config: BackendConfig, callbacks: BackendCallbacks) {
        if (client != null) return
        this.callbacks = callbacks
        cancelled = false

        if (apiKey.isBlank()) {
            failure = BackendError.NoKey
            callbacks.onFailed(BackendError.NoKey)
            started.completeExceptionally(IllegalStateException("no key"))
            return
        }

        // The keyboard's active languages arrive as a set that preserves their order,
        // so the first one is the primary language and the rest are hints.
        val codes = config.languages
            .mapNotNull { runCatching { it.toWhisperString() }.getOrNull() }
            .distinct()

        // One primary language plus optional secondary hints; the API takes a single
        // language_code, everything else goes to secondary_languages.
        languageCode = codes.firstOrNull()

        val url = ElevenLabsProtocol.buildUrl(
            endpoint = endpoint,
            model = model,
            languageCode = languageCode,
            secondaryLanguages = codes.drop(1),
            keyterms = config.glossary.filter { it.isNotBlank() }.map { it.trim() },
            commitStrategy = commitStrategy,
            silenceThresholdSecs = silenceThresholdSecs,
            filterBackgroundAudio = filterBackgroundAudio,
            multilangMode = multilangMode,
            keepaliveIntervalMs = keepaliveIntervalMs,
        )

        val created = ElevenLabsClient(
            apiKey = apiKey,
            listener = listener,
            url = url,
            sampleRate = sampleRate,
        )
        client = created

        connectJob = scope.launch(Dispatchers.IO) { created.connect() }
    }

    override suspend fun awaitReady() {
        withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            runCatching { started.await() }
        }
    }

    override fun push(samples: FloatArray): PushResult {
        if (cancelled || samples.isEmpty()) return PushResult.Ok

        val bytes = PcmFormat.floatToPcm16Le(samples, samples.size)

        val socket = client
        if (socket == null || !ready) {
            enqueue(bytes)
            return PushResult.Ok
        }

        return if (socket.sendAudio(bytes, commit = false)) {
            sentBytes.addAndGet(bytes.size)
            PushResult.Ok
        } else {
            droppedFrames.incrementAndGet()
            PushResult.QueueFull
        }
    }

    override suspend fun finish(): FinishResult {
        val socket = client
        if (socket == null) return FinishResult.Failed(failure ?: BackendError.NoKey)

        failure?.let {
            socket.close()
            client = null
            return FinishResult.Failed(it)
        }

        awaitReady()
        flushPending()

        // Committing with no audio is rejected by the server (`commit_throttled`).
        if (sentBytes.get() == 0) {
            socket.close()
            client = null
            return FinishResult.Text("")
        }

        // Empty chunk with commit = true: this closes the last segment and makes the
        // server emit the final committed transcript for it.
        socket.sendAudio(ByteArray(0), commit = true)

        val sawCommit = withTimeoutOrNull(COMMIT_TIMEOUT_MS) {
            runCatching { committed.await() }.isSuccess
        } ?: false

        val text = socket.text.trim()
        socket.close()
        client = null

        return when {
            droppedFrames.get() > 0 -> FinishResult.Failed(BackendError.Network)
            failure != null -> FinishResult.Failed(failure!!)
            !sawCommit && text.isEmpty() -> FinishResult.Failed(BackendError.Timeout)
            else -> FinishResult.Text(text)
        }
    }

    override fun cancel() {
        cancelled = true
        connectJob?.cancel()
        connectJob = null
        client?.close()
        client = null
        ready = false
        synchronized(lock) {
            pending.clear()
            pendingBytes = 0
        }
    }

    private fun enqueue(bytes: ByteArray) {
        synchronized(lock) {
            pending.addLast(bytes)
            pendingBytes += bytes.size
        }
    }

    private fun flushPending() {
        val socket = client ?: return
        synchronized(lock) {
            while (pending.isNotEmpty()) {
                val bytes = pending.removeFirst()
                pendingBytes -= bytes.size
                if (socket.sendAudio(bytes, commit = false)) {
                    sentBytes.addAndGet(bytes.size)
                } else {
                    droppedFrames.incrementAndGet()
                }
            }
            pendingBytes = 0
        }
    }
}
