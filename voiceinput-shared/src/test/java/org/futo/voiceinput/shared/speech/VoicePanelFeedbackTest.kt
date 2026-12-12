package org.futo.voiceinput.shared.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePanelFeedbackTest {
    private val listening = VoicePanelPhase.Listening(startedAtMs = 0)
    private val error = VoicePanelPhase.Error("failed")

    /** Runs [event] through the state machine from [from] and maps the transition. */
    private fun feedback(from: VoicePanelPhase, event: VoicePanelEvent): VoicePanelFeedback? {
        val after = VoicePanelState(from).on(event).state.phase
        return voicePanelFeedback(from, event, after)
    }

    @Test
    fun `recording starting from Loading is listening started, with no panel sound`() {
        assertEquals(
            VoicePanelFeedback(VoicePanelCue.ListeningStarted, sound = null),
            feedback(VoicePanelPhase.Loading, VoicePanelEvent.RecordingStarted(5))
        )
    }

    @Test
    fun `recording starting again while listening gives nothing`() {
        assertNull(feedback(listening, VoicePanelEvent.RecordingStarted(9)))
    }

    @Test
    fun `text landing is stopped, with the stopped sound`() {
        val expected = VoicePanelFeedback(VoicePanelCue.Stopped, VoicePanelSound.Stopped)
        assertEquals(expected, feedback(VoicePanelPhase.Processing, VoicePanelEvent.Finished("hello there")))
        assertEquals(expected, feedback(listening, VoicePanelEvent.Finished("hello")))
    }

    @Test
    fun `a dictation that typed no words feels like nothing typed and plays the cancel sound`() {
        assertEquals(
            VoicePanelFeedback(VoicePanelCue.NothingTyped, VoicePanelSound.Cancel),
            feedback(VoicePanelPhase.Processing, VoicePanelEvent.Finished("  "))
        )
    }

    @Test
    fun `cancel and failure feel like nothing typed, the session plays their sound`() {
        val expected = VoicePanelFeedback(VoicePanelCue.NothingTyped, sound = null)
        assertEquals(expected, feedback(listening, VoicePanelEvent.Cancelled))
        assertEquals(expected, feedback(VoicePanelPhase.Loading, VoicePanelEvent.Failed("no model")))
        assertEquals(expected, feedback(VoicePanelPhase.Processing, VoicePanelEvent.Failed("network")))
    }

    @Test
    fun `events after the dictation ended give nothing`() {
        assertNull(feedback(VoicePanelPhase.Review(2), VoicePanelEvent.Finished("late")))
        assertNull(feedback(VoicePanelPhase.Ready, VoicePanelEvent.Cancelled))
        // A second report of the same failure
        assertNull(feedback(error, VoicePanelEvent.Failed("failed")))
    }

    @Test
    fun `send and undo outside a dictation give their own feedback`() {
        assertEquals(
            VoicePanelFeedback(VoicePanelCue.Sent, VoicePanelSound.Sent),
            feedback(VoicePanelPhase.Review(3), VoicePanelEvent.Sent)
        )
        assertEquals(
            VoicePanelFeedback(VoicePanelCue.Undone, VoicePanelSound.Undone),
            feedback(VoicePanelPhase.Ready, VoicePanelEvent.Undone)
        )
    }

    @Test
    fun `send and undo during a dictation are ignored and give nothing`() {
        assertNull(feedback(listening, VoicePanelEvent.Sent))
        assertNull(feedback(VoicePanelPhase.Processing, VoicePanelEvent.Undone))
    }

    @Test
    fun `mic taps and processing give nothing`() {
        assertNull(feedback(VoicePanelPhase.Ready, VoicePanelEvent.MicTapped))
        assertNull(feedback(listening, VoicePanelEvent.MicTapped))
        assertNull(feedback(listening, VoicePanelEvent.Processing))
    }

    @Test
    fun `patterns start with an off delay and alternate off and on`() {
        VoicePanelCue.entries.forEach { cue ->
            val pattern = VoicePanelVibration.pattern(cue)
            assertEquals(0L, pattern[0])
            assertEquals("$cue ends on a pulse", 0, pattern.size % 2)
            assertTrue("$cue has no negative timing", pattern.all { it >= 0 })
        }
    }

    @Test
    fun `each cue vibrates differently`() {
        val patterns = VoicePanelCue.entries.map { VoicePanelVibration.pattern(it).toList() }
        assertEquals(patterns.size, patterns.toSet().size)
    }

    @Test
    fun `pulses are long enough and gaps wide enough to feel apart`() {
        VoicePanelCue.entries.forEach { cue ->
            val pattern = VoicePanelVibration.pattern(cue)
            pattern.forEachIndexed { i, ms ->
                when {
                    i == 0 -> {}
                    i % 2 == 1 -> assertTrue("$cue pulse $ms ms", ms >= 40)
                    else -> assertTrue("$cue gap $ms ms", ms >= 100)
                }
            }
        }
    }

    @Test
    fun `the cues are one short, two short, one long, short-long, and two long`() {
        fun pulses(cue: VoicePanelCue) = VoicePanelVibration.pattern(cue)
            .filterIndexed { i, _ -> i % 2 == 1 }
        val shortMax = 100L
        val longMin = 200L

        assertEquals(1, pulses(VoicePanelCue.ListeningStarted).size)
        assertTrue(pulses(VoicePanelCue.ListeningStarted).all { it <= shortMax })

        assertEquals(2, pulses(VoicePanelCue.Stopped).size)
        assertTrue(pulses(VoicePanelCue.Stopped).all { it <= shortMax })

        assertEquals(1, pulses(VoicePanelCue.Undone).size)
        assertTrue(pulses(VoicePanelCue.Undone).all { it >= longMin })

        val sent = pulses(VoicePanelCue.Sent)
        assertEquals(2, sent.size)
        assertTrue(sent[0] <= shortMax && sent[1] >= longMin)

        // Two pulses like Stopped, but long ones, so nothing typed never feels like text landing
        val nothing = pulses(VoicePanelCue.NothingTyped)
        assertEquals(2, nothing.size)
        assertTrue(nothing.all { it >= longMin })
    }
}
