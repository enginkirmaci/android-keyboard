package org.futo.voiceinput.shared.elevenlabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ElevenLabsBatchProtocolTest {
    @Test
    fun `wav output is a canonical 16 kHz mono 16-bit file`() {
        val samples = floatArrayOf(0f, 0.5f, -0.5f, 1f, -1f)
        val wav = ElevenLabsBatchProtocol.encodeWav(samples)

        assertEquals(44 + samples.size * 2, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + samples.size * 2, header.getInt(4))
        assertEquals(16, header.getInt(16))
        assertEquals(1, header.getShort(20).toInt())
        assertEquals(1, header.getShort(22).toInt())
        assertEquals(16_000, header.getInt(24))
        assertEquals(16_000 * 2, header.getInt(28))
        assertEquals(2, header.getShort(32).toInt())
        assertEquals(16, header.getShort(34).toInt())
        assertEquals(samples.size * 2, header.getInt(40))
    }

    @Test
    fun `samples become little-endian signed pcm16 with clipping`() {
        val pcm = ElevenLabsBatchProtocol.encodePcm16Le(
            floatArrayOf(0f, 1f, -1f, 2f, -2f, 0.5f)
        )
        val buffer = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals(0, buffer.getShort(0).toInt())
        assertEquals(Short.MAX_VALUE.toInt(), buffer.getShort(2).toInt())
        assertEquals(-Short.MAX_VALUE, buffer.getShort(4).toInt())
        assertEquals(Short.MAX_VALUE.toInt(), buffer.getShort(6).toInt())
        assertEquals(-Short.MAX_VALUE, buffer.getShort(8).toInt())
        assertEquals(16_384, buffer.getShort(10).toInt())
    }

    @Test
    fun `model refusal matches the desktop rule`() {
        assertTrue(ElevenLabsBatchProtocol.isModelRefusal(404, "{}"))
        assertTrue(ElevenLabsBatchProtocol.isModelRefusal(422, "{}"))
        assertTrue(ElevenLabsBatchProtocol.isModelRefusal(400, "model scribe_v3 is not available"))
        assertTrue(ElevenLabsBatchProtocol.isModelRefusal(400, "MODEL refused"))
        assertFalse(ElevenLabsBatchProtocol.isModelRefusal(400, "invalid key"))
        assertFalse(ElevenLabsBatchProtocol.isModelRefusal(401, "model"))
        assertFalse(ElevenLabsBatchProtocol.isModelRefusal(500, "model"))
    }

    @Test
    fun `batch defaults keep filler removal and digits on and audio tags off`() {
        assertTrue(ElevenLabsBatchProtocol.NO_VERBATIM_DEFAULT)
        assertTrue(ElevenLabsBatchProtocol.REMOVE_HESITATIONS_DEFAULT)
        assertEquals("digits", ElevenLabsBatchProtocol.DEFAULT_NUMBERS_FORMAT)
        assertFalse(ElevenLabsBatchProtocol.TAG_AUDIO_EVENTS_DEFAULT)
    }
}
