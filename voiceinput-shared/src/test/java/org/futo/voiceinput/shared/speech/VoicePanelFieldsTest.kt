package org.futo.voiceinput.shared.speech

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePanelFieldsTest {
    private val text = InputType.TYPE_CLASS_TEXT

    @Test
    fun `a plain text field gets the panel`() {
        assertTrue(VoicePanelFields.accepts(text))
    }

    @Test
    fun `a chat message field gets the panel`() {
        assertTrue(VoicePanelFields.accepts(
            text or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        ))
    }

    @Test
    fun `email and web text fields get the panel`() {
        assertTrue(VoicePanelFields.accepts(text or InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT))
        assertTrue(VoicePanelFields.accepts(text or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT))
    }

    @Test
    fun `every kind of text password keeps the keyboard`() {
        assertFalse(VoicePanelFields.accepts(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertFalse(VoicePanelFields.accepts(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertFalse(VoicePanelFields.accepts(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
    }

    @Test
    fun `a password with extra flags still keeps the keyboard`() {
        assertFalse(VoicePanelFields.accepts(
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        ))
    }

    @Test
    fun `number fields keep the keyboard, numeric passwords included`() {
        assertFalse(VoicePanelFields.accepts(InputType.TYPE_CLASS_NUMBER))
        assertFalse(VoicePanelFields.accepts(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL))
        assertFalse(VoicePanelFields.accepts(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
    }

    @Test
    fun `phone fields keep the keyboard`() {
        assertFalse(VoicePanelFields.accepts(InputType.TYPE_CLASS_PHONE))
    }

    @Test
    fun `date and time fields keep the keyboard`() {
        assertFalse(VoicePanelFields.accepts(InputType.TYPE_CLASS_DATETIME))
        assertFalse(VoicePanelFields.accepts(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE))
        assertFalse(VoicePanelFields.accepts(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME))
    }

    @Test
    fun `a field without an input type keeps the keyboard`() {
        assertFalse(VoicePanelFields.accepts(InputType.TYPE_NULL))
    }
}
