package org.futo.voiceinput.shared.elevenlabs

/**
 * Cleans standalone hesitation sounds that Scribe's `no_verbatim` mode can
 * leave in a batch transcript, for example Turkish "eee" or "ııı".
 *
 * Only clearly elongated hesitation tokens are removed; real words (including
 * short words such as "o", "bu" or "şey") are kept. Mirrors the desktop
 * client's cleanup so both platforms return the same cleaned transcript.
 */
object ElevenLabsBatchFillerWords {
    fun strip(text: String): String {
        val kept = text.split(WHITESPACE)
            .filter { it.isNotEmpty() && !isFillerToken(it) }
        return tidyPunctuation(kept.joinToString(" "))
    }

    private val WHITESPACE = Regex("\\s+")

    private fun isFillerToken(token: String): Boolean {
        val start = token.indexOfFirst { it.isLetter() }
        if (start < 0) return false
        val end = token.indexOfLast { it.isLetter() }
        val core = token.substring(start, end + 1).lowercase()
        if (core.length < 2) return false
        val first = core[0]
        // "ee", "eee", "ııı", "aaa", "mmm" in any case.
        if (core.all { it == first }) {
            return isVowel(first) || first == 'm'
        }
        // "hm", "hmm", "hmmm".
        return first == 'h' && core.drop(1).all { it == 'm' }
    }

    private fun isVowel(ch: Char): Boolean =
        ch in "aeıioöuü"

    private fun tidyPunctuation(text: String): String {
        var cleaned = text
        while (true) {
            val before = cleaned
            cleaned = cleaned
                .replace(" ,", ",")
                .replace(" .", ".")
                .replace(" !", "!")
                .replace(" ?", "?")
                .replace(" ;", ";")
                .replace(" :", ":")
                .replace(", ,", ",")
                .replace(",.", ".")
                .replace(",!", "!")
                .replace(",?", "?")
                .replace(",;", ";")
                .replace(",:", ":")
                .replace(",,", ",")
            if (cleaned == before) break
        }
        return cleaned.trim()
    }
}
