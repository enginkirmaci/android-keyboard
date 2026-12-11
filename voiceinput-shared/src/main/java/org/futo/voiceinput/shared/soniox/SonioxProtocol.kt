package org.futo.voiceinput.shared.soniox

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wire format for the Soniox real-time WebSocket API.
 * Docs: https://docs.soniox.com/api-reference/stt/websocket-api
 */

const val SONIOX_DEFAULT_ENDPOINT = "wss://stt-rt.soniox.com/transcribe-websocket"
const val SONIOX_DEFAULT_MODEL = "stt-rt-v6"

const val SONIOX_END_MARKER = "<end>"
const val SONIOX_FIN_MARKER = "<fin>"

@Serializable
data class SonioxContext(
    val terms: List<String>? = null,
    val text: String? = null,
)

@Serializable
data class SonioxStartRequest(
    // Required fields carry no default on purpose: with encodeDefaults = false a
    // property equal to its default is omitted from the JSON, and the server needs
    // model + audio_format + sample_rate + num_channels on the wire for raw PCM.
    val model: String,
    @SerialName("audio_format") val audioFormat: String,
    @SerialName("sample_rate") val sampleRate: Int,
    @SerialName("num_channels") val numChannels: Int,
    @SerialName("language_hints") val languageHints: List<String>? = null,
    val context: SonioxContext? = null,
    @SerialName("enable_language_identification") val enableLanguageIdentification: Boolean? = null,
)

@Serializable
data class SonioxToken(
    val text: String = "",
    @SerialName("is_final") val isFinal: Boolean = false,
    val confidence: Double? = null,
    val language: String? = null,
    @SerialName("start_ms") val startMs: Long? = null,
    @SerialName("end_ms") val endMs: Long? = null,
)

@Serializable
data class SonioxResponse(
    val tokens: List<SonioxToken> = emptyList(),
    @SerialName("final_audio_proc_ms") val finalAudioProcMs: Long? = null,
    @SerialName("total_audio_proc_ms") val totalAudioProcMs: Long? = null,
    val finished: Boolean = false,
    @SerialName("error_code") val errorCode: Int? = null,
    @SerialName("error_type") val errorType: String? = null,
    @SerialName("error_message") val errorMessage: String? = null,
) {
    val isError: Boolean get() = errorCode != null || errorType != null
}

object SonioxJson {
    /**
     * `encodeDefaults = false` keeps optional nulls out of the start request, which
     * matters because the server validates some optional fields.
     */
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }
}
