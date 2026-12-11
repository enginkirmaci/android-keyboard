package org.futo.voiceinput.shared.speech

import android.text.InputType

/** Which fields get the voice-only panel instead of the letter keys. */
object VoicePanelFields {
    /**
     * True for an ordinary text field. Password fields, number, phone and date/time fields, and
     * fields with no input type (TYPE_NULL) keep the normal keyboard.
     */
    fun accepts(inputType: Int): Boolean {
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false

        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> false
            else -> true
        }
    }
}
