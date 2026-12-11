package org.futo.voiceinput.shared.speech

/**
 * Decides when a take has gone quiet long enough to stop by itself.
 *
 * The recorder feeds one verdict per 30 ms VAD frame. A take is cut once
 * [silenceMs] of continuous silence follows at least one speech frame; a take that
 * never heard speech is cut after [neverSpokeMs] so a stuck microphone cannot keep
 * the session open forever.
 *
 * Kept free of Android types so the thresholds can be tested without a device.
 */
class SilenceAutoStop(
    private val silenceMs: Long,
    private val neverSpokeMs: Long = NO_SPEECH_TIMEOUT_MS,
    private val frameMs: Long = FRAME_MS,
) {
    companion object {
        /** One VAD frame at 16 kHz: 480 samples. */
        const val FRAME_MS = 30L

        /** Long enough to think before speaking, short enough that a stuck take ends. */
        const val NO_SPEECH_TIMEOUT_MS = 12_000L
    }

    private var silentFrames = 0

    var hasHeardSpeech: Boolean = false
        private set

    /** True when the recording should stop now. */
    fun onFrame(isSpeech: Boolean): Boolean {
        if (isSpeech) {
            hasHeardSpeech = true
            silentFrames = 0
            return false
        }

        silentFrames++
        val silentFor = silentFrames * frameMs
        return if (hasHeardSpeech) silentFor >= silenceMs else silentFor >= neverSpokeMs
    }

    fun reset() {
        silentFrames = 0
        hasHeardSpeech = false
    }
}
