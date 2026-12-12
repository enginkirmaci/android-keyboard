package org.futo.voiceinput.shared.speech

/** Where the voice-only panel is in a dictation. */
sealed interface VoicePanelPhase {
    /** Waiting for a mic tap. */
    data object Ready : VoicePanelPhase

    /** The mic was tapped; the recognizer is starting. */
    data object Loading : VoicePanelPhase

    /** Recording since [startedAtMs] (a monotonic clock, for the timer). */
    data class Listening(val startedAtMs: Long) : VoicePanelPhase

    /** Recording ended; waiting for the transcript. */
    data object Processing : VoicePanelPhase

    /** The transcript was typed into the field. */
    data class Review(val wordCount: Int) : VoicePanelPhase

    /** The dictation failed; [message] is shown until the next mic tap. */
    data class Error(val message: String) : VoicePanelPhase
}

sealed interface VoicePanelEvent {
    data object MicTapped : VoicePanelEvent
    data class RecordingStarted(val nowMs: Long) : VoicePanelEvent
    data object Processing : VoicePanelEvent
    data class Finished(val text: String) : VoicePanelEvent
    data object Cancelled : VoicePanelEvent
    data class Failed(val message: String) : VoicePanelEvent

    /**
     * The panel sent the message (the Send key, or a dictation landing with the press Enter
     * setting on); the panel starts over for the next message.
     */
    data object Sent : VoicePanelEvent

    /** The Undo key took back what was entered; the panel starts over. */
    data object Undone : VoicePanelEvent
}

/** What the panel has to do with its dictation session after an event. */
enum class VoicePanelEffect {
    None,

    /** Close any previous session and start a new one. */
    StartDictation,

    /** Stop recording and transcribe what was heard. */
    FinishDictation
}

/**
 * The voice-only panel's state machine. Pure: the panel feeds it recognizer events and mic taps,
 * renders [phase], and carries out the returned [VoicePanelEffect].
 *
 * Events from the recognizer arrive in no guaranteed order relative to each other, so each phase
 * accepts only the events that make sense in it and ignores the rest. An error is the exception:
 * it is always shown, because a model that fails to load reports "cancelled" before the error.
 */
data class VoicePanelState(val phase: VoicePanelPhase = VoicePanelPhase.Ready) {
    data class Step(val state: VoicePanelState, val effect: VoicePanelEffect = VoicePanelEffect.None)

    /** A dictation session is running; outside these phases the panel holds no recorder. */
    val isDictating: Boolean
        get() = phase.isDictating

    /**
     * Send works on whatever is in the field (typed on the letter keys, emoji or dictated), so
     * the panel reads the field and passes [fieldHasText]; it is off while a dictation runs.
     */
    fun sendEnabled(fieldHasText: Boolean): Boolean = fieldHasText && !isDictating

    /**
     * True when [event] should send the message right after it, as the Send key would: the press
     * Enter setting ([autoSendSetting]) is on and [event] is a running dictation landing words in
     * the field (it takes the panel to Review). Nothing is sent for a dictation with no words, a
     * late result, a cancel or a failure.
     */
    fun autoSends(event: VoicePanelEvent, autoSendSetting: Boolean): Boolean =
        autoSendSetting && event is VoicePanelEvent.Finished && isDictating &&
                on(event).state.phase is VoicePanelPhase.Review

    fun on(event: VoicePanelEvent): Step = when (event) {
        VoicePanelEvent.MicTapped -> when (phase) {
            VoicePanelPhase.Ready, is VoicePanelPhase.Review, is VoicePanelPhase.Error ->
                Step(VoicePanelState(VoicePanelPhase.Loading), VoicePanelEffect.StartDictation)

            // Stay in Listening until the recognizer reports Processing, so a finish request
            // that does nothing cannot leave the mic stuck in an ignored state
            is VoicePanelPhase.Listening -> Step(this, VoicePanelEffect.FinishDictation)

            VoicePanelPhase.Loading, VoicePanelPhase.Processing -> Step(this)
        }

        is VoicePanelEvent.RecordingStarted -> when (phase) {
            VoicePanelPhase.Loading -> Step(VoicePanelState(VoicePanelPhase.Listening(event.nowMs)))
            else -> Step(this)
        }

        VoicePanelEvent.Processing -> when (phase) {
            is VoicePanelPhase.Listening -> Step(VoicePanelState(VoicePanelPhase.Processing))
            else -> Step(this)
        }

        is VoicePanelEvent.Finished -> if (phase.isDictating) {
            val words = wordCount(event.text)
            Step(VoicePanelState(if (words > 0) VoicePanelPhase.Review(words) else VoicePanelPhase.Ready))
        } else {
            Step(this)
        }

        VoicePanelEvent.Cancelled -> if (phase.isDictating) {
            Step(VoicePanelState(VoicePanelPhase.Ready))
        } else {
            Step(this)
        }

        is VoicePanelEvent.Failed -> Step(VoicePanelState(VoicePanelPhase.Error(event.message)))

        VoicePanelEvent.Sent, VoicePanelEvent.Undone -> if (phase.isDictating) {
            Step(this)
        } else {
            Step(VoicePanelState(VoicePanelPhase.Ready))
        }
    }

    companion object {
        private val Whitespace = Regex("\\s+")

        /** Words in [text]: runs between whitespace that contain a letter or a digit. */
        fun wordCount(text: String): Int = text.split(Whitespace).count { token ->
            token.codePoints().anyMatch { Character.isLetterOrDigit(it) }
        }

        /** [elapsedMs] as "mm:ss"; minutes keep counting past 59. */
        fun formatElapsed(elapsedMs: Long): String {
            val totalSeconds = elapsedMs.coerceAtLeast(0L) / 1000L
            return "%02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
        }
    }
}

private val VoicePanelPhase.isDictating: Boolean
    get() = this == VoicePanelPhase.Loading ||
            this is VoicePanelPhase.Listening ||
            this == VoicePanelPhase.Processing
