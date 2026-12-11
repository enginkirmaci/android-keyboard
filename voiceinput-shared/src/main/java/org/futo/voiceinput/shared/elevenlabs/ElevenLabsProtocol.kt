package org.futo.voiceinput.shared.elevenlabs

import java.net.URLEncoder

/**
 * Protocol constants for the ElevenLabs realtime speech-to-text WebSocket.
 * Source: https://elevenlabs.io/docs/api-reference/speech-to-text/v-1-speech-to-text-realtime
 */
object ElevenLabsProtocol {
    const val DEFAULT_ENDPOINT = "wss://api.elevenlabs.io/v1/speech-to-text/realtime"

    /** Newest realtime model; `scribe_v2_realtime` is still served and is the server default. */
    const val MODEL_SCRIBE_V3_LIVE = "scribe_v3_live"
    const val MODEL_SCRIBE_V2_REALTIME = "scribe_v2_realtime"

    /** 16-bit little-endian PCM at 16 kHz, exactly what AudioRecord gives us. */
    const val AUDIO_FORMAT_PCM_16000 = "pcm_16000"

    const val MESSAGE_INPUT_AUDIO_CHUNK = "input_audio_chunk"
    const val MESSAGE_PARTIAL = "partial_transcript"
    const val MESSAGE_COMMITTED = "committed_transcript"
    const val MESSAGE_SESSION_STARTED = "session_started"
    const val MESSAGE_ERROR = "error"
    const val MESSAGE_AUTH_ERROR = "auth_error"
    const val MESSAGE_QUOTA_EXCEEDED = "quota_exceeded"
    /** Non-fatal: a commit was requested too soon after the previous one. */
    const val MESSAGE_COMMIT_THROTTLED = "commit_throttled"

    /** Docs: up to 50 keyterms per session. */
    const val MAX_KEYTERMS = 50

    fun buildUrl(
        endpoint: String = DEFAULT_ENDPOINT,
        model: String = MODEL_SCRIBE_V3_LIVE,
        languageCode: String? = null,
        secondaryLanguages: List<String> = emptyList(),
        keyterms: List<String> = emptyList(),
    ): String {
        val params = mutableListOf("model_id=${enc(model)}", "audio_format=$AUDIO_FORMAT_PCM_16000")
        params += "commit_strategy=manual"
        params += "num_channels=1"
        languageCode?.let { params += "language_code=${enc(it)}" }
        secondaryLanguages.take(3).forEach { params += "secondary_languages=${enc(it)}" }
        keyterms.take(MAX_KEYTERMS).forEach { params += "keyterms=${enc(it)}" }
        return "$endpoint?" + params.joinToString("&")
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}

/**
 * Committed segments are final and never revised, so they accumulate.
 * A partial transcript is the in-progress revision of the *current* segment only,
 * so it replaces the previous partial instead of appending to it.
 */
class TranscriptAccumulator {
    private val committed = StringBuilder()

    @Volatile
    private var partial: String = ""

    val committedText: String get() = committed.toString()

    val text: String get() = committed.toString() + partial

    fun onPartial(text: String) {
        partial = text
    }

    fun onCommitted(text: String) {
        if (text.isNotEmpty()) committed.append(text)
        partial = ""
    }

    fun reset() {
        committed.setLength(0)
        partial = ""
    }
}
