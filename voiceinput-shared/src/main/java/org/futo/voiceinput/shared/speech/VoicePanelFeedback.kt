package org.futo.voiceinput.shared.speech

/** A moment of the voice-only panel that the user should notice without looking. */
enum class VoicePanelCue {
    /** Recording actually began: speak now. */
    ListeningStarted,

    /** Recording ended (finish tap or silence) and the transcript is on its way. */
    RecordingStopped,

    /** The dictation finished and its text is in the field. */
    Stopped,

    /** The dictation ended with nothing typed: cancelled, failed, or nothing was heard. */
    NothingTyped,

    /** The Undo key took text back. */
    Undone,

    /**
     * The panel sent the message: the Send key, or a dictation that landed with the press Enter
     * setting on (that one gets this cue instead of [Stopped]).
     */
    Sent
}

/** A sound the panel plays itself. The start and cancel sounds of a session are not here. */
enum class VoicePanelSound { RecordingStopped, Stopped, Cancel, Undone, Sent }

/** What the panel does for one event: vibrate for [cue] and, if not null, play [sound]. */
data class VoicePanelFeedback(val cue: VoicePanelCue, val sound: VoicePanelSound?)

/**
 * The feedback for [event], which took the panel from [before] to [after]; null when the event
 * changed nothing the user needs to know about (an ignored event, a repeated start).
 *
 * The dictation session already plays the start sound when recording begins and the cancel
 * sound when it ends without a result, so those cues carry no panel sound, except a dictation
 * that finished with no words: the session counts that as a result and plays nothing.
 *
 * Sent and Undone are success feedback; the caller only dispatches them for a Send or Undo that
 * did something.
 */
fun voicePanelFeedback(
    before: VoicePanelPhase,
    event: VoicePanelEvent,
    after: VoicePanelPhase
): VoicePanelFeedback? {
    val wasDictating = VoicePanelState(before).isDictating
    return when (event) {
        // Only the first start: a bluetooth switch reports it again while listening
        is VoicePanelEvent.RecordingStarted ->
            if (before == VoicePanelPhase.Loading && after is VoicePanelPhase.Listening) {
                VoicePanelFeedback(VoicePanelCue.ListeningStarted, sound = null)
            } else null

        // Recording ended, by the finish tap or by silence; the text follows (or nothing typed)
        VoicePanelEvent.Processing ->
            if (before is VoicePanelPhase.Listening && after == VoicePanelPhase.Processing) {
                VoicePanelFeedback(VoicePanelCue.RecordingStopped, VoicePanelSound.RecordingStopped)
            } else null

        is VoicePanelEvent.Finished -> when {
            !wasDictating -> null
            after is VoicePanelPhase.Review -> VoicePanelFeedback(VoicePanelCue.Stopped, VoicePanelSound.Stopped)
            else -> VoicePanelFeedback(VoicePanelCue.NothingTyped, VoicePanelSound.Cancel)
        }

        VoicePanelEvent.Cancelled, is VoicePanelEvent.Failed ->
            if (wasDictating) VoicePanelFeedback(VoicePanelCue.NothingTyped, sound = null) else null

        VoicePanelEvent.Sent ->
            if (!wasDictating) VoicePanelFeedback(VoicePanelCue.Sent, VoicePanelSound.Sent) else null

        VoicePanelEvent.Undone ->
            if (!wasDictating) VoicePanelFeedback(VoicePanelCue.Undone, VoicePanelSound.Undone) else null

        // The finish tap itself: the cue waits until recording has actually stopped
        VoicePanelEvent.MicTapped -> null
    }
}

/**
 * Vibration patterns, told apart by count and length with eyes closed. Timings in ms,
 * alternating off and on and starting with an off delay, for Vibrator.vibrate(pattern, -1) and
 * VibrationEffect.createWaveform(pattern, -1). Pulses stay at 40 ms or more and gaps at 100 ms
 * so weak vibration motors still separate them.
 */
object VoicePanelVibration {
    private const val ShortMs = 40L
    private const val StopMs = 150L
    private const val MediumMs = 250L
    private const val LongMs = 300L
    private const val GapMs = 100L

    fun pattern(cue: VoicePanelCue): LongArray = when (cue) {
        // One short tick: the shortest, as the mic is already live
        VoicePanelCue.ListeningStarted -> longArrayOf(0, ShortMs)
        // One medium buzz: unlike the start tick in length and unlike the two pulses that follow
        // it (text landed, nothing typed) in count; short, so a fast transcript does not cut it
        VoicePanelCue.RecordingStopped -> longArrayOf(0, StopMs)
        // Two short ticks
        VoicePanelCue.Stopped -> longArrayOf(0, ShortMs, GapMs, ShortMs)
        // Two long buzzes: unlike Stopped in length, so "nothing typed" never feels like success
        VoicePanelCue.NothingTyped -> longArrayOf(0, MediumMs, GapMs, MediumMs)
        // One long
        VoicePanelCue.Undone -> longArrayOf(0, LongMs)
        // Short then long
        VoicePanelCue.Sent -> longArrayOf(0, ShortMs, GapMs, LongMs)
    }
}
