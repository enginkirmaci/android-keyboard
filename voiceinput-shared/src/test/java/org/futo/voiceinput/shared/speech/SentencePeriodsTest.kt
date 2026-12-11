package org.futo.voiceinput.shared.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SentencePeriodsTest {
    @Test
    fun `the period that ends a transcript is dropped`() {
        assertEquals("Merhaba", SentencePeriods.strip("Merhaba."))
    }

    @Test
    fun `every sentence loses its period and not only the last one`() {
        assertEquals("Hello World", SentencePeriods.strip("Hello. World."))
    }

    @Test
    fun `a decimal number keeps its point`() {
        assertEquals("Pi is 3.14", SentencePeriods.strip("Pi is 3.14."))
    }

    @Test
    fun `a domain keeps its dots`() {
        assertEquals("Open example.com", SentencePeriods.strip("Open example.com."))
    }

    @Test
    fun `an ellipsis goes as one unit`() {
        assertEquals("wait", SentencePeriods.strip("wait..."))
        assertEquals("wait what", SentencePeriods.strip("wait... what"))
    }

    @Test
    fun `an abbreviation keeps only the dots inside it`() {
        assertEquals("The U.S.A is far", SentencePeriods.strip("The U.S.A. is far."))
    }

    @Test
    fun `a period before a closing quote is dropped`() {
        assertEquals("She said \"no\"", SentencePeriods.strip("She said \"no.\""))
    }

    @Test
    fun `other punctuation is left alone`() {
        assertEquals("Really? Yes, sure!", SentencePeriods.strip("Really? Yes, sure!"))
    }

    @Test
    fun `a transcript that is only a period becomes empty`() {
        assertEquals("", SentencePeriods.strip("."))
    }

    @Test
    fun `text without a period is returned unchanged`() {
        assertEquals("nasılsın", SentencePeriods.strip("nasılsın"))
        assertEquals("", SentencePeriods.strip(""))
    }
}
