---
status: accepted
date: 2026-12-30
---

# The Assistant is a chat, and colour says what a step did

## Decision

1. **On its page both sides speak in bubbles**, and what is one answer stands close together. In the Dock the chat is text ([0099](0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md)).
2. **Colour is for what is the user's** (`AssistantStepLook`): amber changed it, red lost it. Looking, and making something new, are grey. The colour comes from the same judgement that decides whether a step asks. No words on the card say it. TalkBack does, and the icon differs, so colour is never alone.
3. **A question is the card it will become.** It stands in the field in its step's colour, with Run in red where something is lost, and moves into the chat once answered. It is the icon, the command and one row of buttons. A line stands over the command only where it names a place: one of the user's terminals, a Workspace.
4. **The terminal opens in its command's card** and scrolls with the chat.
5. **What is new stands at its final place at once**, and the rest moves to make room (`AssistantThreadRide`). Who reads further up is not moved. Only one thing turns or pulses at a time.
6. **It runs as a step of the frame pipeline** (`FrameStep.ASSISTANT_THREAD`), after the frame's layout. RecyclerView's own item animations are off, because they start again with each word of an answer.

## Rejected

- **A word on the card** ("Hard to undo"): one more line for what the red says already.
- **Icons beside the command as answers**: two of three answers without words.
