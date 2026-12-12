# Implementation Plan: Voice-only keyboard panel

Source spec: `docs/ideas/voice-only-panel.md` (direction A, "legible Solo").
Design: `docs/design/voice-keyboard-concepts/01-solo.html` and its README (corner mapping).
Task checklist: `tasks/todo.md`.

## Overview

A "Voice-only keyboard" setting. When it is on, the keyboard opens as the Solo panel instead of the letter keys: a large mic in the centre and four corner keys — Keyboard (top left, back to QWERTY), Emoji (top right), Undo (bottom left, takes back the dictation), Send (bottom right, the editor action). The user taps the mic, speaks, reviews the text in the app's own field, and taps Send. For users with partial sight: each corner key's hit area is its whole quarter of the panel, keys carry labels, state text is large and bright, and each state has a sound and a vibration.

## What exists today (the seams this plan uses)

- `VoiceInputAction` (`java/.../uix/actions/VoiceInputAction.kt`) builds a `VoiceInputActionWindow`: it loads settings, picks the backend (whisper or ElevenLabs), creates one `RecognizerView`, starts it at once, and on `finished()` commits the text, records it in `LastDictation`, optionally sends the editor action (auto-Enter), then **closes the window**. One window = one dictation.
- `ActionWindow` (`uix/Action.kt`) is the plug-in point for anything shown in the keyboard area. `onlyShowAboveKeyboard = false` hides the letter keys. `UixManager.ActionViewWithHeader` draws an `ActionWindowBar` (title + back) above every window that hides the keyboard.
- `UixManager.inputStarted()` already opens a window automatically when a field gets focus (resizer tutorial, bug viewer): the hook for "panel instead of keyboard". It runs from `LatinIME.onStartInput`, i.e. on every field change. It opens windows through `onActionActivated(action)`, which sends an IME key event resolved via `AllActions` — so the panel must be a **registered `Action`** in `actions/Registry.kt` (`AllActionsMap`, "indices must stay stable": append only).
- `LatinIME.onFinishInput`, `onFinishInputView` and `onWindowHidden` all call `UixManager.onInputFinishing()`, which closes whatever window is open. The panel will be closed and reopened on every field change, and any dictation in progress is cancelled by an input restart.
- `ActionRegistry.getActionOverride` already swaps `VoiceInputAction` for `SystemVoiceInputAction` by setting: the place to swap it for the panel.
- `RecognizerView` keeps its state (loading, recording + magnitude, processing, permission error, model error, backend error with text) **private** and only exposes it by rendering `Content()`. `RecognizerViewListener` reports only `recordingStarted`, `partialResult`, `finished`, `cancelled`, `failed`. In the IME `requestPermission` returns false, so a missing mic permission ends in `PermissionError` inside the view.
- `UndoAction` + `LastDictation` take back the last dictation; `ActionInputTransaction.sendEditorAction()` is the send path auto-Enter uses; `EmojiAction` is a window action; `SoundPlayer` has start and cancel sounds; `UixManager` already vibrates via `Vibrator`.
- Pure, Android-free logic lives in `voiceinput-shared` with JUnit tests (`SilenceAutoStop`, `SentencePeriods`). New pure logic follows that pattern.

## Architecture Decisions

