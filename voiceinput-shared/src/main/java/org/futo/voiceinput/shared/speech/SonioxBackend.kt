package org.futo.voiceinput.shared.speech

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.futo.voiceinput.shared.soniox.PcmFormat
import org.futo.voiceinput.shared.soniox.SONIOX_DEFAULT_ENDPOINT
import org.futo.voiceinput.shared.soniox.SONIOX_DEFAULT_MODEL
import org.futo.voiceinput.shared.soniox.SonioxClient
import org.futo.voiceinput.shared.soniox.SonioxContext
import org.futo.voiceinput.shared.soniox.SonioxStartRequest
import org.futo.voiceinput.shared.types.toWhisperString
import java.util.concurrent.atomic.AtomicInteger

/**
 * Streaming backend: pushes PCM to Soniox while the user speaks, then runs the
 * documented shutdown sequence to obtain the final transcript.
 *
 * [finish] is intentionally chatty about order because every step is load-bearing:
 * finalize only after all audio is written, and only close after `finished` arrives.
 */
class SonioxBackend(
    private val apiKey: String,
    private val scope: CoroutineScope,
    private val endpoint: String = SONIOX_DEFAULT_ENDPOINT,
    private val model: String = SONIOX_DEFAULT_MODEL,
    private val sampleRate: Int = 16000,
    private val archiveCapacityMs: Int = 60_000,
) : SpeechBackend {

    companion object {
        private const val TAG = "SonioxBackend"
        private const val CONNECT_TIMEOUT_MS = 6_000L
        private const val FINALIZE_TIMEOUT_MS = 2_000L
        private const val FINISHED_TIMEOUT_MS = 3_000L
        private const val PRE_OPEN_MAX_MS = 3_000
        private const val MAX_KEY_TERMS = 200

        /**
         * ISO 639-1 codes Soniox accepts in `language_hints`. Anything outside this
         * set is dropped: an invalid hint is a 400, and hints bias rather than restrict.
         */
        private val SUPPORTED = setOf(
            "en", "tr", "de", "es", "fr", "it", "pt", "nl", "ru", "uk", "pl", "cs", "sk",
            "sv", "no", "da", "fi", "el", "hu", "ro", "bg", "hr", "sr", "sl", "lt", "lv",
            "et", "ar", "he", "fa", "hi", "bn", "ta", "te", "ur", "vi", "th", "id", "ms",
            "ko", "ja", "zh", "yue", "ca", "gl", "af", "sw", "az", "kk", "uz",
        )
    }

    private val lock = Any()

    private val archive = ShortArray(sampleRate * archiveCapacityMs / 1000)
    private var archiveWritten = 0

    /** Audio that arrived before the socket opened; drained at once, bounded to a few seconds. */
    private val pending = ArrayDeque<ByteArray>()
    private var pendingBytes = 0

    private val droppedFrames = AtomicInteger(0)

    private var client: SonioxClient? = null
    private var connectJob: Job? = null

    private val connected = CompletableDeferred<Unit>()
    private val finalized = CompletableDeferred<Unit>()
    private val finished = CompletableDeferred<Unit>()

    @Volatile
    private var ready = false

    @Volatile
    private var cancelled = false

    @Volatile
    private var lastText = ""

    @Volatile
    private var failure: BackendError? = null

    private var callbacks: BackendCallbacks? = null

    private val listener = object : SonioxClient.Listener {
        override fun onConnected() {
            ready = true
            connected.complete(Unit)
            flushPending()
        }

        override fun onText(text: String, finalized: Boolean) {
            lastText = text
            callbacks?.onPartial(text)
            if (finalized && !this@SonioxBackend.finalized.isCompleted) {
                this@SonioxBackend.finalized.complete(Unit)
            }
        }

        override fun onFinished() {
            if (!finished.isCompleted) finished.complete(Unit)
        }

        override fun onError(code: Int, type: String?, message: String?) {
            failure = when (code) {
                401, 403 -> BackendError.Auth
                402 -> BackendError.Billing
                429, 413 -> BackendError.Limit
                400 -> BackendError.Unknown
                else -> BackendError.Unknown
            }
            Log.w(TAG, "server error $code/$type: $message")
            if (!connected.isCompleted) connected.completeExceptionally(IllegalStateException(type))
        }

        override fun onFailure(error: Throwable) {
            failure = BackendError.Network
            Log.w(TAG, "transport failure", error)
            if (!connected.isCompleted) connected.completeExceptionally(error)
        }

        override fun onClosed(code: Int, reason: String) {
            ready = false
            if (!finished.isCompleted) {
                finished.completeExceptionally(IllegalStateException("closed $code $reason"))
            }
        }
    }

    override fun start(config: BackendConfig, callbacks: BackendCallbacks) {
        if (client != null) return
        this.callbacks = callbacks
        cancelled = false

        if (apiKey.isBlank()) {
            failure = BackendError.NoKey
            callbacks.onFailed(BackendError.NoKey)
            connected.completeExceptionally(IllegalStateException("no key"))
            return
        }

        val request = SonioxStartRequest(
            model = model,
            audioFormat = "pcm_s16le",
            sampleRate = sampleRate,
            numChannels = 1,
            languageHints = languageHints(config),
            context = contextFor(config),
        )

        val created = SonioxClient(apiKey = apiKey, listener = listener, endpoint = endpoint)
        client = created

        connectJob = scope.launch(Dispatchers.IO) { created.connect(request) }
    }

    override suspend fun awaitReady() {
        withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            runCatching { connected.await() }
        }
    }

    override fun push(samples: FloatArray): PushResult {
        if (cancelled || samples.isEmpty()) return PushResult.Ok

        archiveSamples(samples)
        val bytes = PcmFormat.floatToPcm16Le(samples)

        val socket = client
        if (socket == null || !ready) {
            enqueue(bytes)
            return PushResult.Ok
        }

        return if (socket.sendAudio(bytes)) {
            PushResult.Ok
        } else {
            droppedFrames.incrementAndGet()
            PushResult.QueueFull
        }
    }

    override suspend fun finish(): FinishResult {
        val socket = client
        if (socket == null) return FinishResult.Failed(failure ?: BackendError.NoKey)

        // A terminal error already arrived (bad key, no balance, transport down).
        // Running the finalize dance would just make the user watch a spinner.
        failure?.let {
            socket.close()
            client = null
            return FinishResult.Failed(it)
        }

        awaitReady()

        // ~200 ms of silence so a manual stop does not clip the last word (docs).
        socket.sendAudio(PcmFormat.silencePcm16Le(200))
        flushPending()

        socket.finalizeStream()
        withTimeoutOrNull(FINALIZE_TIMEOUT_MS) { runCatching { finalized.await() } }

        socket.endAudio()
        val sawFinished = withTimeoutOrNull(FINISHED_TIMEOUT_MS) {
            runCatching { finished.await() }.isSuccess
        } ?: false

        socket.close()
        client = null

        val text = lastText.trim()

        return when {
            droppedFrames.get() > 0 -> FinishResult.Failed(BackendError.Network)
            failure != null -> FinishResult.Failed(failure!!)
            !sawFinished && text.isEmpty() -> FinishResult.Failed(BackendError.Timeout)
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

    /** ShortArray view of what was actually spoken, for a whisper fallback. */
    fun archivedSamples(): ShortArray = synchronized(lock) {
        archive.copyOf(archiveWritten)
    }

    private fun archiveSamples(samples: FloatArray) {
        synchronized(lock) {
            val room = archive.size - archiveWritten
            val count = minOf(room, samples.size)
            for (i in 0 until count) {
                archive[archiveWritten + i] = (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
            }
            archiveWritten += count
        }
    }

    private fun enqueue(bytes: ByteArray) {
        synchronized(lock) {
            pending.addLast(bytes)
            pendingBytes += bytes.size

            val maxBytes = sampleRate * 2 * PRE_OPEN_MAX_MS / 1000
            while (pendingBytes > maxBytes && pending.isNotEmpty()) {
                val dropped = pending.removeFirst()
                pendingBytes -= dropped.size
                droppedFrames.incrementAndGet()
            }
        }
    }

    private fun flushPending() {
        val socket = client ?: return
        synchronized(lock) {
            while (pending.isNotEmpty()) {
                val bytes = pending.removeFirst()
                pendingBytes -= bytes.size
                if (!socket.sendAudio(bytes)) {
                    droppedFrames.incrementAndGet()
                }
            }
            pendingBytes = 0
        }
    }

    private fun languageHints(config: BackendConfig): List<String>? {
        val codes = config.languages
            .mapNotNull { runCatching { it.toWhisperString() }.getOrNull() }
            .filter { it in SUPPORTED }
            .distinct()
            .take(2)
        return codes.ifEmpty { null }
    }

    private fun contextFor(config: BackendConfig): SonioxContext? {
        val terms = config.glossary
            .asSequence()
            .map { it.trim() }
            .filter { it.length in 1..64 }
            .distinct()
            .take(MAX_KEY_TERMS)
            .toList()
        return if (terms.isEmpty()) null else SonioxContext(terms = terms)
    }
}
