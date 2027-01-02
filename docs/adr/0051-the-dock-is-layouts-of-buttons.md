---
status: accepted
date: 2026-12-03
---

# The Dock is layouts of buttons, and they are the user's

What stood under a terminal used to be decided by us, place by place, and each answer was wrong for somebody. How the Dock works now is in [its architecture page](../architecture/dock.md).

## Decision

1. **Four layouts**: Home, Terminal, Linux apps and the Assistant's. What is in front decides which shows. Terminal and Linux apps can share one.
2. **A layout is rows of buttons and wider things.** A button sends a key, arms a modifier, types text, runs an action, opens an app or the text field. Wider things are the pinned apps, the letters, the clock and the other status items, Now playing and the Assistant's widget.
3. **The user owns it.** Everything can be moved, sized or removed, an empty Dock included, and the Dock never rearranges itself. Who removed every way around finds it again in Settings › Dock layout.
4. **A row says when it shows**: always, with the keyboard down, while typing, at the top of the screen, or, for the letters alone, at Home's side. One arrangement serves both keyboard states and a phone on its side.
5. **Keys behave as in Termux**: tap, a swipe up for the second key, hold to repeat or to lock, at once.
6. **Start in** is Home or Workspace 1, and the home press goes there. "Terminal first" is that and a layout, no mode of its own.
7. **It is edited in edit mode, on the real Dock** ([0052](0052-one-edit-mode.md)). Each step is saved at once.

## Rules that came of using it

- **No grid across.** A line is one smooth length, and only the least size of each kind is given. A line is as tall as its tallest item needs. Where a thing is dropped it stands flush with its neighbour, its old place or a twelfth of the line, whichever is near.
- **Something dropped among others is let in.** Each moves aside no further than it must (`DockParting`). On a full line the pinned apps give up width, and what no longer fits goes to their next page.
- **A held button of the launcher's own explains itself**: its name, what it does, for some a small picture. Keys, typed text and apps do not: a tester found that holding an arrow no longer repeated. Slid along the Dock, a held button moves, with Undo.
- **A mode's button plays once what it changed**, the first time it is turned on, because a mode shows only at the next gesture.
- **The top row is a row of the Dock** that stands at the top of the screen, up to three lines, drawn by the same view. What stands there stands nowhere else.
- **A side Dock too short for its buttons scrolls.** They never shrink below a thumb's 24 dp and never overlap. While it scrolls, up and down do not change Workspace.
- **Now playing's long title may move by itself**, the one thing that does, asked for by the developer. It stops where nobody sees it. The item can go away while nothing plays, and then its neighbours take the room on the drawn Dock only: what is stored never changes.
- **The Assistant's widget shows what it does** and lets the user answer. It draws only as its state changes.
- **An action taken off the list still runs** where somebody has placed it.

## Rejected

- **A Dock that changes with the program in front.**
- **Shrinking icons** to fit them all.
