---
status: accepted
date: 2026-12-30
amends: 0090 §2 (no small face at the chat's end), §3 (making something has no colour of its own; a job is one card), §6 (the end no longer holds)
---

# The page holds what was said, the field says what the Assistant is doing

The developer asked for a review of the chat with fresh eyes, and of the row under an answer said: "i dont like the
bottom row with the face and the copy share buttons". Used on a phone, the chat also showed tables as bars and dashes, a
failed command that looked like one that worked, and long answers that ended with their start two screens up. They
chose all of the following from drawings over real screens.

## Decision

1. **An answer ends on its last line.** The time, Copy and a menu stand beside the last words, and take a line of their
   own only where that one is full. No row under it. An answer still being written has none of them.
2. **The face stands in the field**, "Soft": two upright rounded eyes and a small smile, and three dots for the mouth
   while it works. The large face on the empty page has the same shape and shrinks into the field with the first message.
   From start to end the field's line has the face, the text, the time, the clip while the keyboard is up, the model's name
   where five letters of it fit, and the round button. While an answer is written the empty field says "2 of 5" and the
   step from its checklist, or "Thinking"; a tap opens the checklist over the field, or what it thinks in the chat, and
   the next tap is for writing. Commands say nothing there: their card does. Over a question of its own the
   line says "Waits for you". The face frowns for as long as an error stands.
3. **What was done for an answer is one card.** Its title says what came of it, with how many steps failed; a running
   command shows its newest line; a change has its colours and can be put back. While it works the card shows its last
   three steps, and every agent that is not done, whatever its place; at the end it folds to its title. Putting back
   exchanges the file with a kept copy, so what stood there is kept in its turn and "Apply" brings it back, also what
   the user wrote since. Kept are files the app's own agent changed, up to 512 KB each and 50 for a chat; a file it made
   has nothing to go back to, and other agents write theirs by themselves.
4. **Colour is for what is the user's.** Amber changed it, red lost it. Making something new is grey with a plus: blue was
   the user's own bubble, and most steps wore it.
5. **An answer is read from its start.** Sending puts the phone's keyboard down, and the question goes to the page's top
   with the room under it for its answer; it stays there while that comes in, and until the user scrolls. The end is
   followed only by who went there. Questions asked one right after the other stand as one, and of more than three tenths
   of the screen, a pasted log, the last of it shows. A chat that is opened stands the same way where what came after its
   last question fills the page, and else at its end. Further down the question is one line at the top, and a tap goes to
   it. Holding the arrow that goes to the end lists the chat's questions. While the user reads down, with more than 160 dp
   to come, the Dock folds to its field; reading up, the end, another chat and leaving the page bring its rows back. It
   stays whole beside the page, and for who explores the screen by touch. As the page gets taller or shorter, the line at
   its top holds.
6. **A choice the Assistant asks for opens over the field**, as a command's question does: the question, and two to six
   answers to tap, each with a line on what it means where the model gives one. The empty field says "Or say it yourself"
   and its button is the microphone; what is sent then is the answer. So the stop is a small sign beside the question.
   The answer waits as long as the user takes. Afterwards the question stands in the answer's words and what was tapped in
   a bubble of the user's, though not in the list of their questions; a choice nobody made is a question with no reply.
   The Dock's card has the same answers; the Chats list and the notification have the question, and lead to the chat. The
   model has a tool for it, `ask_user`, and is told not to use it for permission.
7. **Files are things.** One an answer made stands in its bubble under the words: name, how many lines, and a terminal sign
   that goes to its folder, to a prompt that stands there already or a new one. Three, and the rest behind one row. A file
   that was there before is not listed; it opens from its step, beside "Put back". A path in an answer is a link when that
   file is there and an app can be given it (home, the programs' folder, shared storage), looked up where the chat works,
   once the answer is written. A tap opens the file in the user's app for it,
   which may write to it; what is text goes as text, since few editors ask for a script's or a list's own type. Only files
   the Assistant's own tools wrote are known, not what a command or another agent left.
8. **A command in an answer is one row**: all of it to be read, a button that types it in a terminal, and Copy. It is
   typed at the prompt of the terminal the user looked at last, or in a new one when a program runs there, and never
   entered: a model can be wrong, and Enter is the user's. A shell that would take several lines as entered gets none
   of them; they are copied. Longer code keeps a row for its language and scrolls sideways.
9. **Code has the terminal's colours**, moved to where they read on the bubble. `AssistantCodeInk` reads characters, not
   languages, and leaves what it does not know in the colour of the words.
10. **One menu for an answer**, held or from its dots: Copy, Select text, Ask about this, Try again, Share this answer,
    Export the chat, New chat from here, and at its foot how long it thought (a tap shows the thoughts) and how fast it
    wrote. Select text marks the block that was held, with the phone's own handles, and the phone's toolbar has "Ask about
    this" too. That puts the words over the question as a quote, cut at 280 characters.
11. **A delete says how much goes** ("14 files, 310 MB"), an error is one row, an old chat has a line over the first
    question of each day (none in a chat all of today), and the dots stay on the empty page. `Removal` counts only for a plain `rm` whose paths can be read off the command; where only
    a shell could tell, or counting takes over 300 ms, the question has no number and never a guess.

## Rejected

- **Nothing at all under an answer**, with everything behind a hold: nobody would know that they can copy.
- **Buttons for what fits the answer** ("Open greet.py", "Run it"): a row again.
- **Folders as links**: Android has no app that all phones open one with, and the terminal sign goes there.
- **The faces Round and Cursor, and none**: Round is many apps' face, Cursor is stern and has no room for moods, and
  without one a failure has no expression.