- **The panel is an `ActionWindow`, not a new keyboard view.** `VoiceOnlyPanelWindow` hides the letter keys (`onlyShowAboveKeyboard = false`) and uses the normal keyboard height. This reuses window lifecycle, sizing, input-transaction plumbing and the existing close-on-input-finish behaviour, and leaves `LatinIME`/layout code untouched. Its `VoiceOnlyPanelAction` is appended to the end of `AllActionsMap` with `shownInEditor = false`, so users never see it in the action bar editor.
- **Only text fields get the panel.** Password, number, phone and date/time fields (by `EditorInfo.inputType` class/variation) open QWERTY as today.
- **The panel reads recognizer state instead of rendering `RecognizerView.Content()`.** `RecognizerView` gains a read-only `phase: State<Phase>` (Loading, Listening, Processing, PermissionError, ModelError, BackendError) and the error text; existing callers are unaffected. Every error shows a visible message on the panel and returns the mic to Ready.
- **Send is enabled from the field's content, not from dictation events.** The panel checks the text around the cursor when it opens and after each of its own actions, so text typed on QWERTY, emoji or an earlier dictation all count.
- **No title bar over the panel.** Add `open val showWindowBar: Boolean = true` to `ActionWindow`; `ActionViewWithHeader` skips `ActionWindowBar` when it is false. The Keyboard corner key replaces the bar's back button.
- **Opened from `inputStarted()` when the setting is on**, the same way the resizer tutorial is. Closing the panel with the Keyboard key shows QWERTY for the rest of that field; the mic key in the action bar brings the panel back (see Open Questions, default chosen).
- **Extract a `DictationSession` from `VoiceInputActionWindow`.** It owns settings loading, backend choice, one `RecognizerView`, `textToType`, commit and `LastDictation`. The existing mic window and the panel both use it; the panel creates a new session per mic tap and does **not** close when a session finishes. The existing window keeps its behaviour exactly (close after finish, auto-Enter).
- **Panel state is a pure state machine** (`VoicePanelState` in `voiceinput-shared`): Ready → Listening → Processing → Review, plus `sendEnabled`, `undoEnabled`, word count. Unit tested; the Compose UI only renders it.
- **Undo works from an anchor, not a list of dictations.** The panel records the cursor position (`selectionStart` from the input connection's extracted text) when it opens for a field, after each Send, and when it returns from QWERTY. Undo deletes everything between the anchor and the cursor in one step — every dictation and any emoji picked in between — so "the whole message" is gone however it was built. If the cursor is now before the anchor or text is selected, it falls back to Ctrl+Z; if there is nothing after the anchor, Undo is disabled. The rule is a pure function (`undoSpan(anchor, cursor, hasSelection)`) with unit tests. Returning from the emoji window keeps the anchor.
- **Auto-Enter is ignored inside the panel.** Send is the review step; auto-sending would remove it.
- **Quadrant hit-testing is a pure function** (`panelHitTarget(x, y, width, height, micRadius)` → Mic / TopLeft / TopRight / BottomLeft / BottomRight), unit tested, applied as one pointer handler over the whole panel. The mic circle wins over quadrants.
- **No new colours.** Legibility comes from size and existing tokens: hint and status use the main text colour, labels sit under icons, Send's disabled state is an outline with a readable label instead of 30% opacity.

## Dependency graph

```
Setting key + settings toggle
        │
        ├── ActionWindow.showWindowBar flag ── VoiceOnlyPanelWindow shell (layout, Keyboard key)
        │                                              │
DictationSession (extracted) ── VoicePanelState ───────┤
                                                       ├── Send key
                                                       ├── Undo key
                                                       ├── Emoji key (+ return to panel)
                                                       ├── Mic key reopens panel
                                                       ├── Quadrant hit areas (panelHitTarget)
                                                       ├── Legibility (labels, text, disabled Send)
                                                       └── Sound + vibration per state
```

## Task List

Full task bodies (acceptance criteria, verification, files) are in `tasks/todo.md`.

### Phase 1: Tracer bullet — the panel replaces the keyboard and dictates
- [x] Task 1: Setting opens the panel instead of the letter keys; Keyboard key returns to QWERTY
- [x] Task 2: Mic dictates into the field and the panel stays open (DictationSession + VoicePanelState)

### Checkpoint 1 ✅ passed on a phone
- [x] Unit tests pass, `assembleUnstableDebug` builds
- [x] On a device: field focus → panel; tap mic, speak, text lands; tap again for a second dictation; Keyboard key → QWERTY
- [x] Normal mic window (setting off) behaves exactly as before, auto-Enter included
- [x] Human review before Phase 2

### Phase 2: The four corner actions
- [x] Task 3: Send key sends the confirmed text
- [x] Task 4: Undo key removes everything entered since the panel opened or the last Send
- [x] Task 5: Emoji key opens emoji and returns to the panel
- [x] Task 6: Mic key on QWERTY brings the panel back

### Checkpoint 2 ✅ passed on a phone (2026-12-12)
- [x] Full loop on a device: dictate → undo → dictate → send, emoji in between; Send in a notes app adds a new line
- [x] Setting off: mic opens the normal voice window, emoji from the action bar closes to QWERTY
- [ ] Not reported yet: Undo in a field that already had text; dictate → Send → dictate → Undo in WhatsApp
- [x] Human review before Phase 3

### Phase 3: Low-vision legibility
- [x] Task 7: Corner keys answer to their whole quadrant
- [x] Task 8: Labels, readable state text, clear disabled Send
- [x] Task 9: A sound and a vibration for each state

### Checkpoint 3 (phone, 2026-12-12): passed in part; the rest became Phase 4

### Phase 4: Fixes from the phone test
- [x] Task 10: Emoji opens a blank list the first time
- [x] Task 11: Smaller Undo and Send areas; the hint dictates
- [x] Task 12: Listening animation, a processing state, a cue when recording stops
- [x] Task 13: "Press Enter when dictation ends" works in the panel (reverses the earlier auto-Enter-off decision)
- [x] Task 14: The QWERTY mic opens the panel already dictating

### Checkpoint 4 (phone, 2026-12-12): passed except the animation
- [x] Task 15: Bring the listening and processing animation up to the HTML design

### Checkpoint 5: Complete
- [x] Animation retest on the phone (2026-12-12): close to the HTML
- [ ] Partial-sight user test

## Parallelization

Tasks 1 and 2 are sequential (2 needs the panel). In Phase 2, Tasks 3 and 4 both touch `VoiceOnlyPanelWindow` and `VoicePanelState`, so run them one after another; Tasks 5 and 6 touch `UixManager` and should also be sequential. In Phase 3, Task 7 (hit-test + pointer handler) and Task 9 (feedback) touch different code and can run in parallel; Task 8 overlaps Task 7's layout file.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Extracting `DictationSession` changes the existing mic window's behaviour (commit, partials, auto-Enter, undo) | High | Task 2 moves code without changing it; Checkpoint 1 re-runs the normal mic flow with auto-Enter on and off and Undo after it |
| A new `RecognizerView` per tap leaks a recorder or a cloud socket if the previous session isn't fully closed | High | `DictationSession.close()` mirrors today's `close()` (cancel transaction, cancel init job, cancel view, `modelManager.cancelAll()`); panel closes the old session before starting the next; check with repeated taps and Android Studio's profiler |
| Solo was designed at 472×362 px; the keyboard area is shorter on many phones, so a 150 px mic plus corners may not fit | Med | Size the mic from panel height (e.g. 40%), keep corner keys ≥ 64 dp; check at the smallest keyboard height setting |
| Reopening the panel from `inputStarted()` fights other windows (resizer tutorial, bug viewer, an emoji window left open) | Med | Open the panel only when no other window is pending; covered in Tasks 1 and 5 |
| Quadrant hit areas swallow taps meant for the mic | Med | Mic circle wins in `panelHitTarget`; unit tests on the boundaries; mis-tap count in Checkpoint 3 |
| A field restart mid-dictation (app re-focuses, keyboard hidden) closes the panel and cancels the session; some chat apps restart input right after Send | Med | Accept for v1: the panel reopens from `inputStarted()` in Ready. Check after Send in WhatsApp that the panel comes back and no partial text is left behind |
| Adding an action shifts action indices if inserted mid-map | High | Append `voice_only_panel` at the end of `AllActionsMap` only |
| Some apps return no extracted text (`getExtractedText` = null), so there is no cursor position for the Undo anchor | Med | Fall back to the existing `LastDictation` check (last dictation only), then Ctrl+Z; note which apps do this during Checkpoint 2 |
| Undo removes a different amount than the user expects: text typed on QWERTY *before* returning to the panel is not removed, because the anchor resets on return | Low | The anchor rule is written down here and in the one-pager; confirm with the user at Checkpoint 2 |
| Partial-sight users can't read the app's text field, so review fails (the spec's dealbreaker) | High | Not an engineering risk to fix here: Checkpoint 3 runs the read-back test; if it fails, direction B (big-type review on the panel) is next |

## Open Questions

**Decided:**
- **Undo scope: everything at once.** One press of the panel's Undo removes all the text entered since the panel opened or since the last Send (see Architecture Decisions, "Undo works from an anchor"). The action bar's own undo key keeps today's last-dictation behaviour.

**Defaults chosen so work can start (change before the task that needs them):**
- **Return from QWERTY (Task 6):** **Default:** the mic key in the action bar reopens the panel; the next field focus opens the panel again too.
- **After emoji (Task 5):** **Default:** the emoji window stays open for several emoji; its back/close returns to the panel, not to QWERTY.
- **Start state (Task 2):** **Default:** the panel waits for a tap on the mic; it does not start listening on open.
