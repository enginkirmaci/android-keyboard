package org.futo.voiceinput.shared.speech

/**
 * Takes the sentence-ending periods out of a transcript.
 *
 * Recognizers punctuate every sentence, which reads as stiff in a chat message. No
 * cloud engine here has a switch for it (ElevenLabs realtime has none), so the text
 * is cleaned after it arrives, whichever backend produced it.
 *
 * A period goes unless a letter or digit follows it directly: `3.14`, `example.com`
 * and the inner dots of `U.S.A.` stay. An ellipsis is treated as one period.
 *
 * Kept free of Android types so the rule can be tested without a device.
 */
object SentencePeriods {
    /** Possessive, so `...` is judged as a whole run rather than dot by dot. */
    private val sentenceEnd = Regex("""\.++(?![\p{L}\p{N}])""")

    fun strip(text: String): String = text.replace(sentenceEnd, "")
}
