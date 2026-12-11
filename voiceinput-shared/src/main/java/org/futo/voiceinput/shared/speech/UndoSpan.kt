package org.futo.voiceinput.shared.speech

/** What the voice-only panel's Undo key does, from [undoSpan]. */
sealed interface UndoSpan {
    /** Delete [count] characters (UTF-16 units) right before the cursor, back to the anchor. */
    data class Delete(val count: Int) : UndoSpan

    /** The cursor is before the anchor or text is selected: leave it to the app's own undo. */
    data object CtrlZ : UndoSpan

    /** The cursor or the anchor is unknown: take back the last dictation only, as the action bar's undo does. */
    data object LastDictationOnly : UndoSpan

    /** Nothing was entered after the anchor. */
    data object Empty : UndoSpan
}

/**
 * The panel's Undo removes everything entered since its anchor (the cursor position when the
 * panel opened for this field, or after the last Send) in one step. [anchor] and [cursor] are
 * UTF-16 indices as the editor reports them; [cursor] is the selection start.
 */
fun undoSpan(anchor: Int?, cursor: Int?, hasSelection: Boolean): UndoSpan = when {
    cursor == null || anchor == null -> UndoSpan.LastDictationOnly
    hasSelection || cursor < anchor -> UndoSpan.CtrlZ
    cursor == anchor -> UndoSpan.Empty
    else -> UndoSpan.Delete(cursor - anchor)
}

/**
 * The Undo key is enabled when something follows the anchor and no dictation runs. When the
 * cursor or anchor is unknown it follows the last dictation, the only thing it can then take back.
 */
fun undoEnabled(anchor: Int?, cursor: Int?, isDictating: Boolean, lastDictationKnown: Boolean): Boolean = when {
    isDictating -> false
    cursor == null || anchor == null -> lastDictationKnown
    else -> cursor > anchor
}
