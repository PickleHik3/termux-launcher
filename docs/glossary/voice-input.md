# Glossary: Dictation

Terms are alphabetical. `_Avoid_` lines list the words not to use for a term.

**×**:
The pill's discard: it stops listening if need be, throws the text away and closes. A sideways swipe
of the card is the same. It never means stop.
_Avoid_: close (on its own), bin (retired)

**Cleanup**:
The one pass a local chat model makes over the whole dictation once it pauses, at the level chosen in
Settings (Light or Polished; off by default). The panel marks what it changed, and the cleaned text
is what ✓ and Copy use; a refusal or an answer falls back to the text as heard. A dictated command
never goes to the model: command formatting handles it.
_Avoid_: polish (the setting's old name), rewrite, per-phrase cleanup

**Command formatting**:
The fixed, model-free rules that write a dictation starting with a command name as a command:
"L S dash La" becomes `ls -la`, "cd slash home" becomes `cd /home`. It runs whatever the length and
whether cleanup is on or off. The panel shows it like a cleanup, and undo takes it back.
_Avoid_: command cleanup, command rule (the model prompt's old rule)

**Dictation**:
One stretch of speech-to-text, from the voice key or the Dictation key until it pauses (a second tap,
the pill's pause, the silence timeout). What is said collects in the panel as heard; nothing is typed
while the user speaks.
The feature, its Settings page and its button carry the same name.
_Avoid_: voice typing, voice input, voice dictation (the names it had in different places until
2026-12-25), voice session

**Dictation key** (renamed 2026-12-25 from "Dictate key"):
`tool:voice.dictate` on the extra-keys row: starts or stops a dictation on any page, with the
keyboard up, down or not the launcher's.

**Dictation pill** (renamed 2026-11-30 from plain "Pill"; "pill" alone is now only a shape word):
The dictation card at the top right of the page viewport while a dictation is up: a strip (state,
a few words of detail, the handle, ×), then the panel. Same corner on every page until moved by
its strip. The screen stays on for as long as it is up (released after 3 minutes of untouched
waiting text, and at once when it closes or the app pauses).
_Avoid_: voice indicator, overlay, pill (alone)

**Dictation pill handle** (renamed 2026-11-30 from "Pill handle"):
The strip along the top of the dictation pill, with its short centred handle: dragged, it moves the
dictation pill anywhere in the page viewport, remembered per orientation beside the floating
keyboard's spot; a double tap puts it back in the top right corner. Placed low, the panel grows
upward.
_Avoid_: drag bar, grip (the floating keyboard's resize corner)

**Insert**:
✓: the dictation typed once where the keyboard would type on the page on screen, never with an
Enter. Where nothing takes typing, it copies instead.
_Avoid_: replace, swap (the retired in-place rewrite of the terminal line). The pane's rounded
"insert" under the Docked style is a different thing; say "the pane insert" there.

**Mic sensitivity**:
How readily quiet speech opens a phrase: Normal (the default) or High. It sets how far the audio
Silero judges is lifted to match the room, and the voiced time a phrase needs. High catches soft
speech and hears nearby talk and TVs more.
_Avoid_: gain, VAD threshold, microphone volume

**Panel**:
The dictation card's body under its strip, growing downward (upward when placed low): the
dictation's text (seven lines, the oldest scrolling off the top) over one row of controls: pause
with the waveform in it (resume once the microphone is closed), undo, Copy and Insert. It is where
the text waits until Copy or Insert is used. Text as heard is italic in the secondary colour;
cleaned text is upright in the primary one.
_Avoid_: transcript view, preview

**Pause / resume**:
Pause stops listening: the phrases still transcribing arrive, then the cleanup runs on its own.
Resume listens again and carries on the same text; the next pause cleans all of it. The voice key
and the Dictation key do the same (start, pause, resume).
_Avoid_: stop (the × is not a stop)

**Undo**:
The panel's icon that puts the cleaned (or formatted) text back to what went into the cleanup: the
text as heard, or as carried on from. It turns into redo. It is only there while there is a cleanup
to take back.
_Avoid_: raw toggle, long-press (retired)
