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
    fun `mic taps give nothing`() {
        assertNull(feedback(VoicePanelPhase.Ready, VoicePanelEvent.MicTapped))
        // The finish tap itself: the cue comes when recording has actually stopped
        assertNull(feedback(listening, VoicePanelEvent.MicTapped))
    }

    @Test
    fun `recording stopping while listening is recording stopped, with its own sound`() {
        // The finish tap and the silence auto-stop both end in the recognizer's Processing
        assertEquals(
            VoicePanelFeedback(VoicePanelCue.RecordingStopped, VoicePanelSound.RecordingStopped),
            feedback(listening, VoicePanelEvent.Processing)
        )
    }

    @Test
    fun `processing outside listening gives nothing`() {
        assertNull(feedback(VoicePanelPhase.Processing, VoicePanelEvent.Processing))
        assertNull(feedback(VoicePanelPhase.Loading, VoicePanelEvent.Processing))
        assertNull(feedback(VoicePanelPhase.Ready, VoicePanelEvent.Processing))
        assertNull(feedback(VoicePanelPhase.Review(2), VoicePanelEvent.Processing))
        assertNull(feedback(error, VoicePanelEvent.Processing))
    }

    @Test
    fun `each panel sound belongs to one cue`() {
        val cases = listOf(
            feedback(listening, VoicePanelEvent.Processing),
            feedback(VoicePanelPhase.Processing, VoicePanelEvent.Finished("hello")),
            feedback(VoicePanelPhase.Processing, VoicePanelEvent.Finished(" ")),
            feedback(VoicePanelPhase.Review(1), VoicePanelEvent.Sent),
            feedback(VoicePanelPhase.Ready, VoicePanelEvent.Undone)
        ).map { it!! }
        val sounds = cases.mapNotNull { it.sound }
        assertEquals(VoicePanelSound.entries.toSet(), sounds.toSet())
        assertEquals(sounds.size, sounds.toSet().size)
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
    fun `the cues are one short, two short, one long, short-long, two long, and one medium`() {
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

        // One pulse between short and long: a buzz, not a tick
        val recordingStopped = pulses(VoicePanelCue.RecordingStopped)
        assertEquals(1, recordingStopped.size)
        assertTrue(recordingStopped.all { it > shortMax && it < longMin })
    }

    @Test
    fun `recording stopped feels unlike the cues around it in a dictation`() {
        fun pulses(cue: VoicePanelCue) = VoicePanelVibration.pattern(cue)
            .filterIndexed { i, _ -> i % 2 == 1 }
        val stopped = pulses(VoicePanelCue.RecordingStopped)

        // Before it: one short tick. Same count, so at least three times as long.
        val started = pulses(VoicePanelCue.ListeningStarted)
        assertEquals(started.size, stopped.size)
        assertTrue(stopped[0] >= 3 * started[0])

        // After it: text landed (two short ticks) or nothing typed (two long buzzes). A different
        // count from both, so the two cues of one dictation never blur into each other.
        assertTrue(stopped.size != pulses(VoicePanelCue.Stopped).size)
        assertTrue(stopped.size != pulses(VoicePanelCue.NothingTyped).size)
    }

    @Test
    fun `recording stopped is over quickly, so a fast transcript does not cut it off`() {
        // A new vibration replaces one still running; cloud transcripts can land within ~300 ms
        assertTrue(VoicePanelVibration.pattern(VoicePanelCue.RecordingStopped).sum() <= 200)
    }
}
