---
status: accepted
date: 2026-12-30
amends: 0075 §4 (the terminal opens in its command's card), 0078 §12 and the checklist's lines (steps are cards), 0080 §5 (no window in the dots)
---

# The Assistant is a chat, and colour says what a step did

The developer, 2026-12-30: only the user's messages had bubbles, the face "takes up way too much screen space once
users begin a conversation", and a command that did something dangerous looked like any other. They chose this from
three working mock-ups.

## Decision

1. **Both sides speak in bubbles.** The answer's words, its steps and the user's messages stand on grounds of their own;
   what is one answer stands close together, and its outer corners are the round ones. This ends "no box" for steps
   (0078 §12): in a chat where every message has a ground, a bare line is the odd one.
2. **The face is large only on an empty page.** In a chat it is small and stands at the end of it: the sign that an
   answer is being written, then the first thing in the row under the answer, then the button back to the newest when
   that is out of view.
3. **A step's ground says what it did** (`AssistantStepLook`): grey looked, blue made something, amber changed what was
   the user's, red lost something. The colour comes from the same judgement that decides whether a step asks (`Risk`).
   No words on the card say it: "just a red will be enough" (the developer). TalkBack says it, and the icon differs,
   so colour is never alone. A red step stays in view when the others fold, and the fold has a mark for each step in
   its colour.
4. **A question is the card it will become.** It stands in the field in its step's colour, with Run in red where
   something is lost, and moves up into the chat once it is answered. The phone ticks once when a question comes while
   the page is in front.
5. **The terminal opens in its command's card**, on the same ground, and scrolls with the chat. It no longer stands
   over the face, so reading on does not close it.
6. **How it moves** (`AssistantThreadRide`). The end holds: what is new stands at its final place at once, and what is
   over it moves up to make room. Who reads further up is not moved. A message comes out of the field, the face from
   where it was, a question from the field. Only one thing turns or pulses at a time. With animations off, everything
   is in its place at once.
7. **It runs as a step of the frame pipeline** (`FrameStep.ASSISTANT_THREAD`), after the frame's layout: rows are laid
   out where they end up, and drawn on their way there. RecyclerView's own item animations are off, since they start
   again with each word of an answer that is still being written.

## Rejected

- **A face that watches from behind the chat**, and **one timeline with no bubbles**: the other two mock-ups.
- **A word on the card** ("Hard to undo"): one more line on every such card for what the red says already.
- **The dots flowing round the terminal like water**: they needed the room over the chat that the face had.
