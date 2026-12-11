package org.futo.voiceinput.shared.speech

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceAutoStopTest {
    /** Feeds [count] identical frames and reports whether any of them asked to stop. */
    private fun feed(stop: SilenceAutoStop, count: Int, isSpeech: Boolean): Boolean {
        var stopped = false
        repeat(count) { if (stop.onFrame(isSpeech)) stopped = true }
        return stopped
    }

    @Test
    fun `silence after speech stops the take`() {
        val stop = SilenceAutoStop(silenceMs = 2_500)

        assertFalse(feed(stop, 10, isSpeech = true))
        // 2.5 s is 84 frames of 30 ms: the 83rd is still 2.49 s.
        assertFalse(feed(stop, 83, isSpeech = false))
        assertTrue(stop.onFrame(isSpeech = false))
    }

    @Test
    fun `speech resets the silence counter`() {
        val stop = SilenceAutoStop(silenceMs = 1_000)

        assertFalse(feed(stop, 20, isSpeech = false))
        assertFalse(feed(stop, 5, isSpeech = true))
        assertFalse(feed(stop, 33, isSpeech = false))
        assertTrue(stop.onFrame(isSpeech = false))
    }

    @Test
    fun `a take that never hears speech still ends`() {
        val stop = SilenceAutoStop(silenceMs = 2_500, neverSpokeMs = 6_000)

        assertFalse(feed(stop, 199, isSpeech = false))
        assertTrue(stop.onFrame(isSpeech = false))
    }

    @Test
    fun `a pause shorter than the threshold does not stop the take`() {
        val stop = SilenceAutoStop(silenceMs = 2_500)

        assertFalse(feed(stop, 9, isSpeech = true))
        assertFalse(feed(stop, 40, isSpeech = false))
        assertFalse(feed(stop, 10, isSpeech = true))
        assertTrue(stop.hasHeardSpeech)
    }
}
