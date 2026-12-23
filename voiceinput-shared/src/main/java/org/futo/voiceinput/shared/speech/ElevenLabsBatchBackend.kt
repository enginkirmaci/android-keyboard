package org.futo.voiceinput.shared.speech

import android.util.Log
import kotlinx.coroutines.CancellationException
import org.futo.voiceinput.shared.elevenlabs.ElevenLabsBatchClient
import org.futo.voiceinput.shared.elevenlabs.ElevenLabsBatchProtocol
import org.futo.voiceinput.shared.elevenlabs.ElevenLabsBatchResult
import org.futo.voiceinput.shared.types.toWhisperString
import java.nio.FloatBuffer

/**
 * ElevenLabs batch backend: keeps the whole utterance in memory and posts it
 * once to the Scribe batch endpoint when the recording ends.
 *
 * It follows [WhisperBackend]'s buffering so the recording loop and the voice
 * panel do not need to know which engine is active. There are no live
 * partials; the transcript arrives once in [finish].
 */
class ElevenLabsBatchBackend(
    private val apiKey: String,
    private val endpoint: String = ElevenLabsBatchProtocol.DEFAULT_ENDPOINT,
    private val noVerbatim: Boolean = ElevenLabsBatchProtocol.NO_VERBATIM_DEFAULT,
    private val removeHesitations: Boolean = ElevenLabsBatchProtocol.REMOVE_HESITATIONS_DEFAULT,
    private val numbersFormat: String = ElevenLabsBatchProtocol.DEFAULT_NUMBERS_FORMAT,
    private val tagAudioEvents: Boolean = ElevenLabsBatchProtocol.TAG_AUDIO_EVENTS_DEFAULT,
    private val sampleRate: Int = 16000,
    private val initialCapacitySamples: Int = 16000 * 30,
) : SpeechBackend {
    companion object {
        private const val TAG = "ElevenLabsBatchBackend"
        private const val GROWTH_SECONDS = 30
    }

    private var buffer: FloatBuffer = FloatBuffer.allocate(initialCapacitySamples)
    private var writtenSamples = 0

    private var config: BackendConfig? = null

    @Volatile
    private var cancelled = false

    @Volatile
    private var failure: BackendError? = null

    private var client: ElevenLabsBatchClient? = null

    override fun start(config: BackendConfig, callbacks: BackendCallbacks) {
        this.config = config
        cancelled = false
        failure = null
        writtenSamples = 0
        buffer = FloatBuffer.allocate(initialCapacitySamples)

        if (apiKey.isBlank()) {
            failure = BackendError.NoKey
            callbacks.onFailed(BackendError.NoKey)
        }
    }

    override suspend fun awaitReady() {
        // There is no model preload or socket to wait for; the request starts
        // after the recording has ended.
    }

    override fun push(samples: FloatArray): PushResult {
        if (cancelled || samples.isEmpty()) return PushResult.Ok

        if (buffer.remaining() < samples.size) {
            val cfg = config
            if (cfg?.canExpandSpace == true && expand(samples.size, cfg.hardCapMs)) {
                // grown, fall through
            } else {
                return PushResult.CapacityExhausted
            }
        }

        buffer.put(samples)
        writtenSamples += samples.size
        return PushResult.Ok
    }

    override suspend fun finish(): FinishResult {
        if (cancelled) return FinishResult.Text("")
        failure?.let { return FinishResult.Failed(it) }
        if (writtenSamples == 0) return FinishResult.Text("")

        val cfg = config ?: return FinishResult.Failed(BackendError.Unknown)
        val samples = buffer.array().copyOf(writtenSamples)
        val wav = ElevenLabsBatchProtocol.encodeWav(samples, sampleRate)

        // The keyboard's active languages preserve their order: the first is
        // the primary hint, as with the live WebSocket.
        val languageCode = cfg.languages
            .mapNotNull { runCatching { it.toWhisperString() }.getOrNull() }
            .distinct()
            .firstOrNull()
        val keyterms = cfg.glossary
            .filter { it.isNotBlank() }
            .map { it.trim() }
            .take(ElevenLabsBatchProtocol.MAX_KEYTERMS)

        val batchClient = ElevenLabsBatchClient(apiKey, endpoint)
        client = batchClient
        val result = try {
            batchClient.transcribe(
                wav = wav,
                fileName = "take.wav",
                languageCode = languageCode,
                keyterms = keyterms,
                noVerbatim = noVerbatim,
                removeHesitations = removeHesitations,
                numbersFormat = numbersFormat,
                tagAudioEvents = tagAudioEvents,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Log.w(TAG, "batch request failed", error)
            ElevenLabsBatchResult.Failed(BackendError.Unknown)
        } finally {
            if (client === batchClient) client = null
        }

        return when (result) {
            is ElevenLabsBatchResult.Text -> FinishResult.Text(result.text.trim())
            is ElevenLabsBatchResult.Failed -> FinishResult.Failed(result.error)
        }
    }

    override fun cancel() {
        cancelled = true
        client?.cancel()
        client = null
        buffer = FloatBuffer.allocate(initialCapacitySamples)
        writtenSamples = 0
    }

    private fun expand(needed: Int, hardCapMs: Long?): Boolean {
        val growth = sampleRate * GROWTH_SECONDS
        var newCapacity = buffer.capacity() + growth
        while (newCapacity - writtenSamples < needed) newCapacity += growth

        if (hardCapMs != null) {
            val capSamples = (hardCapMs * sampleRate / 1000).toInt()
            if (newCapacity > capSamples) {
                if (capSamples - writtenSamples < needed) return false
                newCapacity = capSamples
            }
        }

        val grown = FloatBuffer.allocate(newCapacity)
        buffer.rewind()
        grown.put(buffer.array(), 0, writtenSamples)
        buffer = grown
        return true
    }
}
