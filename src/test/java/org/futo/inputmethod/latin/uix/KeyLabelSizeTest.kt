package org.futo.inputmethod.latin.uix

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyLabelSizeTest {
    @Test
    fun `default scale keeps the theme size`() {
        assertEquals(60f, keyLabelTextSize(60f, 1.0f, KEY_LABEL_SIZE_DEFAULT), 0.001f)
    }

    @Test
    fun `smaller user scale shrinks the main label`() {
        assertEquals(42f, keyLabelTextSize(60f, 1.0f, 0.7f), 0.001f)
    }

    @Test
    fun `theme scale is applied together with the user scale`() {
        assertEquals(57.6f, keyLabelTextSize(60f, 1.2f, 0.8f), 0.001f)
    }

    @Test
    fun `larger user scale grows the main label`() {
        assertEquals(65f, keyLabelTextSize(50f, 1.0f, 1.3f), 0.001f)
    }

    @Test
    fun `user scale is clamped to the supported range`() {
        assertEquals(42f, keyLabelTextSize(60f, 1.0f, 0.1f), 0.001f)
        assertEquals(78f, keyLabelTextSize(60f, 1.0f, 9.0f), 0.001f)
    }

    @Test
    fun `a broken stored value falls back to the default size`() {
        assertEquals(60f, keyLabelTextSize(60f, 1.0f, Float.NaN), 0.001f)
        assertEquals(60f, keyLabelTextSize(60f, 1.0f, Float.POSITIVE_INFINITY), 0.001f)
    }

    @Test
    fun `more keys popups ignore the user scale`() {
        assertEquals(60f, keyLabelTextSize(60f, 1.0f, 0.7f, isPopup = true), 0.001f)
    }

    @Test
    fun `stored preference defaults to the current appearance`() {
        assertEquals(1.0f, KeyLabelSizeSetting.default, 0.0f)
    }
}
