# 08 Copy

User-facing text follows AGENTS.md: a short title and one sentence at most, no mechanism, no design
history. The redesign adds almost no text: the face speaks through the status line the page already
has. All strings go in `app/src/main/res/values/strings_assistant.xml`.

## Kept as is

"What can I help with?" (`assistant_empty_heading`), "Recent chats", "Ask anything", "Working on it",
"Thinking", "Responding", "Stopped", "Copy", "Share", "Try again", "Apply", "Applied", "Undo",
"Undone", "No matching setting", "Search Settings" and every other existing `assistant_*` string.

## New

The canvas labels every face as an image, "Assistant, <state>", so the face is spoken. Content
descriptions, one per state, plain nouns:

| Key | Text |
|---|---|
| `assistant_face_ready` | Assistant, ready |
| `assistant_face_listening` | Assistant, listening |
| `assistant_face_thinking` | Assistant, thinking |
| `assistant_face_answering` | Assistant, answering |
| `assistant_face_asleep` | Assistant, no model loaded |

`pleased` and `unsure` are brief reactions and are not announced.

Also new, from the canvas:

| Key | Text | Note |
|---|---|---|
| `assistant_card_not_now` | Not now | The card's second button (`06`) |
| `assistant_card_not_applied` | Not applied | Caption after Not now; the card stays in the thread (decided 12-03) |
| `assistant_idle_subline` | Runs on this phone. Nothing leaves it. | Shown only while the chosen model runs on the phone (decided 12-03) |
| `assistant_chip_on_phone` | on phone | The chip's Idle suffix (decided 12-03) |

The deferred quick-action tiles' labels ("Change a setting", "Find an app", "Summarize clipboard",
"Ask about this screen") are **not** added now.

## Tests

The existing string-mirror test pattern (a constant mirrored in strings_assistant.xml) needs no new
case. The contract scans for hard-coded strings must pass.
