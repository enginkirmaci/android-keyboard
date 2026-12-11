package org.futo.inputmethod.latin.uix.actions

import android.view.KeyEvent
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.Action

val UndoAction = Action(
    icon = R.drawable.undo,
    name = R.string.action_undo_title,
    simplePressImpl = { manager, _ ->
        val dictated = LastDictation.peek()
        LastDictation.forget()

        // A dictation never reaches the app's undo stack, so take it back here first.
        // Anything the user typed themselves still goes through Ctrl+Z.
        if (dictated == null || !manager.deleteInsertedText(dictated)) {
            manager.sendKeyEvent(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON)
        }
    },
    windowImpl = null,
)
val RedoAction = Action(
    icon = R.drawable.redo,
    name = R.string.action_redo_title,
    simplePressImpl = { manager, _ ->
        manager.sendKeyEvent(KeyEvent.KEYCODE_Y, KeyEvent.META_CTRL_ON)
    },
    windowImpl = null,
)
