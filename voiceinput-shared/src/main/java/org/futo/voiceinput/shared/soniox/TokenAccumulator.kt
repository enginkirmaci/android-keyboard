package org.futo.voiceinput.shared.soniox

/**
 * Turns Soniox's token stream into progressive text.
 *
 * The rule that matters: non-final tokens are a *revision* of the tail, not an
 * append. They must be replaced on every response, otherwise revisions duplicate:
 * "How're" followed by "How are" would render as "How'reHow are".
 *
 * Final tokens are emitted once and never repeated, so they are appended.
 * The `<end>` and `<fin>` markers are control signals and never rendered.
 */
class TokenAccumulator {
    private val finalBuffer = StringBuilder()
    private val provisionalBuffer = StringBuilder()

    /** Finalized text so far. */
    val finalText: String get() = finalBuffer.toString()

    /** Final text plus the current provisional tail; this is what the UI shows. */
    val text: String get() = finalBuffer.toString() + provisionalBuffer.toString()

    /** True once `<fin>` arrived, i.e. the server finalized everything up to `finalize`. */
    var sawFinalizeMarker: Boolean = false
        private set

    /** True once `<end>` arrived (only emitted when endpoint detection is enabled). */
    var sawEndpointMarker: Boolean = false
        private set

    /** Wall-clock audio the server has finalized, if reported. */
    var finalAudioProcMs: Long? = null
        private set

    fun apply(response: SonioxResponse) {
        if (response.isError) return

        provisionalBuffer.setLength(0)
        for (token in response.tokens) {
            when (token.text) {
                SONIOX_END_MARKER -> sawEndpointMarker = true
                SONIOX_FIN_MARKER -> sawFinalizeMarker = true
                else ->
                    if (token.isFinal) finalBuffer.append(token.text)
                    else provisionalBuffer.append(token.text)
            }
        }
        response.finalAudioProcMs?.let { finalAudioProcMs = it }
    }

    fun reset() {
        finalBuffer.setLength(0)
        provisionalBuffer.setLength(0)
        sawFinalizeMarker = false
        sawEndpointMarker = false
        finalAudioProcMs = null
    }
}
