package org.futo.voiceinput.shared.speech

import org.futo.voiceinput.shared.speech.VoicePanelEffect.FinishDictation
import org.futo.voiceinput.shared.speech.VoicePanelEffect.None
import org.futo.voiceinput.shared.speech.VoicePanelEffect.StartDictation
import org.futo.voiceinput.shared.speech.VoicePanelEvent.Cancelled
import org.futo.voiceinput.shared.speech.VoicePanelEvent.Failed
import org.futo.voiceinput.shared.speech.VoicePanelEvent.Finished
import org.futo.voiceinput.shared.speech.VoicePanelEvent.MicTapped
import org.futo.voiceinput.shared.speech.VoicePanelEvent.Processing
import org.futo.voiceinput.shared.speech.VoicePanelEvent.RecordingStarted
import org.futo.voiceinput.shared.speech.VoicePanelEvent.Sent
import org.futo.voiceinput.shared.speech.VoicePanelEvent.Undone
import org.junit.Assert.assertEquals
import org.junit.Test

class VoicePanelStateTest {
    private val ready = VoicePanelState()
    private val loading = VoicePanelState(VoicePanelPhase.Loading)
    private val listening = VoicePanelState(VoicePanelPhase.Listening(startedAtMs = 1_000L))
    private val processing = VoicePanelState(VoicePanelPhase.Processing)
    private val review = VoicePanelState(VoicePanelPhase.Review(wordCount = 3))
    private val error = VoicePanelState(VoicePanelPhase.Error("No connection"))

    @Test
    fun `the panel starts in Ready`() {
        assertEquals(VoicePanelPhase.Ready, VoicePanelState().phase)
    }

    @Test
    fun `a mic tap in Ready, Review or Error starts a dictation`() {
        for (state in listOf(ready, review, error)) {
            val step = state.on(MicTapped)
            assertEquals(VoicePanelPhase.Loading, step.state.phase)
            assertEquals(StartDictation, step.effect)
        }
    }

    @Test
    fun `a mic tap while listening asks to finish and keeps listening until processing begins`() {
        val step = listening.on(MicTapped)
        assertEquals(listening, step.state)
        assertEquals(FinishDictation, step.effect)
    }

    @Test
    fun `a mic tap while loading or processing is ignored`() {
        for (state in listOf(loading, processing)) {
            val step = state.on(MicTapped)
            assertEquals(state, step.state)
            assertEquals(None, step.effect)
        }
    }

    @Test
    fun `recording started while loading begins listening at that time`() {
        assertEquals(
            VoicePanelPhase.Listening(startedAtMs = 5_000L),
            loading.on(RecordingStarted(nowMs = 5_000L)).state.phase
        )
    }

    @Test
    fun `recording restarted while listening keeps the original start time`() {
        // A bluetooth switch reports recordingStarted again; the timer must not reset
        assertEquals(listening, listening.on(RecordingStarted(nowMs = 9_000L)).state)
    }

    @Test
    fun `processing follows listening`() {
        assertEquals(VoicePanelPhase.Processing, listening.on(Processing).state.phase)
    }

    @Test
    fun `processing outside listening is ignored`() {
        for (state in listOf(ready, loading, review, error)) {
            assertEquals(state, state.on(Processing).state)
        }
    }

    @Test
    fun `finished with text goes to Review with its word count`() {
        for (state in listOf(loading, listening, processing)) {
            val step = state.on(Finished("Merhaba nasılsın bugün"))
            assertEquals(VoicePanelPhase.Review(wordCount = 3), step.state.phase)
            assertEquals(None, step.effect)
        }
    }

    @Test
    fun `finished with blank text goes back to Ready, not Review`() {
        assertEquals(VoicePanelPhase.Ready, processing.on(Finished("")).state.phase)
        assertEquals(VoicePanelPhase.Ready, processing.on(Finished("  \n ")).state.phase)
    }

    @Test
    fun `a late finished after the dictation ended is ignored`() {
        for (state in listOf(ready, review, error)) {
            assertEquals(state, state.on(Finished("late text")).state)
        }
    }

    @Test
    fun `cancelled while a dictation runs goes back to Ready`() {
        for (state in listOf(loading, listening, processing)) {
            assertEquals(VoicePanelPhase.Ready, state.on(Cancelled).state.phase)
        }
    }

    @Test
    fun `cancelled does not hide Review or an error message`() {
        for (state in listOf(ready, review, error)) {
            assertEquals(state, state.on(Cancelled).state)
        }
    }

    @Test
    fun `failed shows the error from any phase`() {
        for (state in listOf(ready, loading, listening, processing, review, error)) {
            assertEquals(
                VoicePanelPhase.Error("No microphone permission"),
                state.on(Failed("No microphone permission")).state.phase
            )
        }
    }

    @Test
    fun `a model that fails to load reports cancelled first and then the error`() {
        val afterCancel = loading.on(Cancelled).state
        assertEquals(
            VoicePanelPhase.Error("Voice model failed to load"),
            afterCancel.on(Failed("Voice model failed to load")).state.phase
        )
    }

    @Test
    fun `a mic tap after an error starts again`() {
        val failed = listening.on(Failed("No connection")).state
        val step = failed.on(MicTapped)
        assertEquals(VoicePanelPhase.Loading, step.state.phase)
        assertEquals(StartDictation, step.effect)
    }

    @Test
    fun `a full dictation goes Ready, Loading, Listening, Processing, Review`() {
        var state = VoicePanelState()
        state = state.on(MicTapped).state
        state = state.on(RecordingStarted(nowMs = 0L)).state
        state = state.on(MicTapped).state
        state = state.on(Processing).state
        state = state.on(Finished("one two")).state
        assertEquals(VoicePanelPhase.Review(wordCount = 2), state.phase)
    }

