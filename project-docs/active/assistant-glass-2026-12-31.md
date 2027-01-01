# The Assistant in glass (picked 2026-12-31)

The drawings are `.lavish/assistant-glass/index.html` in the main checkout (gitignored). The developer picked: the glass
design; in a Workspace everything happens in the Dock; the icon is a cursor which **turns** while it works; bubbles on the
page and plain text in the Dock; "Build it like this". On 1 January they had it merged with the other waiting branches.

## What it has to be

**The icon.** One bar, a terminal's cursor. At rest upright; at work it turns in place, an eighth at a time with a short
hold (one half turn in 2.4 s); `!` when it needs the user (amber, red when something is lost); a check when done; a cross
when it failed. With motion off, work is the bar at a slant. No face anywhere, no sheet of dots; "Moods on the face" goes.

**Its page.** No frame: the blurred wallpaper under a scrim. The cursor large in the middle of an empty page, with the
question in the serif. At the foot, floating pieces in the Look's own plate: a row of the folder and the model (then what
else the chat has, then the user's own buttons, scrolling sideways), and under it the round Chats button and the field
with +, the words and one round button. The field turns into the job (sign, step, what it says, "4 of 5", Stop), into the
question (command, what is lost, Stop, the three answers), and into the cards, which grow out of their button.

**A Workspace, Home and a Linux app.** Nothing runs: the Dock as the user left it. Work: one more line on top of the Dock
(sign, step, "4 of 5", Stop), also while typing, when the Dock stands on the keyboard. A question opens there. An end says
how it went until it was looked at. A tap on the line opens the chat inside the Dock's glass as plain text, the question
in the serif, with the page's own foot under it; a tap on the place above it makes it a line again; one button opens the
page. Called (the Dock's Assistant button, a key, Search, Android's assistant gesture) the Dock turns into the field, with
the chip "This screen". Nothing floats over the terminal.

**Another app.** Stop with a line round it that fills with each step. The notification wears the cursor.

**All changes** of an answer in one view: each file a card, an arrow puts it back.

**The model card** has Thinking, over the list: the list has its search at the foot since every model stands in it (ADR
0098). The slider has the levels the model itself has.

**Stays:** Don't run, Run, Always allow; red for what is lost; folders as paths; the number on Chats; no Run in a
notification; every swipe on the Dock; the user's own buttons on the page's Dock.

## How

- The Dock's field slot (`PageDock`, `DockFieldHolder`) takes the line, the question and the chat for every place, not the
  Assistant's kind alone. The Dock grows by it and the Workspaces get what is left.
- The page's one view is lent to the place in front, inside the Dock's own glass.
- `feat/assistant-on-dock` was dropped by the developer: this branch does not stand on it and holds none of its commits.
  A single piece may be taken by hand where this design needs that very thing; each is listed under Taken.
- The page's pieces wear `PageDock.plate()`, so they follow the Look and an effect's case. No blur of their own: under
  them is the page's blurred ground, and the chat fades out above them.

## Steps

- [x] A. Calling it over a place: the Dock button, a key, Search, Android's assistant gesture
- [x] B. The cursor, and the face gone
- [x] C. The line and the question in every Dock
- [x] D. The page: ground, foot, cards
- [x] E. The chat inside the Dock's glass
- [x] F. The thread, and all changes
- [x] G. Another app, the notification, the share icon, the setting that goes
- [x] H. Docs, translations, decision record, tests, emulator in dark and light
- [x] I. The Dock's widget at every size (ADR 0099, point 11). Pictures of all sizes and states:
      `gradle-slot :app:testDebugUnitTest -Preports.renders --tests '*DockAssistantRenderTest'`

What the turning cursor costs, on the HTC in a Workspace with the line on the Dock: at the screen's own rate (54 frames a
second came of it) 66% of one core, with the limit of 30 it has now 42%; at rest under 3%. The version before it, where
nothing on that Dock moved, took 4%. Nearly all of it is the launcher's whole window drawn anew for each frame, not the
cursor.

## Taken from feat/assistant-on-dock

By hand, single pieces, none of its commits:

- the wall lends its Assistant page to another place and takes it back (`PaneWallController`)
- what the terminals in sight show, for the question of a call: `AssistantSeen`, `AssistantSight`,
  `TilingDesktop.InSight`; and whether a model takes pictures, `AssistantEngine.seesPictures`
- Android's assistant gesture: `AssistantCallActivity`, `AssistantEntry.ACTION_CALL_ASSISTANT`, the manifest entry
- the action `assistant.call` with its names and search words in six languages, and its place in the action list, the keys
  and the guide
- how the controller begins and ends a call, and takes the shared screen back where nothing was asked
- step 10 of the Back order

## Other than drawn

- Stop over another app stays at the top. At the lower right it lies over that app's own Send and add buttons.
- Under a step stands what its command printed last, and how long it has been at it until it prints something.
- Only a file that was there before has the arrow in All changes: a new one has nothing to go back to.
- Home's widgets make room for the line, and stay where they are as it opens into the chat.
- A side Dock has no line: a question opens in a card at the Dock's button, a call goes to the page.
- A command too long to read whole in the large widget, or a question with something to choose, opens over the Dock's rows.
- A page Dock with apps or a clock in it is drawn as it was, under the field.
