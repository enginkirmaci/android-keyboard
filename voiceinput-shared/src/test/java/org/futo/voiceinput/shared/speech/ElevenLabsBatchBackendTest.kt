package org.futo.voiceinput.shared.speech

import kotlinx.coroutines.runBlocking
import org.futo.voiceinput.shared.testutil.TestHttpServer
import org.futo.voiceinput.shared.types.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevenLabsBatchBackendTest {
    private fun withServer(
        responses: List<Pair<Int, String>>,
        block: (endpoint: String, captured: List<TestHttpServer.Captured>) -> Unit,
    ) {
        TestHttpServer(responses).use { server ->
            block(server.endpoint, server.captured)
        }
    }

    private val config = BackendConfig(
        languages = linkedSetOf(Language.Turkish, Language.English),
        glossary = listOf("Warp", " ", "Scribe"),
        canExpandSpace = true,
        hardCapMs = null,
    )

    private fun hasField(body: String, name: String, value: String): Boolean =
        body.contains(
            "name=\"$name\"\r\nContent-Length: ${value.toByteArray(Charsets.UTF_8).size}\r\n\r\n$value"
        ) || body.contains("name=\"$name\"\r\n\r\n$value")

    private class RecordingCallbacks : BackendCallbacks {
        val failures = mutableListOf<BackendError>()
        val partials = mutableListOf<String>()
        override fun onPartial(text: String) {
            partials += text
        }

        override fun onFailed(error: BackendError) {
            failures += error
        }
    }

    @Test
    fun `accumulates the take and posts one finished wav with the batch defaults`() {
        withServer(listOf(200 to """{"text":"  batch sonucu  "}""")) { endpoint, captured ->
            val backend = ElevenLabsBatchBackend(
                apiKey = "test-key",
                endpoint = endpoint,
                languageCode = "tr",
            )
            val callbacks = RecordingCallbacks()
            backend.start(config, callbacks)

            // Two seconds in two pushes; the recording loop feeds 100 ms chunks.
            val oneSecond = FloatArray(16_000) { i -> if (i % 2 == 0) 0.25f else -0.25f }
            backend.push(oneSecond)
            backend.push(oneSecond)
            assertTrue(callbacks.partials.isEmpty())

            val result = runBlocking { backend.finish() }
            assertTrue(result is FinishResult.Text)
            assertEquals("batch sonucu", (result as FinishResult.Text).text)
            assertTrue(callbacks.failures.isEmpty())

            assertEquals(1, captured.size)
            val body = String(captured[0].body, Charsets.ISO_8859_1)
            assertTrue(body.contains("RIFF"))
            assertTrue(body.contains("WAVE"))
            assertTrue(hasField(body, "model_id", "scribe_v3"))
            assertTrue(hasField(body, "language_code", "tr"))
            assertTrue(hasField(body, "no_verbatim", "true"))
            assertTrue(hasField(body, "numbers_format", "digits"))
            assertTrue(hasField(body, "tag_audio_events", "false"))
            assertTrue(hasField(body, "keyterms", "Warp"))
            assertTrue(hasField(body, "keyterms", "Scribe"))
            assertFalse(hasField(body, "keyterms", " "))
        }
    }

    @Test
    fun `batch uses the configured main language instead of the keyboard languages`() {
        withServer(listOf(200 to """{"text":"merhaba"}""")) { endpoint, captured ->
            val englishConfig = BackendConfig(
                languages = linkedSetOf(Language.English),
                glossary = emptyList(),
                canExpandSpace = true,
                hardCapMs = null,
            )
            val backend = ElevenLabsBatchBackend(
                apiKey = "test-key",
                endpoint = endpoint,
                languageCode = "tr",
            )
            backend.start(englishConfig, RecordingCallbacks())
            backend.push(FloatArray(16_000) { 0.1f })
            runBlocking { backend.finish() }

            val body = String(captured[0].body, Charsets.ISO_8859_1)
            assertTrue(hasField(body, "language_code", "tr"))
            assertFalse(hasField(body, "language_code", "en"))
        }
    }

    @Test
    fun `no recording makes no request and blank key reports no key`() {
        withServer(listOf(200 to """{"text":"unused"}""")) { endpoint, captured ->
            val backend = ElevenLabsBatchBackend(apiKey = "test-key", endpoint = endpoint)
            backend.start(config, RecordingCallbacks())
            val empty = runBlocking { backend.finish() }
            assertEquals("", (empty as FinishResult.Text).text)
            assertTrue(captured.isEmpty())
        }

        withServer(listOf(200 to """{"text":"unused"}""")) { endpoint, captured ->
            val backend = ElevenLabsBatchBackend(apiKey = " ", endpoint = endpoint)
            val callbacks = RecordingCallbacks()
            backend.start(config, callbacks)
            assertEquals(listOf(BackendError.NoKey), callbacks.failures)
            val result = runBlocking { backend.finish() }
            assertTrue(result is FinishResult.Failed)
            assertEquals(BackendError.NoKey, (result as FinishResult.Failed).error)
            assertTrue(captured.isEmpty())
        }
    }

    @Test
    fun `capacity grows for a take longer than the initial thirty seconds`() {
        withServer(listOf(200 to """{"text":"uzun"}""")) { endpoint, _ ->
            val backend = ElevenLabsBatchBackend(
                apiKey = "test-key",
                endpoint = endpoint,
                initialCapacitySamples = 100,
            )
            backend.start(config, RecordingCallbacks())
            val samples = FloatArray(160) { 0.1f }
            // The default can_expand_space is true, so no CapacityExhausted.
            repeat(10) {
                assertEquals(PushResult.Ok, backend.push(samples))
            }
            val result = runBlocking { backend.finish() }
            assertEquals("uzun", (result as FinishResult.Text).text)
        }
    }

    @Test
    fun `hesitation cleanup can be turned off for a batch take`() {
        withServer(listOf(200 to """{"text":"paneli, eee, paneli"}""")) { endpoint, _ ->
            val backend = ElevenLabsBatchBackend(
                apiKey = "test-key",
                endpoint = endpoint,
                removeHesitations = false,
            )
            backend.start(config, RecordingCallbacks())
            backend.push(FloatArray(16_000) { 0.1f })
            val result = runBlocking { backend.finish() }
            assertEquals("paneli, eee, paneli", (result as FinishResult.Text).text)
        }
    }
}
