package org.futo.voiceinput.shared.elevenlabs

import org.junit.Assert.assertEquals
import org.junit.Test

class ElevenLabsBatchFillerWordsTest {
    @Test
    fun `removes turkish hesitations between commas`() {
        assertEquals(
            "Şimdi o paneli, paneli kontrol ettiğimizde şöyle bir şey oluyor.",
            ElevenLabsBatchFillerWords.strip(
                "Şimdi o paneli, eee, paneli kontrol ettiğimizde şöyle bir şey oluyor."
            )
        )
        assertEquals(
            "Bir de şuraya bakalım.",
            ElevenLabsBatchFillerWords.strip("Bir de ııı, şuraya bakalım.")
        )
        assertEquals(
            "tamam.",
            ElevenLabsBatchFillerWords.strip("eee, Hmm, tamam.")
        )
    }

    @Test
    fun `keeps real words and cleans punctuation`() {
        assertEquals("o bu şey oldu", ElevenLabsBatchFillerWords.strip("o bu şey oldu"))
        assertEquals("veee dedi", ElevenLabsBatchFillerWords.strip("veee dedi"))
        assertEquals("em tamam", ElevenLabsBatchFillerWords.strip("em tamam"))
        assertEquals("paneli, paneli", ElevenLabsBatchFillerWords.strip("paneli , eee , paneli"))
        assertEquals("merhaba.", ElevenLabsBatchFillerWords.strip("eee, merhaba ."))
        assertEquals("", ElevenLabsBatchFillerWords.strip("   "))
    }
}
