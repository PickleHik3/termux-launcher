---
status: accepted
date: 2026-12-30
---

# The page holds what was said, the field says what the Assistant is doing

## Decision

1. **An answer ends on its last line.** The time, Copy and a menu stand beside the last words. No row under it, and none of them while it is being written.
2. **The field says what the answer is at**: the step from its checklist, or that it thinks. A tap opens the checklist. Commands say nothing there: their card does.
3. **What was done for an answer is one card** (`AssistantWork`), folded to a title that says what came of it, and how many steps failed. All it changed is one view, each file with its lines and the way back. Putting back exchanges the file with a kept copy, so it can be applied again. Kept are files the app's own agent changed, up to
   512 KB each and 50 for a chat.
4. **The colours of steps** are [0090](0090-the-assistant-is-a-chat-and-colour-says-what-a-step-did.md)'s.
5. **An answer is read from its start.** Sending puts the keyboard down, and the question goes to the page's top with the room under it for its answer. The end is followed only by who went there. A chat that is opened stands the same way, and further down the question is one line at the top. Holding the arrow that goes to the end lists the chat's questions. While the user reads down, the Dock folds to its field; reading up or reaching the end brings its rows back. It stays whole for who explores the screen by touch.
6. **A choice the Assistant asks for opens over the field**: the question and two to six answers to tap. What is typed instead is the answer too. It waits as long as the user takes. The model has `ask_user` for it and is told not to use it for permission.
7. **Files are things.** One an answer made stands under its words, with a sign that goes to its folder in a terminal. A path in an answer is a link when the file is there and an app can be given it. Only files the Assistant's own tools wrote are known.
8. **A command in an answer is one row**, with a button that types it in a terminal and never enters it: a model can be wrong, and Enter is the user's.
9. **Code has the terminal's colours**, moved to where they read on the bubble (`AssistantCodeInk`).
10. **One menu for an answer**, held or from its dots, has all there is: copying, selecting, asking about it, trying again, sharing, exporting and going on in a new chat.
11. **A delete says how much goes** ("14 files, 310 MB"), and only where that can be read off a plain `rm`. Else the question has no number, and never a guess.

## Rejected

- **Nothing at all under an answer**: nobody would know that they can copy.
- **Buttons for what fits the answer** ("Run it"): a row again.
- **Folders as links**: Android has no app that all phones open one with.
