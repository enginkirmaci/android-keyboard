package org.futo.voiceinput.shared.elevenlabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevenLabsProtocolTest {
    private fun query(url: String): Map<String, List<String>> =
        url.substringAfter('?')
            .split('&')
            .filter { it.isNotEmpty() }
            .map { it.split('=', limit = 2) }
            .groupBy({ it[0] }, { it.getOrElse(1) { "" } })

    @Test
    fun `defaults carry turn prediction and the panel's silence threshold`() {
        val params = query(ElevenLabsProtocol.buildUrl())

        assertEquals(listOf("scribe_v3_live"), params["model_id"])
        assertEquals(listOf("turn_prediction"), params["commit_strategy"])
        assertEquals(listOf("2.5"), params["vad_silence_threshold_secs"])
        assertEquals(listOf("1"), params["num_channels"])
    }

    @Test
    fun `toggles and keepalive are additive`() {
        val url = ElevenLabsProtocol.buildUrl(
            model = ElevenLabsProtocol.MODEL_SCRIBE_V3_LIVE,
            commitStrategy = ElevenLabsProtocol.COMMIT_TURN_PREDICTION,
            silenceThresholdSecs = 1.5,
            filterBackgroundAudio = true,
            multilangMode = true,
            keepaliveIntervalMs = 5_000,
        )
        val params = query(url)

        assertEquals(listOf("1.5"), params["vad_silence_threshold_secs"])
        assertEquals(listOf("true"), params["filter_background_audio"])
        assertEquals(listOf("true"), params["multilang_mode"])
        assertEquals(listOf("5000"), params["keepalive_interval_ms"])
    }

    @Test
    fun `v2 downgrades turn prediction and drops the options it cannot run`() {
        val params = query(
            ElevenLabsProtocol.buildUrl(
                model = ElevenLabsProtocol.MODEL_SCRIBE_V2_REALTIME,
                commitStrategy = ElevenLabsProtocol.COMMIT_TURN_PREDICTION,
                filterBackgroundAudio = true,
                multilangMode = true,
                keepaliveIntervalMs = 5_000,
            )
        )

        assertEquals(listOf("vad"), params["commit_strategy"])
        assertFalse(params.containsKey("filter_background_audio"))
        assertFalse(params.containsKey("multilang_mode"))
        assertFalse(params.containsKey("keepalive_interval_ms"))
    }

    @Test
    fun `v2 keeps an explicit commit strategy`() {
        val params = query(
            ElevenLabsProtocol.buildUrl(
                model = ElevenLabsProtocol.MODEL_SCRIBE_V2_REALTIME,
                commitStrategy = ElevenLabsProtocol.COMMIT_MANUAL,
            )
        )

        assertEquals(listOf("manual"), params["commit_strategy"])
    }

    @Test
    fun `silence and keepalive are clamped to the documented range`() {
        val low = query(
            ElevenLabsProtocol.buildUrl(
                silenceThresholdSecs = 0.0,
                keepaliveIntervalMs = 10,
            )
        )
        assertEquals(listOf(ElevenLabsProtocol.formatSeconds(0.192)), low["vad_silence_threshold_secs"])
        assertEquals(listOf("500"), low["keepalive_interval_ms"])

        val high = query(ElevenLabsProtocol.buildUrl(silenceThresholdSecs = 9.0))
        assertEquals(listOf("3"), high["vad_silence_threshold_secs"])
    }

    @Test
    fun `seconds format without a trailing tail`() {
        assertEquals("2.5", ElevenLabsProtocol.formatSeconds(2.5))
        assertEquals("3", ElevenLabsProtocol.formatSeconds(3.0))
        assertEquals("0.192", ElevenLabsProtocol.formatSeconds(0.192))
    }

    @Test
    fun `language hints are encoded and bounded`() {
        val params = query(
            ElevenLabsProtocol.buildUrl(
                languageCode = "tr",
                secondaryLanguages = listOf("en", "de", "fr", "es"),
                keyterms = listOf("Engin Omarchy"),
            )
        )

        assertEquals(listOf("tr"), params["language_code"])
        assertEquals(listOf("en", "de", "fr"), params["secondary_languages"])
        assertEquals(listOf("Engin+Omarchy"), params["keyterms"])
    }

    @Test
    fun `language codes are normalized and secondary lists are bounded`() {
        assertEquals("tr", ElevenLabsProtocol.normalizeLanguageCode(" TR "))
        assertEquals(null, ElevenLabsProtocol.normalizeLanguageCode("auto"))
        assertEquals(null, ElevenLabsProtocol.normalizeLanguageCode(""))
        assertEquals(null, ElevenLabsProtocol.normalizeLanguageCode("english"))

        assertEquals(
            listOf("en", "de", "fr"),
            ElevenLabsProtocol.parseSecondaryLanguages("EN, tr, de, en, fr, es", "tr")
        )
        assertEquals(
            emptyList<String>(),
            ElevenLabsProtocol.parseSecondaryLanguages("not-a-code, 123", "tr")
        )
    }

    @Test
    fun `custom endpoint is used verbatim`() {
        val url = ElevenLabsProtocol.buildUrl(endpoint = "wss://example.test/realtime")
        assertTrue(url.startsWith("wss://example.test/realtime?"))
    }
}