    @Test
    fun `silence auto-stop ends in Review like a tap`() {
        // No mic tap: the recognizer finishes by itself
        val state = listening.on(Processing).state.on(Finished("stopped by silence")).state
        assertEquals(VoicePanelPhase.Review(wordCount = 3), state.phase)
    }

    @Test
    fun `a dictation runs only in Loading, Listening and Processing`() {
        for (state in listOf(loading, listening, processing)) {
            assertEquals(true, state.isDictating)
        }
        for (state in listOf(ready, review, error)) {
            assertEquals(false, state.isDictating)
        }
    }

    @Test
    fun `send is disabled on an empty field in every phase`() {
        for (state in listOf(ready, loading, listening, processing, review, error)) {
            assertEquals(false, state.sendEnabled(fieldHasText = false))
        }
    }

    @Test
    fun `send is enabled when the field has text and no dictation runs`() {
        for (state in listOf(ready, review, error)) {
            assertEquals(true, state.sendEnabled(fieldHasText = true))
        }
    }

    @Test
    fun `send is disabled while a dictation runs, even with text in the field`() {
        for (state in listOf(loading, listening, processing)) {
            assertEquals(false, state.sendEnabled(fieldHasText = true))
        }
    }

    @Test
    fun `sending returns the panel to Ready`() {
        for (state in listOf(ready, review, error)) {
            val step = state.on(Sent)
            assertEquals(VoicePanelPhase.Ready, step.state.phase)
            assertEquals(None, step.effect)
        }
    }

    @Test
    fun `a send while a dictation runs is ignored`() {
        for (state in listOf(loading, listening, processing)) {
            assertEquals(state, state.on(Sent).state)
        }
    }

    @Test
    fun `undo returns the panel to Ready`() {
        for (state in listOf(ready, review, error)) {
            val step = state.on(Undone)
            assertEquals(VoicePanelPhase.Ready, step.state.phase)
            assertEquals(None, step.effect)
        }
    }

    @Test
    fun `an undo while a dictation runs is ignored`() {
        for (state in listOf(loading, listening, processing)) {
            assertEquals(state, state.on(Undone).state)
        }
    }

    @Test
    fun `dictate then send goes Review, then Ready`() {
        val reviewed = processing.on(Finished("send this please")).state
        assertEquals(VoicePanelPhase.Review(wordCount = 3), reviewed.phase)
        assertEquals(true, reviewed.sendEnabled(fieldHasText = true))
        assertEquals(VoicePanelPhase.Ready, reviewed.on(Sent).state.phase)
    }

    @Test
    fun `with auto-send on, a dictation that lands words sends it`() {
        for (state in listOf(loading, listening, processing)) {
            assertEquals(true, state.autoSends(Finished("send this please"), autoSendSetting = true))
        }
    }

    @Test
    fun `with auto-send off, a landed dictation waits for the Send key`() {
        for (state in listOf(loading, listening, processing)) {
            assertEquals(false, state.autoSends(Finished("send this please"), autoSendSetting = false))
        }
    }

    @Test
    fun `a dictation with no words is never sent`() {
        assertEquals(false, processing.autoSends(Finished(""), autoSendSetting = true))
        assertEquals(false, processing.autoSends(Finished("  \n "), autoSendSetting = true))
        // Punctuation alone is not a word: it lands in Ready, like silence
        assertEquals(false, processing.autoSends(Finished("?"), autoSendSetting = true))
    }

    @Test
    fun `a late finished after the dictation ended is never sent`() {
        for (state in listOf(ready, review, error)) {
            assertEquals(false, state.autoSends(Finished("late text"), autoSendSetting = true))
        }
    }

    @Test
    fun `only a finished dictation is sent`() {
        val others = listOf(MicTapped, RecordingStarted(5), Processing, Cancelled, Failed("network"), Sent, Undone)
        for (state in listOf(ready, loading, listening, processing, review, error)) {
            for (event in others) {
                assertEquals(false, state.autoSends(event, autoSendSetting = true))
            }
        }
    }

    @Test
    fun `words are separated by spaces and newlines`() {
        assertEquals(0, VoicePanelState.wordCount(""))
        assertEquals(0, VoicePanelState.wordCount("   \n\t "))
        assertEquals(1, VoicePanelState.wordCount("hello"))
        assertEquals(4, VoicePanelState.wordCount("  one  two\nthree\n\nfour "))
    }

    @Test
    fun `Turkish words count like any other`() {
        assertEquals(4, VoicePanelState.wordCount("Çağrı şöyle güzel ığdır"))
        assertEquals(2, VoicePanelState.wordCount("İstanbul'a gidiyorum"))
    }

    @Test
    fun `punctuation alone is not a word`() {
        assertEquals(3, VoicePanelState.wordCount("Merhaba, nasılsın? İyiyim."))
        assertEquals(2, VoicePanelState.wordCount("evet — hayır"))
        assertEquals(0, VoicePanelState.wordCount("... !"))
    }

    @Test
    fun `numbers count as words`() {
        assertEquals(3, VoicePanelState.wordCount("saat 3.14 oldu"))
    }

    @Test
    fun `elapsed time shows as minutes and seconds`() {
        assertEquals("00:00", VoicePanelState.formatElapsed(0L))
        assertEquals("00:00", VoicePanelState.formatElapsed(-500L))
        assertEquals("00:12", VoicePanelState.formatElapsed(12_999L))
        assertEquals("01:05", VoicePanelState.formatElapsed(65_000L))
        assertEquals("61:01", VoicePanelState.formatElapsed(3_661_000L))
    }
}
