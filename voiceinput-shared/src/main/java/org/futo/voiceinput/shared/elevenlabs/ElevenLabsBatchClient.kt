package org.futo.voiceinput.shared.elevenlabs

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.futo.voiceinput.shared.speech.BackendError
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/** The outcome of one Scribe batch request. */
sealed interface ElevenLabsBatchResult {
    /** The transcript and the model that accepted the request. */
    data class Text(val text: String, val model: String) : ElevenLabsBatchResult

    data class Failed(val error: BackendError) : ElevenLabsBatchResult
}

/**
 * Posts one recorded WAV to the ElevenLabs Scribe batch endpoint.
 *
 * The request mirrors the desktop client: a multipart WAV plus `model_id`,
 * optional `language_code`, `keyterms`, `tag_audio_events`, optional
 * `no_verbatim`, and `numbers_format`. A refused `scribe_v3` model is retried
 * once with `scribe_v2`. No Android dependencies, so JVM tests can run it
 * against a local HTTP server.
 */
class ElevenLabsBatchClient(
    private val apiKey: String,
    private val endpoint: String = ElevenLabsBatchProtocol.DEFAULT_ENDPOINT,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(125, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var activeCall: Call? = null

    /**
     * Transcribe [wav] once, retrying with the v2 model when the account
     * refuses v3. Never throws except for cancellation.
     */
    suspend fun transcribe(
        wav: ByteArray,
        fileName: String = "take.wav",
        languageCode: String? = null,
        keyterms: List<String> = emptyList(),
        noVerbatim: Boolean = ElevenLabsBatchProtocol.NO_VERBATIM_DEFAULT,
        removeHesitations: Boolean = ElevenLabsBatchProtocol.REMOVE_HESITATIONS_DEFAULT,
        numbersFormat: String = ElevenLabsBatchProtocol.DEFAULT_NUMBERS_FORMAT,
        tagAudioEvents: Boolean = ElevenLabsBatchProtocol.TAG_AUDIO_EVENTS_DEFAULT,
    ): ElevenLabsBatchResult = withContext(Dispatchers.IO) {
        when (
            val first = attempt(
                model = ElevenLabsBatchProtocol.MODEL_SCRIBE_V3,
                wav = wav,
                fileName = fileName,
                languageCode = languageCode,
                keyterms = keyterms,
                noVerbatim = noVerbatim,
                removeHesitations = removeHesitations,
                numbersFormat = numbersFormat,
                tagAudioEvents = tagAudioEvents,
            )
        ) {
            is Attempt.Done -> first.result
            Attempt.ModelRefused -> when (
                val second = attempt(
                    model = ElevenLabsBatchProtocol.MODEL_SCRIBE_V2,
                    wav = wav,
                    fileName = fileName,
                    languageCode = languageCode,
                    keyterms = keyterms,
                    noVerbatim = noVerbatim,
                    removeHesitations = removeHesitations,
                    numbersFormat = numbersFormat,
                    tagAudioEvents = tagAudioEvents,
                )
            ) {
                is Attempt.Done -> second.result
                // Both models were refused; report a generic failure rather
                // than pretending the request was a network problem.
                Attempt.ModelRefused -> ElevenLabsBatchResult.Failed(BackendError.Unknown)
            }
        }
    }

    /** Cancel an in-flight request (used when the take is closed early). */
    fun cancel() {
        activeCall?.cancel()
    }

    private sealed interface Attempt {
        data class Done(val result: ElevenLabsBatchResult) : Attempt
        data object ModelRefused : Attempt
    }

    private fun attempt(
        model: String,
        wav: ByteArray,
        fileName: String,
        languageCode: String?,
        keyterms: List<String>,
        noVerbatim: Boolean,
        removeHesitations: Boolean,
        numbersFormat: String,
        tagAudioEvents: Boolean,
    ): Attempt {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                fileName,
                wav.toRequestBody("audio/wav".toMediaType()),
            )
            .addFormDataPart("model_id", model)
            .addFormDataPart("tag_audio_events", tagAudioEvents.toString())
            .apply {
                languageCode?.let { addFormDataPart("language_code", it) }
                if (noVerbatim) addFormDataPart("no_verbatim", "true")
                addFormDataPart("numbers_format", numbersFormat)
                keyterms.take(ElevenLabsBatchProtocol.MAX_KEYTERMS).forEach {
                    addFormDataPart("keyterms", it)
                }
            }
            .build()

        val request = Request.Builder()
            .url(endpoint)
            .header("xi-api-key", apiKey)
            .post(body)
            .build()

        val call = httpClient.newCall(request)
        activeCall = call
        try {
            call.execute().use { response ->
                val responseBody = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val text = parseText(responseBody)
                    return if (text == null) {
                        Attempt.Done(
                            ElevenLabsBatchResult.Failed(BackendError.Unknown)
                        )
                    } else {
                        val cleaned = text.trim().let {
                            if (noVerbatim && removeHesitations) {
                                ElevenLabsBatchFillerWords.strip(it)
                            } else {
                                it
                            }
                        }
                        Attempt.Done(
                            ElevenLabsBatchResult.Text(
                                text = cleaned,
                                model = model,
                            )
                        )
                    }
                }
                if (ElevenLabsBatchProtocol.isModelRefusal(response.code, responseBody)) {
                    return Attempt.ModelRefused
                }
                return Attempt.Done(
                    ElevenLabsBatchResult.Failed(mapStatus(response.code))
                )
            }
        } catch (error: InterruptedIOException) {
            if (call.isCanceled()) throw CancellationException("batch request cancelled")
            return Attempt.Done(ElevenLabsBatchResult.Failed(BackendError.Timeout))
        } catch (error: IOException) {
            if (call.isCanceled()) throw CancellationException("batch request cancelled")
            return Attempt.Done(ElevenLabsBatchResult.Failed(BackendError.Network))
        } finally {
            if (activeCall === call) activeCall = null
        }
    }

    private fun parseText(body: String): String? {
        return try {
            val obj = json.parseToJsonElement(body) as? JsonObject ?: return null
            obj["text"]?.jsonPrimitive?.contentOrNull
        } catch (_: Exception) {
            null
        }
    }

    private fun mapStatus(status: Int): BackendError = when (status) {
        401, 403 -> BackendError.Auth
        402 -> BackendError.Billing
        408, 504 -> BackendError.Timeout
        429 -> BackendError.Limit
        else -> BackendError.Unknown
    }
}
