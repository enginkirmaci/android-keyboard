package org.futo.voiceinput.shared.soniox

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SonioxProtocolTest {
    private fun startRequest() = SonioxStartRequest(
        model = SONIOX_DEFAULT_MODEL,
        audioFormat = "pcm_s16le",
        sampleRate = 16000,
        numChannels = 1,
        languageHints = listOf("tr", "en"),
        context = SonioxContext(terms = listOf("Engin", "Omarchy")),
    )

    @Test
    fun `start request keeps every required field`() {
        val json = SonioxJson.json.encodeToString(startRequest())
        assertTrue(json.contains("\"model\":\"stt-rt-v6\""))
        assertTrue(json.contains("\"audio_format\":\"pcm_s16le\""))
        assertTrue(json.contains("\"sample_rate\":16000"))
        assertTrue(json.contains("\"num_channels\":1"))
        assertTrue(json.contains("\"language_hints\":[\"tr\",\"en\"]"))
        assertTrue(json.contains("\"terms\":[\"Engin\",\"Omarchy\"]"))
    }

    @Test
    fun `optional nulls stay out of the request`() {
        val json = SonioxJson.json.encodeToString(
            SonioxStartRequest(model = "stt-rt-v6", audioFormat = "pcm_s16le", sampleRate = 16000, numChannels = 1)
        )
        assertFalse(json.contains("language_hints"))
        assertFalse(json.contains("context"))
        assertFalse(json.contains("enable_language_identification"))
    }

    @Test
    fun `finished response parses`() {
        val response = SonioxJson.json.decodeFromString(
            SonioxResponse.serializer(),
            """{"tokens":[],"final_audio_proc_ms":1560,"total_audio_proc_ms":1680,"finished":true}"""
        )
        assertTrue(response.finished)
        assertTrue(response.tokens.isEmpty())
        assertEquals(1560L, response.finalAudioProcMs)
    }

    @Test
    fun `error frame parses`() {
        val response = SonioxJson.json.decodeFromString(
            SonioxResponse.serializer(),
            """{"error_code":401,"error_type":"unauthenticated","error_message":"Invalid API key"}"""
        )
        assertTrue(response.isError)
        assertEquals(401, response.errorCode)
    }

    @Test
    fun `unknown fields do not break parsing`() {
        val response = SonioxJson.json.decodeFromString(
            SonioxResponse.serializer(),
            """{"tokens":[{"text":"hi","is_final":true,"language":"en","future_field":42}]}"""
        )
        assertEquals("hi", response.tokens.first().text)
    }
}
