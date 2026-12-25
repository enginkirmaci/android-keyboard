package org.futo.voiceinput.shared.elevenlabs

import java.net.URLEncoder
import java.util.Locale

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

    /** The commit strategies the endpoint documents. */
    const val COMMIT_TURN_PREDICTION = "turn_prediction"
    const val COMMIT_VAD = "vad"
    const val COMMIT_MANUAL = "manual"

    /**
     * Turn prediction cuts at the end of a sentence instead of the first pause, and is
     * the model default on the desktop side; the detector stays on as a fallback.
     */
    const val DEFAULT_COMMIT_STRATEGY = COMMIT_TURN_PREDICTION

    /** The endpoint clamps this itself, so only the documented range is sent. */
    const val DEFAULT_SILENCE_THRESHOLD_SECS = 2.5
    const val MIN_SILENCE_THRESHOLD_SECS = 0.192
    const val MAX_SILENCE_THRESHOLD_SECS = 3.0

    /** Keepalive only matters behind a proxy that drops idle sockets. */
    const val MIN_KEEPALIVE_INTERVAL_MS = 500L
    const val MAX_KEEPALIVE_INTERVAL_MS = 10_000L

    const val MESSAGE_INPUT_AUDIO_CHUNK = "input_audio_chunk"
    const val MESSAGE_PARTIAL = "partial_transcript"
    const val MESSAGE_COMMITTED = "committed_transcript"
    /** Sent in place of [MESSAGE_COMMITTED] when the session asked for word timestamps. */
    const val MESSAGE_COMMITTED_TIMESTAMPS = "committed_transcript_with_timestamps"
    const val MESSAGE_SESSION_STARTED = "session_started"
    const val MESSAGE_ERROR = "error"
    const val MESSAGE_AUTH_ERROR = "auth_error"
    const val MESSAGE_QUOTA_EXCEEDED = "quota_exceeded"
    /** Non-fatal: a commit was requested too soon after the previous one. */
    const val MESSAGE_COMMIT_THROTTLED = "commit_throttled"

    /** Docs: up to 50 keyterms per session. */
    const val MAX_KEYTERMS = 50

    /** The endpoint accepts a few secondary hints around the main language. */
    const val MAX_SECONDARY_LANGUAGES = 3

    /**
     * A 2-3 letter language code such as "tr"; blank, "auto" or anything
     * malformed becomes null so the request simply omits the hint.
     */
    fun normalizeLanguageCode(value: String?): String? {
        val code = value?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (code.length !in 2..3) return null
        if (code == "auto") return null
        if (!code.all { it in 'a'..'z' }) return null
        return code
    }

    /** Parse comma-separated secondary language codes, dropping the main language and duplicates. */
    fun parseSecondaryLanguages(value: String?, mainLanguage: String? = null): List<String> {
        val main = normalizeLanguageCode(mainLanguage)
        return value.orEmpty()
            .split(',', ';', ' ', '\t', '\n')
            .mapNotNull { normalizeLanguageCode(it) }
            .filter { it != main }
            .distinct()
            .take(MAX_SECONDARY_LANGUAGES)
    }

    /** Scribe v3 Live is the only model that accepts turn prediction and the newer options. */
    fun isV3Live(model: String): Boolean = model.startsWith(MODEL_SCRIBE_V3_LIVE)

    /**
     * A strategy the model cannot run is downgraded rather than sent and refused:
     * an unknown `commit_strategy` closes the socket with `invalid_request`.
     */
    fun effectiveCommitStrategy(model: String, commitStrategy: String): String =
        if (commitStrategy == COMMIT_TURN_PREDICTION && !isV3Live(model)) COMMIT_VAD else commitStrategy

    fun buildUrl(
        endpoint: String = DEFAULT_ENDPOINT,
        model: String = MODEL_SCRIBE_V3_LIVE,
        languageCode: String? = null,
        secondaryLanguages: List<String> = emptyList(),
        keyterms: List<String> = emptyList(),
        commitStrategy: String = DEFAULT_COMMIT_STRATEGY,
        silenceThresholdSecs: Double = DEFAULT_SILENCE_THRESHOLD_SECS,
        filterBackgroundAudio: Boolean = false,
        multilangMode: Boolean = false,
        keepaliveIntervalMs: Long = 0,
    ): String {
        val params = mutableListOf(
            "model_id=${enc(model)}",
            "audio_format=$AUDIO_FORMAT_PCM_16000",
            "commit_strategy=${enc(effectiveCommitStrategy(model, commitStrategy))}",
            "vad_silence_threshold_secs=${formatSeconds(silenceThresholdSecs)}",
            "num_channels=1",
        )
        languageCode?.let { params += "language_code=${enc(it)}" }
        secondaryLanguages.take(MAX_SECONDARY_LANGUAGES)
            .forEach { params += "secondary_languages=${enc(it)}" }
        keyterms.take(MAX_KEYTERMS).forEach { params += "keyterms=${enc(it)}" }

        // An earlier model rejects these with `invalid_request`, so they are only
        // sent when the session asked for the model that supports them.
        if (isV3Live(model)) {
            if (filterBackgroundAudio) params += "filter_background_audio=true"
            if (multilangMode) params += "multilang_mode=true"
            if (keepaliveIntervalMs > 0) {
                val clamped = keepaliveIntervalMs.coerceIn(MIN_KEEPALIVE_INTERVAL_MS, MAX_KEEPALIVE_INTERVAL_MS)
                params += "keepalive_interval_ms=$clamped"
            }
        }
        return "$endpoint?" + params.joinToString("&")
    }

    /** "2.5" rather than "2.500": the endpoint reads a float, and the query stays readable. */
    internal fun formatSeconds(value: Double): String {
        val clamped = value.coerceIn(MIN_SILENCE_THRESHOLD_SECS, MAX_SILENCE_THRESHOLD_SECS)
        return String.format(Locale.ROOT, "%.3f", clamped).trimEnd('0').trimEnd('.')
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
