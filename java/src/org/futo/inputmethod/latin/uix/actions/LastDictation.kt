package org.futo.inputmethod.latin.uix.actions

/**
 * Remembers what the last dictation inserted, so the undo key can take it back.
 *
 * The dictation is written straight to the input connection by the voice action, which
 * means the application's own undo stack never saw it: Ctrl+Z has nothing to revert and
 * the text stays. The undo action checks this holder first and deletes the insertion
 * itself, falling back to Ctrl+Z for everything typed normally.
 */
object LastDictation {
    @Volatile
    private var inserted: String? = null

    fun remember(text: String) {
        inserted = text.takeIf { it.isNotBlank() }
    }

    fun forget() {
        inserted = null
    }

    fun peek(): String? = inserted
}
