---
status: accepted
date: 2026-11-29
---

# Trackpad is a mode of the whole Workspace

A trackpad for each window has a cursor that stops at that window's edge, and terminals had none.

## Decision

1. **One mode for the Workspace**, turned on and off on the Dock or by `mouse.toggle`. Esc twice turns it off; one Esc is the app's (`TrackpadExit`). It is off when the launcher starts, and Home stays touch. With the Display in front, `mouse.toggle` opens the Display's own touchpad.
2. **One cursor over every pane.** A finger anywhere moves it, and the pane under it gets the clicks, drags and scrolls: a Linux app as a pointer, a terminal as a mouse.
3. **The Dock, the keyboard and the gaps stay direct.**
4. **Held on a pane's top bar, the cursor picks the pane up.**
5. **For each Linux app the choice is Touch or Direct.** Trackpad is no value there.
