---
status: accepted
date: 2026-12-02
---

# A new pane splits where you are

## Decision

1. **The keys split the pane in focus along its longer side**, as Hyprland does, and the new pane takes the second half. A window holds three panes when it is taller than wide, and four when it is wider. Once it is full, or a half would be too small, the new pane opens a window to the
   right. A Linux app counts with the least width it says it needs.
2. **Leader+Shift+Enter always opens a window to the right.** There is none for the left; a drop can do that.
3. **Auto tile is a switch of each Workspace**, on by default and kept with it. Off, every new pane is a window of its own.
4. **Numbers go as in Hyprland**: leader+N goes to Workspace N, leader+Shift+N sends the pane there, and 0 is 10.
5. **A sideways swipe on a terminal's text goes one window on**, because that text has no use for it. Linux apps keep their swipes. So does a terminal while it selects, while a held finger is the program's mouse, or while a program asked for touches. A program that reads the mouse gives the swipe away, unless the user sends
   it there for that pane (**Send swipes to program**).

A pane that comes back (minimised before, or floating) goes where a new one would. By hand, splits go on down to the least size.
