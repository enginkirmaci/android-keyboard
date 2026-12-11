# Voice keyboard concepts

The design export for a voice-only keyboard panel (an accessibility option): no letter keys, one large microphone in the middle, four helper keys in the corners. `brief.md`, `DESIGN-HANDOFF.md` and `DESIGN-MANIFEST.json` come from the export unchanged.

## Chosen direction: Solo

`01-solo.html` is the chosen design. Its corner keys were remapped from the export (`00-overview.html`, `02-deck.html` and `03-halo.html` are kept as exported, for comparison):

| Corner | Icon | Action |
|---|---|---|
| Top left | Keyboard | Switches back to the app's QWERTY keyboard. |
| Top right | Emoji | Opens the emoji menu to send an emoji. |
| Bottom left | Undo | Takes back the whole dictated text. |
| Bottom right | Send | Sends the confirmed text. |

The mic, the status line (timer / word count), the hint text, the pulse rings and all tokens are unchanged. Send keeps the export's state treatment: dimmed while ready and while listening, accent once there is text to send (the Review state).

What this replaces from the export: the language pill (top right) and the Cancel ✕ (bottom left) are gone; the ✓ Finish key became Send.

## Mapping to the keyboard's code

- Undo: the existing take-back-last-dictation behaviour (`fix(voiceinput): let the undo key take back a dictation`).
- Send: the editor action already used by auto-Enter (`fix(voiceinput): send the editor action instead of a bare Enter`).
- Keyboard: return to the normal layout.
- Emoji: the keyboard's existing emoji menu.
