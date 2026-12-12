# Voice-only keyboard panel — tasks

Plan: `tasks/plan.md`. Spec: `docs/ideas/voice-only-panel.md`.

Commands used below:
- Unit tests: `./gradlew :voiceinput-shared:testDebugUnitTest` (baseline 2026-12-12: 47 tests, 8 suites, all passing)
- Build: `./gradlew assembleUnstableDebug`
- Local setup on this Mac: `JAVA_HOME=/opt/homebrew/opt/openjdk@17`, SDK at `/opt/homebrew/share/android-commandlinetools` (in the git-ignored `local.properties`). The Docker route is in `docs/ideas/soniox-dictation.md`, "0. gün — derleme".
- Paths: `uix/` = `java/src/org/futo/inputmethod/latin/uix/`, `shared/` = `voiceinput-shared/src/main/java/org/futo/voiceinput/shared/`

---

## Phase 1: Tracer bullet

### Task 1 ✅ (done 2026-12-12, checked on a phone): Setting opens the panel instead of the letter keys; Keyboard key returns to QWERTY

**Description:** Add the "Voice-only keyboard" setting. Register a `VoiceOnlyPanelAction` (appended to `AllActionsMap`, `shownInEditor = false`) whose window, `VoiceOnlyPanelWindow`, hides the letter keys and has no title bar. When the setting is on and a text field gets focus, `UixManager.inputStarted()` opens it through `onActionActivated`. The panel draws the Solo layout (mic in the centre, four corner keys with the design's icons); only the Keyboard key works yet: it closes the panel and shows QWERTY.

**Acceptance criteria:**
- [x] Settings → Voice input has a "Voice-only keyboard" toggle, off by default; with it off nothing changes from today.
- [x] With it on, focusing a text field shows the panel at the normal keyboard height, no title bar, no letter keys; password, number, phone and date fields still get QWERTY.
- [x] Tapping the Keyboard key shows QWERTY; existing action indices are unchanged (the new action is last in the map) and it doesn't appear in the action editor.

**Verification:**
- [x] Build succeeds: `./gradlew assembleUnstableDebug`
- [x] Manual check (phone, 2026-12-12; hide/reopen and height fixed in d58780e7a): toggle on → a chat field → panel; a password field → QWERTY; Keyboard key → QWERTY; switch fields → panel again; the action bar's existing keys still trigger the same actions

**Dependencies:** None

**Files likely touched:**
- `uix/VoiceInputSettingKeys.kt` (new `VOICE_ONLY_KEYBOARD` key)
- `java/res/values/strings-uix.xml`
- `uix/settings/pages/VoiceInput.kt`
- `uix/Action.kt` (`showWindowBar` flag on `ActionWindow`)
- `uix/UixManager.kt` (`inputStarted` opens the panel; `ActionViewWithHeader` honours `showWindowBar`)
- `uix/actions/Registry.kt` (register the action)
- `uix/actions/VoiceOnlyPanel.kt` (new)

**Estimated scope:** Medium. Seven files is over the usual limit, but four are one- to five-line edits (setting key, two strings, toggle, map entry). Splitting them off would leave a setting with nothing behind it, which isn't a vertical slice.

---

### Task 2 ✅ (done 2026-12-12, checked on a phone): Mic dictates into the field and the panel stays open

**Description:** Extract the dictation logic from `VoiceInputActionWindow` into `DictationSession` (settings, backend choice, one `RecognizerView`, `textToType`, commit, `LastDictation`, close). The existing mic window uses it with unchanged behaviour. Give `RecognizerView` a read-only `phase` state and error text so the panel can follow loading, listening, processing and errors without rendering `Content()`. Add the pure `VoicePanelState` machine (Ready → Listening → Processing → Review, Error; word count; `undoEnabled`). The panel's mic starts a session on tap, finishes it on the next tap (or on silence auto-stop), shows the timer while listening and the word count in Review, and stays open for the next dictation.

**Acceptance criteria:**
- [ ] Tap mic → listening (timer shown) → tap again or silence → text appears in the field → panel shows Review with the word count; tapping the mic again starts a fresh dictation.
- [ ] Missing mic permission, no model / no API key, and a backend error (e.g. network) each show a readable message on the panel and leave the mic in Ready.
- [x] `VoicePanelState` transitions are unit tested (cancel and each error back to Ready; an empty result doesn't count as text). With the setting off, the normal mic window behaves as before: closes after finishing, auto-Enter and Undo still work.

**Verification:**
- [x] Tests pass: `./gradlew :voiceinput-shared:testDebugUnitTest`
- [x] Build succeeds: `./gradlew assembleUnstableDebug`
- [x] Manual check: three dictations in a row in one field with both whisper and ElevenLabs; no stuck mic indicator after closing the panel; revoke mic permission and clear the API key to see both errors

**Dependencies:** Task 1

**Files likely touched:**
- `uix/actions/DictationSession.kt` (new, extracted)
- `uix/actions/VoiceInputAction.kt` (uses `DictationSession`)
- `uix/actions/VoiceOnlyPanel.kt`
- `shared/RecognizerView.kt` (read-only `phase` + error text)
- `shared/speech/VoicePanelState.kt` (new) + `voiceinput-shared/src/test/.../speech/VoicePanelStateTest.kt` (new)

**Estimated scope:** Medium–Large (5 files + 1 test); highest-risk task, do it before anything else. If it runs long, split off the `RecognizerView.phase` change as its own small task first.

---

## Checkpoint 1: After Tasks 1–2 ✅ (passed on a phone, 2026-12-12)
- [x] Unit tests pass, build is clean
- [x] Panel opens on field focus, dictates repeatedly, Keyboard key returns to QWERTY
- [x] Setting off: the normal mic flow is unchanged (auto-Enter on and off, Undo after a dictation)
- [x] Review with human before proceeding

---

## Phase 2: The four corner actions

### Task 3 ✅ (code done 2026-12-12; phone check at Checkpoint 2): Send key sends the confirmed text

**Description:** Send runs `sendEditorAction()`, falling back to a raw Enter when the app declares no action — the same path auto-Enter uses. It is enabled when the field has text (checked around the cursor when the panel opens and after each panel action, so text from QWERTY, emoji or dictation all count) and disabled while listening. After sending it clears `LastDictation`, moves the Undo anchor to the cursor (Task 4) and returns the panel to Ready. Auto-Enter is ignored while the panel is open.

**Acceptance criteria:**
- [ ] In WhatsApp, dictate then tap Send → the message is sent and the panel is back to Ready (also when the app restarts input after sending).
- [ ] Send is disabled on an empty field and while listening; text typed on QWERTY before returning to the panel enables it.
- [ ] With auto-Enter on, the panel still waits for Send.

**Verification:**
- [x] Tests pass: `./gradlew :voiceinput-shared:testDebugUnitTest` (state: send disabled while listening, Ready after send)
- [ ] Manual check: WhatsApp + one app without a send action (a notes app: Send adds a new line)

**Dependencies:** Task 2

**Files likely touched:**
- `uix/actions/VoiceOnlyPanel.kt`
- `uix/actions/DictationSession.kt` (skip auto-Enter when used by the panel)
- `shared/speech/VoicePanelState.kt` + test

**Estimated scope:** Small (2–3 files)

---

### Task 4 ✅ (code done 2026-12-12; phone check at Checkpoint 2): Undo key removes everything entered since the panel opened or the last Send

**Description:** The panel keeps an anchor: the cursor position when it opened for this field, after each Send, and when it comes back from QWERTY (not when it comes back from the emoji window). Undo deletes everything between the anchor and the cursor in one step — all dictations and any emoji in between. If the cursor is now before the anchor or text is selected, it falls back to Ctrl+Z. If the app gives no cursor position, it falls back to today's `LastDictation` check. Undo is disabled when nothing follows the anchor. The deletion rule is a pure `undoSpan(anchor, cursor, hasSelection)` in `voiceinput-shared`. The action bar's undo key is unchanged.

**Acceptance criteria:**
- [ ] Dictate three times (with an emoji in between), tap Undo once → all of it is gone, the field is as it was when the panel opened, Undo and Send are disabled.
- [ ] Text that was in the field before the panel opened, and messages already sent, are never removed; after Send, Undo only covers what comes next.
- [ ] Cursor moved before the anchor, or a selection → Ctrl+Z; app without a cursor position → last dictation only. `undoSpan` unit tests cover these cases plus "nothing after the anchor".

**Verification:**
- [x] Tests pass: `./gradlew :voiceinput-shared:testDebugUnitTest` (`UndoSpanTest`)
- [ ] Manual check: the cases above in WhatsApp and one other chat app, starting with a field that already has text in it

**Dependencies:** Task 2; Task 5 for the emoji case of the first criterion

**Files likely touched:**
- `uix/actions/VoiceOnlyPanel.kt` (anchor, Undo key)
- `uix/Action.kt` + `uix/UixManager.kt` (`KeyboardManagerForAction.cursorPosition(): Int?` from extracted text)
- `shared/speech/UndoSpan.kt` (new) + `voiceinput-shared/src/test/.../speech/UndoSpanTest.kt` (new)

**Estimated scope:** Medium (4–5 files)

---

### Task 5 ✅ (code done 2026-12-12; phone check at Checkpoint 2): Emoji key opens emoji and returns to the panel

**Description:** Emoji opens the existing emoji window. While the voice-only setting is on, closing the emoji window (back or close) reopens the panel instead of QWERTY. Emoji picked go into the field and come back to the panel in Ready with Send enabled.

**Acceptance criteria:**
- [ ] Emoji key → emoji window; pick two emoji → both in the field.
- [ ] Back from the emoji window → panel, not QWERTY; Send is enabled.
- [ ] With the setting off, closing the emoji window still returns to QWERTY.

**Verification:**
- [x] Build succeeds: `./gradlew assembleUnstableDebug`
- [ ] Manual check: the three cases above

**Dependencies:** Task 3 (Send state after emoji)

**Files likely touched:**
- `uix/actions/VoiceOnlyPanel.kt`
- `uix/UixManager.kt` (return-to-panel rule after a window closes)

**Estimated scope:** Small (2 files)

---

### Task 6 ✅ (code done 2026-12-12; phone check at Checkpoint 2): Mic key on QWERTY brings the panel back

**Description:** After the Keyboard key, the user is on QWERTY for the current field. While the setting is on, `ActionRegistry.getActionOverride` maps the action bar's mic key (`VoiceInputAction`) to the panel action instead of the normal voice window, and the next field focus opens the panel again. `UixManager.activateInternalVoiceIME()` skips overrides on purpose; leave it opening the normal window.

**Acceptance criteria:**
- [ ] Keyboard key → QWERTY → mic key → panel.
- [ ] Keyboard key → QWERTY → switch to another field → panel.
- [ ] Setting off: the mic key opens the normal voice window as today.

**Verification:**
- [x] Build succeeds: `./gradlew assembleUnstableDebug`
- [ ] Manual check: the three cases above

**Dependencies:** Task 1

**Files likely touched:**
- `uix/actions/Registry.kt` (`getActionOverride`)
- `uix/UixManager.kt` (remember "QWERTY for this field" until the next `inputStarted`)

**Estimated scope:** Small (2 files)

---

## Checkpoint 2 ✅ passed on a phone (2026-12-12): After Tasks 3–6
- [x] Unit tests pass, build is clean (99 tests)
- [x] Full loop on a device: dictate → undo → dictate → emoji → send
- [x] Send greys out on an empty field and while dictating; emoji returns to the panel by back arrow and ABC; Keyboard → QWERTY → mic reopens the panel; notes app Send adds a new line; setting off behaves as before
- [ ] Not reported yet: Undo in a field that already had text (only new text goes); dictate → Send → dictate → Undo in WhatsApp (only the second message's text goes)
- [x] Review with human before proceeding

---

## Phase 3: Low-vision legibility

### Task 7 ✅ (code done 2026-12-12; phone check at Checkpoint 3): Corner keys answer to their whole quadrant

**Description:** Add the pure `panelHitTarget(x, y, width, height, micRadius)` in `voiceinput-shared` and replace per-key click handlers with one pointer handler over the panel that routes taps through it. The mic circle wins over the quadrants.

**Acceptance criteria:**
- [ ] A tap anywhere in a quarter of the panel (outside the mic circle) triggers that corner's action.
- [ ] A tap inside the mic circle always goes to the mic, including near quadrant borders.
- [x] Unit tests cover the four corners, the centre, each border line and the mic edge.

**Verification:**
- [x] Tests pass: `./gradlew :voiceinput-shared:testDebugUnitTest`
- [ ] Manual check: tap near the middle of each quadrant edge and just outside the mic

**Dependencies:** Tasks 3–5

**Files likely touched:**
- `shared/speech/PanelHitTarget.kt` (new) + `voiceinput-shared/src/test/.../speech/PanelHitTargetTest.kt` (new)
- `uix/actions/VoiceOnlyPanel.kt`

**Estimated scope:** Small (3 files)

---

### Task 8 ✅ (code done 2026-12-12; phone check at Checkpoint 3): Labels, readable state text, clear disabled Send

**Description:** Add "Keyboard", "Emoji", "Undo", "Send" labels under the corner icons; move the status line (timer / word count) and hint text to the main text colour at a larger size; show disabled Send as an outline with a readable label instead of 30% opacity. Size the mic from the panel height so it fits short keyboards. No new colours.

**Acceptance criteria:**
- [ ] Every corner key shows its label; content descriptions match the labels.
- [ ] Hint and status text use the main text colour and are clearly larger than the design's 11–12.5 px.
- [ ] Disabled Send is distinguishable from enabled Send without relying on opacity, and its label stays readable.

**Verification:**
- [x] Build succeeds: `./gradlew assembleUnstableDebug`
- [ ] Manual check: screenshot at the smallest and largest keyboard height settings; compare layout with `docs/design/voice-keyboard-concepts/01-solo.html`

**Dependencies:** Task 7

**Files likely touched:**
- `uix/actions/VoiceOnlyPanel.kt`
- `java/res/values/strings-uix.xml`

**Estimated scope:** Small (2 files)

---

### Task 9 ✅ (code done 2026-12-12; phone check at Checkpoint 3): A sound and a vibration for each state

**Description:** Give start listening, stopped, undone and sent each a distinct vibration and sound, using `SoundPlayer` (start/cancel sounds exist; add what is missing) and the vibrator. Sounds follow the existing `ENABLE_SOUND` setting; also announce "Sent" / "Undone" through `manager.announce`.

**Acceptance criteria:**
- [ ] Each of the four events has a vibration that feels different from the others.
- [ ] With sound on, each event plays a sound; with `ENABLE_SOUND` off, none do.
- [ ] Undo and Send are announced for accessibility services.

**Verification:**
- [x] Build succeeds: `./gradlew assembleUnstableDebug`
- [ ] Manual check: eyes closed, run dictate → undo → dictate → send and name each event from feel and sound

**Dependencies:** Tasks 3–4

**Files likely touched:**
- `uix/actions/VoiceOnlyPanel.kt`
- `shared/SoundPlayer.kt` (+ new sound resources if needed)

**Estimated scope:** Small–Medium (2–4 files)

---

## Checkpoint 3 (phone, 2026-12-12): passed in part
- [x] Quarter taps hit the right key and ripple; the mic answers only inside its circle
- [x] Outlined (disabled) Send is easy to tell from enabled Send
- [x] Eyes closed: dictate → Undo → dictate → Send named from feel and sound
- [x] Undo in a field that already had text removes only the new text
- [ ] Send's quarter is too big (accidental Sends) → Task 11
- [ ] Tapping the hint presses Undo or Send → Task 11
- [ ] Silence after speaking feels broken; Solo's listening animation is missing → Task 12
- [ ] Emoji opens a blank list the first time (also on a friend's phone) → Task 10
- [ ] "Press Enter when dictation ends" does nothing in the panel → Task 13
- [ ] The QWERTY mic should open the panel already dictating → Task 14

---

## Phase 4: Fixes from the phone test (Checkpoint 3)

### Task 10 ✅ (code done 2026-12-12; phone check at Checkpoint 4): Emoji opens a blank list the first time
**Cause:** the emoji window takes its height from the letter keys' measured height, which is never set while the voice-only panel has been showing since the keyboard started; the body was 0 px high under the title bar. Fixed in `LatinIME.getInputViewHeight()` by falling back to the computed keyboard height.
**Description:** The first emoji open after the keyboard starts shows a blank list (seen on two phones). Find the cause before fixing: whether the list never loads or loads but doesn't lay out, and whether it also happens from the action bar with voice-only off.
**Acceptance criteria:**
- [ ] The first open after a force-stop shows emoji, from the panel and from the action bar
- [ ] While the list is loading, something visible says so (never a silent blank)
**Verification:** build; on the phone: force-stop the keyboard, open emoji from the panel, then from the action bar
**Files likely touched:** `uix/actions/EmojiAction.kt`

### Task 11 ✅ (code done 2026-12-12; phone check at Checkpoint 4): Smaller Undo and Send areas; the hint dictates
**Description:** The top quarters stay whole (Keyboard, Emoji). Undo and Send answer only to a padded box around the key and its label, with a dead gap around it; the rest of the bottom half, the hint included, goes to the mic. Box size is one tunable value taken from `voicePanelLayout`.
**Acceptance criteria:**
- [ ] A tap on the hint starts or finishes dictation
- [ ] Undo and Send fire only inside their box; taps in the gap do nothing
- [ ] Tests rewritten first for the new rule (top quarters, mic circle, bottom boxes, gap, hint)
**Verification:** `./gradlew :voiceinput-shared:testDebugUnitTest`; phone: count accidental Sends
**Files likely touched:** `shared/speech/PanelHitTarget.kt` + test, `uix/actions/VoiceOnlyPanel.kt`

### Task 12 ✅ (code done 2026-12-12; phone check at Checkpoint 4): Listening animation, a processing state, a cue when recording stops
**Description:** Port Solo's listening look (three rings around the mic, the middle one breathing, the mic glowing, the status line fading), driven by the voice level if the recognizer exposes it. Add a distinct visible processing indicator for the wait between speaking and the text landing, and a vibration and sound when recording stops.
**Acceptance criteria:**
- [ ] Listening is visibly alive and reacts to speech
- [ ] Processing looks different from listening and from ready
- [ ] Recording stopped has its own cue, distinct from the other five
**Verification:** tests for the new cue; phone: dictate and watch and feel the hand-off
**Files likely touched:** `uix/actions/VoiceOnlyPanel.kt`, `shared/speech/VoicePanelFeedback.kt` + test, maybe `RecognizerView.kt`

### Task 13 ✅ (code done 2026-12-12; phone check at Checkpoint 4): "Press Enter when dictation ends" works in the panel
**Description:** Reverses the earlier "auto-Enter off in the panel" decision. With the setting on, when words land the panel sends through its own Send path, so the Undo anchor, Ready state and a single Sent cue follow.
**Acceptance criteria:**
- [ ] Setting on: dictation ends → message sent, one Sent cue, panel Ready
- [ ] Setting off: unchanged (text waits for Send)
- [ ] The normal mic window's auto-Enter is unchanged
**Verification:** build; phone in WhatsApp and a notes app with the setting on and off
**Files likely touched:** `uix/actions/VoiceOnlyPanel.kt`

### Task 14 ✅ (code done 2026-12-12; phone check at Checkpoint 4): The QWERTY mic opens the panel already dictating
**Description:** A one-shot flag set only where the mic key resolves to the panel starts a dictation as the panel opens. Auto-open on a field, hide/re-show and the emoji return still open in Ready.
**Acceptance criteria:**
- [ ] Keyboard key → QWERTY → mic: panel opens listening
- [ ] Field focus, re-show and emoji return open in Ready
**Verification:** build; phone
**Files likely touched:** `uix/actions/Registry.kt` or `UixManager.kt`, `uix/actions/VoiceOnlyPanel.kt`

---

## Checkpoint 4 (phone, 2026-12-12): passed except the animation
- [x] Emoji after a force-stop, from the panel without visiting QWERTY: grid fills the window, also on reopen
- [x] The hint starts dictation; fewer accidental Sends; the dead strip does nothing
- [x] "Press Enter when dictation ends" on: WhatsApp message goes out with one Sent cue; off: waits for Send
- [x] Keyboard → QWERTY → mic opens the panel listening; field focus and emoji return open in Ready
- [ ] Listening/processing animation is far behind the HTML design → Task 15
- [x] Unit tests pass (175); build is clean

### Task 15 ✅ (code done 2026-12-12; phone check at Checkpoint 5): Bring the listening and processing animation up to the HTML design
**Description:** The phone retest found the Compose animation much weaker than Solo's HTML. Match the design's mic fill and depth, ring weight and timing, and easing more closely; keep the voice reaction and a processing look.
**Verification:** build; side-by-side with `docs/design/voice-keyboard-concepts/01-solo.html` on the phone

## Checkpoint 5: Complete
- [x] Animation retest on the phone (2026-12-12): close to the HTML
- [ ] Partial-sight user test
- [ ] The spec's assumption tests run with a partial-sight user: can they read the field to review? mis-tap count in 5 minutes? state known with sound off? does silence auto-stop cut them off?
- [ ] Ready for review
