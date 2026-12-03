# 05 Conversation

A chat with at least one message. Wave-1 sheets 01.3 to 01.10 (waiting, streaming, finished,
markdown, stopped, error, cut-off, jump to latest) keep their layout, type and numbers. This sheet
adds only the face.

## Where the face is

The hero is gone once a message exists: the thread owns the page. The header mini (see `07`) is the
face for the whole conversation. A 9x7 mark is enough; nothing in the thread is displaced.

## State to face

| Chat state (wave-1) | Face | Notes |
|---|---|---|
| Finished answer, idle | `READY`, idle blink only (no glance in the mini) | Holds still. |
| 01.3 Waiting for the first word ("Working on it") | `THINKING` loop | Starts at Send, with a 0.82 s `ready_to_thinking` morph. |
| 01.4 Streaming | `THINKING` to `ANSWERING` (0.8 s morph on the first word) loop | Loop ends on stop or finish. |
| Finished | `ANSWERING` to `READY` (0.7 s) | Actions row fades in over 170 ms (wave-1, unchanged). |
| 01.7 Stopped | `READY` | No reaction; stopping is the user's choice. |
| 01.8 Error (timeout, model stopped) | `UNSURE` reaction (1.85 s), then `READY` | Wave-1 error row and its buttons unchanged. |
| 01.9 Cut-off notice | `READY` | |
| Model unloaded under a chat | `ASLEEP` still frame, `doze` morph | Wave-1 04. |
| Chat opened from Chats or a recent card | `READY` | No reaction on open. |

At most one reaction at a time; a reaction in progress is replaced, not queued. If the page is not
active when the state changes, the director records the state and shows its canonical frame on
return, with no replay of what was missed.

Streaming appends at most once per frame (wave-1 rule); the face's frame callback is a separate
`postOnAnimation` token and never triggers a layout of the thread.

## Code

- `AssistantPageController`: it already receives engine status (`AssistantEngine`,
  `AssistantModelStatus`, `AssistantRows`); add `FaceStateMapper` (pure, new file) mapping
  `(requestPhase, hasError, modelStatus)` to a `FaceState` and a one-shot `Reaction`.
- `AssistantChatView`: header mini, see `07`.
- `AssistantThreadAdapter`: no face; no row type changes.

## Tests

`FaceStateMapperTest` (pure): every row above as a case, including error to UNSURE then READY,
stop to READY with no reaction, model unload to ASLEEP; two quick events (finish then error) leave
one reaction. `AssistantPageBackTest` and `AssistantChatViewTest` stay green unchanged.
