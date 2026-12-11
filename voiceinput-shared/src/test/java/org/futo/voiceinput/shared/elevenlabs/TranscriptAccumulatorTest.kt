package org.futo.voiceinput.shared.elevenlabs

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptAccumulatorTest {
    @Test
    fun `partial replaces the previous partial`() {
        val acc = TranscriptAccumulator()
        acc.onPartial("mer")
        acc.onPartial("merha")
        assertEquals("merha", acc.text)
    }

    @Test
    fun `committed segments accumulate and clear the partial`() {
        val acc = TranscriptAccumulator()
        acc.onPartial("merhaba")
        acc.onCommitted("Merhaba,")
        assertEquals("Merhaba,", acc.text)
        assertEquals("Merhaba,", acc.committedText)

        acc.onPartial("nasıl")
        assertEquals("Merhaba,nasıl", acc.text)

        acc.onCommitted(" nasılsın?")
        assertEquals("Merhaba, nasılsın?", acc.text)
    }

    @Test
    fun `empty committed text does not corrupt the transcript`() {
        val acc = TranscriptAccumulator()
        acc.onCommitted("bir")
        acc.onCommitted("")
        assertEquals("bir", acc.text)
    }

    @Test
    fun `reset clears committed and partial`() {
        val acc = TranscriptAccumulator()
        acc.onCommitted("x")
        acc.onPartial("y")
        acc.reset()
        assertEquals("", acc.text)
    }

    @Test
    fun `url carries the protocol parameters`() {
        val url = ElevenLabsProtocol.buildUrl(
            model = ElevenLabsProtocol.MODEL_SCRIBE_V3_LIVE,
            languageCode = "tr",
            secondaryLanguages = listOf("en"),
            keyterms = listOf("Engin Omarchy"),
        )
        assertEquals(true, url.startsWith(ElevenLabsProtocol.DEFAULT_ENDPOINT + "?"))
        assertEquals(true, url.contains("model_id=scribe_v3_live"))
        assertEquals(true, url.contains("audio_format=pcm_16000"))
        assertEquals(true, url.contains("commit_strategy=turn_prediction"))
        assertEquals(true, url.contains("vad_silence_threshold_secs=2.5"))
        assertEquals(true, url.contains("num_channels=1"))
        // The recognizer options stay off unless the caller asks for them.
        assertEquals(false, url.contains("multilang_mode"))
        assertEquals(false, url.contains("filter_background_audio"))
        assertEquals(false, url.contains("keepalive_interval_ms"))
        assertEquals(true, url.contains("language_code=tr"))
        assertEquals(true, url.contains("secondary_languages=en"))
        // Spaces must be encoded, not left raw, or the query is rejected.
        assertEquals(true, url.contains("keyterms=Engin+Omarchy"))
    }
}
