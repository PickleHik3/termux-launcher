# 05 Conversation

From the canvas "Conversation" frame. Wave-1 sheets 01.3 to 01.10 (waiting, streaming, finished,
markdown, stopped, error, cut-off, jump to latest) keep their layout, type and numbers; where the
canvas differs (bubble 78% and tint, 15 sp text) the canvas's type scale applies (decided 12-03). This sheet adds the face and
the card (`06`).

**Amended 12-03 (the bot, `10`):** the 35 x 27 mini beside "Thinking" is removed. The bot's band
stands above the thread in a conversation as in every state, and the thread scrolls in the room
below it.

## Where the face is

The header has **no face** (canvas: title, chip, New chat only). The bot is in its band under the
header, looking down at the thread (gaze (0, +1)); the band does not scroll, and the thread's top
edge is the band's bottom. The status row at the end of the thread is **text only**: "Thinking" 14
sp, onSurfaceVariant (the status line of wave-1 01.3; `assistant_status_thinking`, decided
12-03), with no face beside it. It exists while a request runs and is replaced by the answer's
first words. The control bar mark (`07`) mirrors the `FaceDirector` while a request runs, as
before.

## State to bot

| Chat state | Bot | Notes |
|---|---|---|
| Idle, finished chat | the mood's face, still | The bar mark parks on `READY` |
| 01.3 Waiting for the first word | one blink at Send; glances aside, up to 30 s (`10`, "Rest and motion" 4) | The Send impulse |
| 01.4 Streaming | gaze back to the thread; the mouth flaps gently while text arrives (`10`, "Speaking") | Ends on done, stop, error, off screen |
| Finished | one blink 0.3 s after; the reply's mood tag applies (`10`, "The mood tag"), then the Answer done impulse | |
| 01.7 Stopped | the glances stop; no impulse | The user's own choice; a cut-off tag is dropped and no mood applies |
| 01.8 Error | the Error impulse | Wave-1 error row and buttons unchanged |
| Card applied, no match | the card's impulses (`06`, `10`) | |
| Model unloaded under a chat | eyes closed (the asleep pose); the chip says it (wave-1 04) | |

Impulses add up in the chemistry; there is no "one reaction at a time" rule any more, since a
mood is a sum, not a clip. A page not active keeps taking impulses and shows the result on return,
with no replay (`10`, "Off screen").

Streaming appends at most once per frame (wave-1); the bot's frames are its own pipeline task and
never trigger a thread layout.

## Code

- `AssistantThreadAdapter`: the status item loses its `FaceView` mini and `bindFace`; it is a
  text row again.
- `AssistantPageController`: feeds `AppMoodEvents` into the `MoodEngine` and the request phase
  into `BotDirector` (waiting glances on, off); still feeds `FaceStateMapper` for the bar mark.

## Tests

`AssistantPageStatusRowTest` (or the thread test that pins the mini): the status row holds no
face. A controller test: Send, first word, done, error and stop give the impulses and glances in
the table. `AssistantChatViewTest` and `AssistantPageBackTest` stay green.
