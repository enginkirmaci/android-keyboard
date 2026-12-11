package org.futo.voiceinput.shared.soniox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenAccumulatorTest {
    private fun response(vararg tokens: Pair<String, Boolean>) = SonioxResponse(
        tokens = tokens.map { SonioxToken(text = it.first, isFinal = it.second) }
    )

    @Test
    fun `provisional tokens are replaced, not appended`() {
        val acc = TokenAccumulator()
        acc.apply(response("How" to false, "'re" to false))
        assertEquals("How're", acc.text)

        // The server revises the same provisional tail.
        acc.apply(response("How" to false, " " to false, "are" to false))
        assertEquals("How are", acc.text)
    }

    @Test
    fun `final tokens accumulate and survive provisional revisions`() {
        val acc = TokenAccumulator()
        acc.apply(response("Hello" to true, " wor" to false))
        assertEquals("Hello wor", acc.text)

        acc.apply(response(" world" to true))
        assertEquals("Hello world", acc.text)
        assertEquals("Hello world", acc.finalText)
    }

    @Test
    fun `finalize marker is a signal and never rendered`() {
        val acc = TokenAccumulator()
        acc.apply(response("Merhaba" to true, SONIOX_FIN_MARKER to true))
        assertTrue(acc.sawFinalizeMarker)
        assertEquals("Merhaba", acc.text)
        assertEquals("Merhaba", acc.finalText)
    }

    @Test
    fun `endpoint marker is a signal and never rendered`() {
        val acc = TokenAccumulator()
        acc.apply(response("Bir cümle." to true, SONIOX_END_MARKER to true))
        assertTrue(acc.sawEndpointMarker)
        assertEquals("Bir cümle.", acc.text)
    }

    @Test
    fun `finished frame carries no tokens and must not wipe text`() {
        val acc = TokenAccumulator()
        acc.apply(response("tamam" to true))
        acc.apply(SonioxResponse(tokens = emptyList(), finished = true))
        assertEquals("tamam", acc.text)
    }

    @Test
    fun `error frames do not touch the transcript`() {
        val acc = TokenAccumulator()
        acc.apply(response("kısmi" to true))
        acc.apply(SonioxResponse(errorCode = 401, errorType = "unauthenticated"))
        assertEquals("kısmi", acc.text)
    }

    @Test
    fun `multiple finals in one response are appended in order`() {
        val acc = TokenAccumulator()
        acc.apply(response("a" to true, "b" to true))
        assertEquals("ab", acc.text)
    }

    @Test
    fun `reset clears everything`() {
        val acc = TokenAccumulator()
        acc.apply(response("x" to true, SONIOX_FIN_MARKER to true))
        acc.reset()
        assertEquals("", acc.text)
        assertFalse(acc.sawFinalizeMarker)
    }
}
