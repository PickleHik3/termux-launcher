# 05 Conversation

From the canvas "Conversation" frame. Wave-1 sheets 01.3 to 01.10 (waiting, streaming, finished,
markdown, stopped, error, cut-off, jump to latest) keep their layout, type and numbers; where the
canvas differs (bubble 78% and tint, 15 sp text) the canvas's type scale applies (decided 12-03). This sheet adds the face and
the card (`06`).

## Where the face is

The hero is gone once a message exists. The header has **no face** in a conversation (canvas: title,
chip, New chat only). The face is a 35 x 27 mini (`THINKING`, dot 3, gap 1) at the end of the thread,
left of the status text, in a row with 10 gap: "Thinking" 14 sp, onSurfaceVariant (the status line
of wave-1 01.3; text is "Thinking", `assistant_status_thinking`, decided 12-03). The row exists while a request runs and is replaced by the
answer's first words; at rest in a finished chat there is no face on the page. The control bar mark
(`07`) is the only face then; it mirrors the director while a request runs.

## State to face

| Chat state | Face | Notes |
|---|---|---|
| Idle, finished chat | none on the page | The bar mark parks on `READY` |
| 01.3 Waiting for the first word | mini `THINKING` loop in the status row | Starts at Send with the 0.82 s `ready_to_thinking` morph |
| 01.4 Streaming | the row goes: face and status are replaced by the growing answer | The mini does not follow the text; no `ANSWERING` loop on the page |
| Finished | nothing | |
| 01.7 Stopped | nothing | The user's own choice |
| 01.8 Error | status row shows mini `UNSURE` (1.85 s), then the row is removed | Wave-1 error row and buttons unchanged |
| Card applied, no match | `PLEASED` / `UNSURE` on the status row's mini (`06`) | |
| Model unloaded under a chat | none; the chip says it (wave-1 04) | |

At most one reaction; a reaction in progress is replaced, not queued. A page not active records the
state and shows its canonical frame on return, with no replay.

`ANSWERING` (mouth moving with each phrase) is built in the model (`01`) and kept for spoken
answers when voice output exists; no slice uses it on the page now.

Streaming appends at most once per frame (wave-1); the face's frame callback is a separate
`postOnAnimation` token and never triggers a thread layout. The status row is an item the thread
already has (`AssistantThreadAdapter`); the face is a view in that item.

## Code

- `AssistantThreadAdapter`: the status item's view gains the `FaceView` (mini); it joins the
  director when bound and leaves it when recycled.
- `AssistantPageController`: feeds `FaceStateMapper` (pure, new) with
  `(requestPhase, hasError, modelStatus)`.

## Tests

`FaceStateMapperTest`: every row above, including error to UNSURE then removal, stop to nothing,
two quick events leave one reaction. `AssistantChatViewTest` and `AssistantPageBackTest` stay green.
A thread test: binding then recycling the status item leaves no pending frame callback.
