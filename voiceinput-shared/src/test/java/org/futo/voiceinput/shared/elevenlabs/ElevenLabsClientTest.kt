package org.futo.voiceinput.shared.elevenlabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevenLabsClientTest {
    private val partials = mutableListOf<String>()
    private val committed = mutableListOf<String>()

    private val client = ElevenLabsClient(
        apiKey = "test-key",
        listener = object : ElevenLabsClient.Listener {
            override fun onSessionStarted() = Unit
            override fun onPartial(text: String) {
                partials += text
            }

            override fun onCommitted(text: String) {
                committed += text
            }

            override fun onError(messageType: String, message: String?) = Unit
            override fun onFailure(error: Throwable) = Unit
            override fun onClosed(code: Int, reason: String) = Unit
        },
        url = "wss://example.test/realtime",
    )

    private fun frame(type: String, text: String) {
        client.dispatch("""{"message_type":"$type","text":"$text"}""")
    }

    @Test
    fun `a partial carries the whole transcript, not just the segment`() {
        frame(ElevenLabsProtocol.MESSAGE_COMMITTED, "Merhaba, ")
        frame(ElevenLabsProtocol.MESSAGE_PARTIAL, "nasıl")

        assertEquals("Merhaba, nasıl", partials.last())
        assertEquals("Merhaba, nasıl", client.text)
    }

    @Test
    fun `a long take keeps every committed segment`() {
        frame(ElevenLabsProtocol.MESSAGE_PARTIAL, "Bir")
        frame(ElevenLabsProtocol.MESSAGE_COMMITTED, "Bir ")
        frame(ElevenLabsProtocol.MESSAGE_PARTIAL, "iki")
        frame(ElevenLabsProtocol.MESSAGE_COMMITTED, "iki ")
        frame(ElevenLabsProtocol.MESSAGE_PARTIAL, "üç")
        frame(ElevenLabsProtocol.MESSAGE_COMMITTED, "üç.")

        assertEquals(listOf("Bir ", "iki ", "üç."), committed)
        assertEquals("Bir iki üç.", client.text)
        assertEquals("Bir iki üç.", client.committedText)
    }

    @Test
    fun `the timestamps variant of a commit is not dropped`() {
        frame(ElevenLabsProtocol.MESSAGE_COMMITTED_TIMESTAMPS, "Bir ")

        assertEquals("Bir ", client.text)
        assertEquals(listOf("Bir "), committed)
    }

    @Test
    fun `commits and partials interleave without losing text`() {
        frame(ElevenLabsProtocol.MESSAGE_COMMITTED, "Uzun ")
        frame(ElevenLabsProtocol.MESSAGE_PARTIAL, "bir")
        frame(ElevenLabsProtocol.MESSAGE_COMMITTED, "bir ")
        frame(ElevenLabsProtocol.MESSAGE_PARTIAL, "cümle")

        assertTrue(client.text.startsWith("Uzun bir "))
        assertEquals("Uzun bir cümle", client.text)
    }
}
