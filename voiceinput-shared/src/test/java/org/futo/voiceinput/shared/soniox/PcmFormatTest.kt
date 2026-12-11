package org.futo.voiceinput.shared.soniox

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PcmFormatTest {
    @Test
    fun `float samples become little endian pcm16`() {
        val pcm = PcmFormat.floatToPcm16Le(floatArrayOf(0f, 1f, -1f))
        assertEquals(6, pcm.size)
        assertArrayEquals(byteArrayOf(0, 0), pcm.copyOfRange(0, 2))
        // +1.0 maps to 32767 and -1.0 to -32767: the pipeline scales by Short.MAX_VALUE,
        // the same constant the recorder uses when it converts mic samples to floats.
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0x7F), pcm.copyOfRange(2, 4))
        assertArrayEquals(byteArrayOf(0x01, 0x80.toByte()), pcm.copyOfRange(4, 6))
    }

    @Test
    fun `clipping is clamped instead of wrapping`() {
        val pcm = PcmFormat.floatToPcm16Le(floatArrayOf(2f))
        assertEquals(0xFF.toByte(), pcm[0])
        assertEquals(0x7F.toByte(), pcm[1])
    }

    @Test
    fun `silence length matches duration`() {
        assertEquals(16000 * 200 / 1000 * 2, PcmFormat.silencePcm16Le(200).size)
    }
}
