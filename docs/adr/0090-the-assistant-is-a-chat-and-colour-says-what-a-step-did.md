---
status: accepted
date: 2026-12-30
amends: 0075 §2 (the card no longer says where the output goes) and §4 (the terminal opens in its command's card), 0078 §12 and the checklist's lines (steps are cards), 0080 §5 (no window in the dots)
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
   It stands on a bubble like the answer's: over a bright wallpaper seen through clear glass the face and "Thinking"
   were lost. The bubble holds the words beside the face while an answer is written, and the face alone after that. It
   belongs to the face (`AssistantChatFace`) and is drawn under the rows, so there is one of it, and it goes where the
   face goes.
3. **A step's ground says what it did** (`AssistantStepLook`): grey looked, blue made something, amber changed what was
   the user's, red lost something. The colour comes from the same judgement that decides whether a step asks (`Risk`).
   No words on the card say it: "just a red will be enough" (the developer). TalkBack says it, and the icon differs,
   so colour is never alone. A red step stays in view when the others fold, and the fold has a mark for each step in
   its colour.
   One that was not run has the answer's own ground, and its colour at the edge alone: the edge says that nothing
   happened, the ground keeps it readable over any wallpaper.
4. **A question is the card it will become.** It stands in the field in its step's colour, with Run in red where
   something is lost, and moves up into the chat once it is answered. The phone ticks once when a question comes while
   the page is in front.
   It is the icon, the command and one row of joined buttons, less than half of what it was: "i absolutely do not like
   wasted rows" (the developer). "Run this command?" is what the buttons ask already, and that a command's output
   goes to the model is in the guide. A line stands over the command only where it names a place: one of the user's
   terminals, a Workspace. Only whether another app may be used (0087) is asked with who gets to see its screen: that
   is what the yes is for. TalkBack says the question. "Always allow" is the answer for the whole chat; how long it
   holds has not changed (0075 §2).
5. **The terminal opens in its command's card**, on the same ground, and scrolls with the chat. It no longer stands
   over the face, so reading on does not close it.
6. **How it moves** (`AssistantThreadRide`; seen on a phone at 90 frames a second). The end holds: what is new stands at its final place at once, and what is
   over it moves up to make room. Who reads further up is not moved. A message comes out of the field, the face from
   where it was, a question from the field. Where a question opens while the keyboard goes, the Dock takes the room the
   keyboard leaves, from the height it is drawn at. A first frame that comes late skips none of the way. Only one thing turns or pulses at a time. With animations off, everything
   is in its place at once.
7. **It runs as a step of the frame pipeline** (`FrameStep.ASSISTANT_THREAD`), after the frame's layout: rows are laid
   out where they end up, and drawn on their way there. RecyclerView's own item animations are off, since they start
   again with each word of an answer that is still being written.

## Rejected

- **A face that watches from behind the chat**, and **one timeline with no bubbles**: the other two mock-ups.
- **Answers as icons beside the command**, one row in all: two of three answers without words, and a narrow column for
  the command.
- **A word on the card** ("Hard to undo"): one more line on every such card for what the red says already.
- **The dots flowing round the terminal like water**: they needed the room over the chat that the face had.
