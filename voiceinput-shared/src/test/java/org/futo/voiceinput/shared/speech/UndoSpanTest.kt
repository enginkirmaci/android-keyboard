package org.futo.voiceinput.shared.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class UndoSpanTest {
    @Test
    fun `nothing after the anchor leaves nothing to undo`() {
        assertEquals(UndoSpan.Empty, undoSpan(anchor = 12, cursor = 12, hasSelection = false))
    }

    @Test
    fun `everything between the anchor and the cursor is deleted in one step`() {
        assertEquals(UndoSpan.Delete(30), undoSpan(anchor = 12, cursor = 42, hasSelection = false))
    }

    @Test
    fun `an anchor at the start of an empty field covers the whole field`() {
        assertEquals(UndoSpan.Delete(5), undoSpan(anchor = 0, cursor = 5, hasSelection = false))
    }

    @Test
    fun `a cursor moved before the anchor falls back to Ctrl+Z`() {
        assertEquals(UndoSpan.CtrlZ, undoSpan(anchor = 12, cursor = 3, hasSelection = false))
    }

    @Test
    fun `a selection falls back to Ctrl+Z, wherever it is`() {
        assertEquals(UndoSpan.CtrlZ, undoSpan(anchor = 12, cursor = 20, hasSelection = true))
        assertEquals(UndoSpan.CtrlZ, undoSpan(anchor = 12, cursor = 12, hasSelection = true))
        assertEquals(UndoSpan.CtrlZ, undoSpan(anchor = 12, cursor = 3, hasSelection = true))
    }

    @Test
    fun `an unknown cursor falls back to the last dictation`() {
        assertEquals(UndoSpan.LastDictationOnly, undoSpan(anchor = 12, cursor = null, hasSelection = false))
        assertEquals(UndoSpan.LastDictationOnly, undoSpan(anchor = null, cursor = null, hasSelection = false))
    }

    @Test
    fun `an unknown anchor falls back to the last dictation`() {
        assertEquals(UndoSpan.LastDictationOnly, undoSpan(anchor = null, cursor = 42, hasSelection = false))
        assertEquals(UndoSpan.LastDictationOnly, undoSpan(anchor = null, cursor = 42, hasSelection = true))
    }

    @Test
    fun `undo is enabled when the cursor is after the anchor`() {
        assertEquals(true, undoEnabled(anchor = 12, cursor = 13, isDictating = false, lastDictationKnown = false))
    }

    @Test
    fun `undo is disabled with nothing after the anchor or the cursor before it`() {
        assertEquals(false, undoEnabled(anchor = 12, cursor = 12, isDictating = false, lastDictationKnown = true))
        assertEquals(false, undoEnabled(anchor = 12, cursor = 3, isDictating = false, lastDictationKnown = true))
    }

    @Test
    fun `undo is disabled while a dictation runs`() {
        assertEquals(false, undoEnabled(anchor = 12, cursor = 42, isDictating = true, lastDictationKnown = true))
        assertEquals(false, undoEnabled(anchor = null, cursor = null, isDictating = true, lastDictationKnown = true))
    }

    @Test
    fun `with an unknown cursor or anchor, undo follows the last dictation`() {
        assertEquals(true, undoEnabled(anchor = 12, cursor = null, isDictating = false, lastDictationKnown = true))
        assertEquals(false, undoEnabled(anchor = 12, cursor = null, isDictating = false, lastDictationKnown = false))
        assertEquals(true, undoEnabled(anchor = null, cursor = 42, isDictating = false, lastDictationKnown = true))
        assertEquals(false, undoEnabled(anchor = null, cursor = 42, isDictating = false, lastDictationKnown = false))
    }
}
