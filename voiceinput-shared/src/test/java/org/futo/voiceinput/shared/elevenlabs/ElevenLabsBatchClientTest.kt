package org.futo.voiceinput.shared.elevenlabs

import kotlinx.coroutines.runBlocking
import org.futo.voiceinput.shared.speech.BackendError
import org.futo.voiceinput.shared.testutil.TestHttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevenLabsBatchClientTest {
    private fun withServer(
        responses: List<Pair<Int, String>>,
        block: (endpoint: String, captured: List<TestHttpServer.Captured>) -> Unit,
    ) {
        TestHttpServer(responses).use { server ->
            block(server.endpoint, server.captured)
        }
    }

    private fun bodyText(body: ByteArray): String = String(body, Charsets.ISO_8859_1)

    private fun hasField(body: String, name: String, value: String): Boolean =
        body.contains(
            "name=\"$name\"\r\nContent-Length: ${value.toByteArray(Charsets.UTF_8).size}\r\n\r\n$value"
        ) || body.contains("name=\"$name\"\r\n\r\n$value")

    @Test
    fun `posts the whole wav and the batch options exactly like the desktop`() {
        withServer(listOf(200 to """{"text":"  merhaba dünya  "}""")) { endpoint, captured ->
            val client = ElevenLabsBatchClient("test-key", endpoint)
            val result = runBlocking {
                client.transcribe(
                    wav = byteArrayOf(1, 2, 3, 4),
                    fileName = "take.wav",
                    languageCode = "tr",
                    keyterms = listOf("Warp", "Scribe"),
                    noVerbatim = true,
                    numbersFormat = "digits",
                    tagAudioEvents = false,
                )
            }

            assertTrue(result is ElevenLabsBatchResult.Text)
            result as ElevenLabsBatchResult.Text
            assertEquals("merhaba dünya", result.text)
            assertEquals(ElevenLabsBatchProtocol.MODEL_SCRIBE_V3, result.model)

            assertEquals(1, captured.size)
            val request = captured[0]
            assertEquals("POST", request.method)
            assertEquals("/v1/speech-to-text", request.path)
            assertEquals("test-key", request.headers["xi-api-key"])
            val body = bodyText(request.body)
            assertTrue(hasField(body, "model_id", "scribe_v3"))
            assertTrue(hasField(body, "language_code", "tr"))
            assertTrue(hasField(body, "no_verbatim", "true"))
            assertTrue(hasField(body, "numbers_format", "digits"))
            assertTrue(hasField(body, "tag_audio_events", "false"))
            assertTrue(hasField(body, "keyterms", "Warp"))
            assertTrue(hasField(body, "keyterms", "Scribe"))
            assertTrue(body.contains("name=\"file\"; filename=\"take.wav\""))
            assertTrue(body.contains("Content-Type: audio/wav"))
        }
    }

    @Test
    fun `batch controls omit no_verbatim when off and can tag audio events`() {
        withServer(listOf(200 to """{"text":"tamam"}""")) { endpoint, captured ->
            val client = ElevenLabsBatchClient("test-key", endpoint)
            val result = runBlocking {
                client.transcribe(
                    wav = byteArrayOf(1, 2),
                    languageCode = null,
                    keyterms = emptyList(),
                    noVerbatim = false,
                    numbersFormat = "words",
                    tagAudioEvents = true,
                )
            }

            assertTrue(result is ElevenLabsBatchResult.Text)
            val body = bodyText(captured[0].body)
            assertFalse(body.contains("name=\"no_verbatim\""))
            assertFalse(body.contains("name=\"language_code\""))
            assertTrue(hasField(body, "numbers_format", "words"))
            assertTrue(hasField(body, "tag_audio_events", "true"))
        }
    }

    @Test
    fun `a refused v3 model is retried once with v2`() {
        withServer(
            listOf(
                404 to """{"detail":"model not found"}""",
                200 to """{"text":"ikinci deneme"}""",
            )
        ) { endpoint, captured ->
            val client = ElevenLabsBatchClient("test-key", endpoint)
            val result = runBlocking {
                client.transcribe(wav = byteArrayOf(1, 2, 3))
            }

            assertTrue(result is ElevenLabsBatchResult.Text)
            result as ElevenLabsBatchResult.Text
            assertEquals("ikinci deneme", result.text)
            assertEquals(ElevenLabsBatchProtocol.MODEL_SCRIBE_V2, result.model)
            assertEquals(2, captured.size)
            assertTrue(hasField(bodyText(captured[0].body), "model_id", "scribe_v3"))
            assertTrue(hasField(bodyText(captured[1].body), "model_id", "scribe_v2"))
        }
    }

    @Test
    fun `both models refused and auth failures map to backend errors`() {
        withServer(
            listOf(
                404 to """{"detail":"model not found"}""",
                422 to """{"detail":"model refused"}""",
            )
        ) { endpoint, _ ->
            val client = ElevenLabsBatchClient("test-key", endpoint)
            val result = runBlocking { client.transcribe(wav = byteArrayOf(1)) }
            assertTrue(result is ElevenLabsBatchResult.Failed)
            assertEquals(BackendError.Unknown, (result as ElevenLabsBatchResult.Failed).error)
        }

        withServer(listOf(401 to """{"detail":"invalid api key"}""")) { endpoint, _ ->
            val client = ElevenLabsBatchClient("bad-key", endpoint)
            val result = runBlocking { client.transcribe(wav = byteArrayOf(1)) }
            assertTrue(result is ElevenLabsBatchResult.Failed)
            assertEquals(BackendError.Auth, (result as ElevenLabsBatchResult.Failed).error)
        }
    }

    @Test
    fun `a malformed success body is a failure not empty speech`() {
        withServer(listOf(200 to """{"unexpected":true}""")) { endpoint, _ ->
            val client = ElevenLabsBatchClient("test-key", endpoint)
            val result = runBlocking { client.transcribe(wav = byteArrayOf(1)) }
            assertTrue(result is ElevenLabsBatchResult.Failed)
            assertEquals(BackendError.Unknown, (result as ElevenLabsBatchResult.Failed).error)
        }
    }

    @Test
    fun `no_verbatim cleans leftover hesitations and off keeps the raw text`() {
        val raw = """{"text":"paneli, eee, paneli"}"""
        withServer(listOf(200 to raw)) { endpoint, _ ->
            val client = ElevenLabsBatchClient("test-key", endpoint)
            val result = runBlocking {
                client.transcribe(wav = byteArrayOf(1), noVerbatim = true)
            }
            assertEquals(
                "paneli, paneli",
                (result as ElevenLabsBatchResult.Text).text
            )
        }
        withServer(listOf(200 to raw)) { endpoint, _ ->
            val client = ElevenLabsBatchClient("test-key", endpoint)
            val result = runBlocking {
                client.transcribe(wav = byteArrayOf(1), noVerbatim = false)
            }
            assertEquals(
                "paneli, eee, paneli",
                (result as ElevenLabsBatchResult.Text).text
            )
        }
    }

    @Test
    fun `turning off hesitation cleanup keeps the elongated sounds`() {
        val raw = """{"text":"paneli, eee, paneli"}"""
        withServer(listOf(200 to raw)) { endpoint, captured ->
            val client = ElevenLabsBatchClient("test-key", endpoint)
            val result = runBlocking {
                client.transcribe(
                    wav = byteArrayOf(1),
                    noVerbatim = true,
                    removeHesitations = false,
                )
            }
            assertEquals(
                "paneli, eee, paneli",
                (result as ElevenLabsBatchResult.Text).text
            )
            assertTrue(hasField(bodyText(captured[0].body), "no_verbatim", "true"))
        }
    }
}
