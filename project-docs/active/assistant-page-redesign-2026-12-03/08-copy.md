# 08 Copy

User-facing text follows AGENTS.md: a short title and one sentence at most, no mechanism, no design
history. The redesign adds almost no text: the face speaks through the status line the page already
has. All strings go in `app/src/main/res/values/strings_assistant.xml`.

## Kept as is

"What can I help with?" (`assistant_empty_heading`), "Recent chats", "Ask anything", "Working on it",
"Thinking", "Responding", "Stopped", "Copy", "Share", "Try again", "Apply", "Applied", "Undo",
"Undone", "No matching setting", "Search Settings" and every other existing `assistant_*` string.

## New

Only if open question 7 says the face is spoken to accessibility. Content descriptions, one per
state, plain nouns:

| Key | Text |
|---|---|
| `assistant_face_ready` | Assistant, ready |
| `assistant_face_listening` | Assistant, listening |
| `assistant_face_thinking` | Assistant, thinking |
| `assistant_face_answering` | Assistant, answering |
| `assistant_face_asleep` | Assistant, no model loaded |

`pleased` and `unsure` are brief reactions and are not announced. Nothing else is new; the
deferred quick-action tiles' labels ("Find an app", "Summarize clipboard", "Ask about this screen")
are **not** added now.

## Tests

The existing string-mirror test pattern (a constant mirrored in strings_assistant.xml) needs no new
case. The contract scans for hard-coded strings must pass.
