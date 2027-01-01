---
status: accepted
date: 2026-12-31
amends: 0073 (a swipe on the Dock moves, but not while a chat is open in it), 0079 (the field stands free where the Dock under it only has buttons), 0085 (one card holds every chat), 0087 (Stop has a line round it), 0090 §2 (no face), 0092 §2 and §3 (the field is one of three things, not all at once), 0096 §1 (no All chats)
---

# The Assistant is one piece of glass, and a cursor

The developer asked for every part of the Assistant to be drawn anew, "professional, production ready". Of three designs
they took the one in glass, with the chat in a Workspace "like a page" from another, and "a cursor" for the sign. They
chose from drawings that could be tapped, and then: it turns; bubbles on the page, text in the Dock.

## Decision

1. **The Assistant's sign is a terminal's cursor.** Upright at rest. At work it turns in place, an eighth at a time. "!"
   when it needs the user: amber, red where something would be lost. A check at the end, a cross where it failed. With
   motion off, work is the bar at a slant. It is the same in the Dock, on the page, in a notification and in the share
   menu, and there is no face, no mood and no sheet of dots (`CursorSign`). It turns at 30 frames a second, not at the
   screen's own rate: every frame draws the launcher's whole window again, for as long as a job takes.
2. **Its page has no frame.** The wallpaper is blurred from one end of the screen to the other, and what stands on it are
   the chat's own pieces and the field's. With a terminal effect the page keeps the effect's case.
   **It looks like a Workspace's window** (the developer, 2027-01-01: "same as everything else in the app, following
   workspace's settings"). The page wears a window's Opacity, Blur, Grain and Tint, the terminals' background, and the
   same thickening over a bright wallpaper in the dark theme (`WindowGround`, `PaneInkFloor`). It had a darkening of its
   own, at least half, which no setting reached, and which came out brighter or darker by the way the page was opened.
   Where its words would not read on that ground the ink moves, as in a terminal, not the ground (`AssistantInk.reads`).
3. **The field stands free** where its Dock holds only buttons and the model (`FreeField`): the folder and the model in a
   row, then the user's own buttons, and under them Chats and the field. A Dock with an item that draws itself, such as
   apps or a clock, is drawn as it was, with the field over its rows.
4. **The field is one thing at a time**: the words, the job with its step and Stop, or the question with its answers. A
   card (the chats, the models, the folders, Attach) comes out of the button that opens it.
5. **In a Workspace and on Home everything is in the Dock.** Nothing runs: the Dock as the user left it. At work it has
   one line more on top. A question opens there with its answers. An end says how it went until it was looked at. Nothing
   floats over a terminal.
6. **The line opens into the chat, in the Dock's glass** (`AssistantDockChat`). It takes the room of the Dock's rows, as
   tall as what there is to read and at most half of the room; the Workspace gets the rest. No terminal
   changes its place for it: which way the splits lie is decided without the Assistant's share, and they give up the
   room once the Dock has grown over it. There it is a text with the
   question as its heading, not bubbles: next to a terminal it is read, and the glass is narrow. A tap on the place over
   it, Back, or a swipe down makes it a line again. One button opens it on the page.
7. **It can be called from any place**: the Dock's button, a key, Search, or Android's assistant gesture
   (`AssistantCallActivity`). The Dock turns into the field over the keyboard. In a Workspace its question goes with what
   the terminals in sight show, said by a chip that can be taken off before sending; a call that asks nothing leaves
   nothing shared.
8. **The page's one view is lent** to the Dock for that (`PaneWallController.lendAssistant`), so there is one chat, one
   field and one set of cards. The wall takes it back when the page is shown.
9. **An answer's steps are one line**, also while it works, and **all it changed is one view**: each file a card with its
   lines, numbered, and an arrow that puts it back. The whole of a change is kept with the answer up to 8000 characters
   (`LineDiff.numbered`), and 160,000 for all of one answer's; after that the view has the first lines, as the step does.
10. **Over another app Stop has a line round it** that fills: by the checklist where there is one, else by a part of what
    is left with each step, so it is never full before the end.
11. **The Dock's widget is the same field, as large as the user made it** (`DockAssistant`). It turns into the job, the
    question and the answer in its own place: what does not fit is left out, and nothing round it moves. "The widget says
    it, the Dock does not grow": the line of point 5 comes only where no widget in sight has room for the words. A question
    opens over the rows as before, but for a widget at the Dock's whole width and two lines or more, which asks it itself.
    It does so only where the command stands there whole and each answer fits; a longer one, and one with something to
    choose or to read beside it, opens over the rows for that widget too.

## Consequences

- A place's terminals are sized anew when the chat opens. While an answer is written the Dock therefore grows a few lines
  at once (`AssistantDockFit`).
- A side Dock has no line. There the question opens in a card at the Dock's button, and a call goes to the page.
- Stop stays at the top of another app. At the thumb it would lie over that app's own Send and add buttons, which the
  Assistant has to press.

## Rejected

- **Working signs that wink, hop or write**: turning is seen from the side of the eye, and needs no room.
- **Bubbles in the Dock**, and **text on the page**: the developer took one of each.
- **A second view of the chat for the Dock**: two of everything, and what is typed in one is not in the other.
- **A widget that opens an answer row under itself**: the Dock would grow for a question the widget has room for.
- **The branch `feat/assistant-on-dock`** with a card over the Dock: dropped by the developer. Single pieces were taken
  from it, listed in `project-docs/active/assistant-glass-2026-12-31.md`.
