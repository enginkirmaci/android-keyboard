package org.futo.voiceinput.shared.elevenlabs

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Protocol constants and pure helpers for the ElevenLabs Scribe batch endpoint.
 *
 * The desktop Scribe client posts the whole recording to this endpoint once the
 * take ends, with `no_verbatim`, `numbers_format` and `tag_audio_events`. The
 * Android keyboard uses the same endpoint, model fallback and defaults when
 * batch dictation is selected.
 */
object ElevenLabsBatchProtocol {
    const val DEFAULT_ENDPOINT = "https://api.elevenlabs.io/v1/speech-to-text"

    /** Scribe v3 is the batch model; the v2 fallback is used when the account refuses it. */
    const val MODEL_SCRIBE_V3 = "scribe_v3"
    const val MODEL_SCRIBE_V2 = "scribe_v2"

    /** The batch benefits are on by default: filler removal and digit numbers. */
    const val NO_VERBATIM_DEFAULT = true

    /**
     * Also drop standalone elongated hesitations such as "eee" or "ııı" from
     * the returned transcript. On by default, alongside [NO_VERBATIM_DEFAULT].
     */
    const val REMOVE_HESITATIONS_DEFAULT = true

    const val DEFAULT_NUMBERS_FORMAT = "digits"
    const val NUMBERS_FORMAT_DIGITS = "digits"
    const val NUMBERS_FORMAT_WORDS = "words"

    /** Audio-event tags stay off by default so dictation text stays clean. */
    const val TAG_AUDIO_EVENTS_DEFAULT = false

    /** Same live keyterm bound as the WebSocket path; the batch API accepts at least as many. */
    const val MAX_KEYTERMS = ElevenLabsProtocol.MAX_KEYTERMS

    /** Scribe reports a refused model as 404/422, or 400 with a message mentioning the model. */
    fun isModelRefusal(status: Int, body: String): Boolean =
        status == 404 || status == 422 ||
            (status == 400 && body.lowercase().contains("model"))

    /**
     * Encode the mono 16 kHz floats the recording loop produces as a complete
     * 16-bit PCM WAV file (44-byte canonical header + little-endian samples).
     */
    fun encodeWav(samples: FloatArray, sampleRate: Int = 16_000): ByteArray {
        val pcm = encodePcm16Le(samples)
        val dataBytes = pcm.size
        val out = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray(Charsets.US_ASCII))
        out.putInt(36 + dataBytes)
        out.put("WAVE".toByteArray(Charsets.US_ASCII))
        out.put("fmt ".toByteArray(Charsets.US_ASCII))
        out.putInt(16)
        out.putShort(1) // PCM
        out.putShort(1) // mono
        out.putInt(sampleRate)
        out.putInt(sampleRate * 2) // byte rate
        out.putShort(2) // block align
        out.putShort(16) // bits per sample
        out.put("data".toByteArray(Charsets.US_ASCII))
        out.putInt(dataBytes)
        out.put(pcm)
        return out.array()
    }

    /** Convert normalized [-1, 1] floats to signed 16-bit little-endian PCM bytes. */
    fun encodePcm16Le(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val value = (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i * 2] = (value and 0xff).toByte()
            out[i * 2 + 1] = ((value shr 8) and 0xff).toByte()
        }
        return out
    }
}
