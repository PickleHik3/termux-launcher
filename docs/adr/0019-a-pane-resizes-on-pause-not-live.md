---
status: accepted
date: 2026-11-01
---

# A terminal is resized once, when the drag ends, and always draws inside its frame

## Decision

1. **Every terminal is cut to its frame**, text and pictures alike. Nothing a pane holds draws over another.
2. **While a border is dragged the program hears nothing.** The panes are moved and cut, and each shell gets its new size once, as the finger lifts. So do the keys, the keyboard and a change of focus: one resize, at the end.
3. **A drag shows the size in cells** in a notice, for both panes of a border.
4. **A resize ends an open synchronized update** (mode 2026), as kitty and Ghostty do.

Pictures go as in those two: one that no longer fits is cut at the edge, and an old one stays until its program deletes it.

## Rejected

- **Resizing live.** The text is laid out again on the main thread, through all of a long history, and the program then draws itself again, up to forty times a second. The notice answers what a live resize would: how large it will be.
