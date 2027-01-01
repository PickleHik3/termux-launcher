---
status: accepted
date: 2026-11-27
---

# One Dock; panes keep every touch

Linux apps take every touch on their own content, so a tiling desktop on a touch screen needs a place that is the launcher's: the touch version of the Super key.

## Decision

1. **One Dock** in every place, Home included: at the bottom, or down one side with the phone on its side. It rides on the keyboard. What stands on it is the user's ([0051](0051-the-dock-is-layouts-of-buttons.md)). The code calls it
   the control bar.
2. **A touch on a pane is always its content's**, terminal or app. Moving is the Dock's ([0073](0073-the-dock-is-how-you-move.md)) and navigation mode's, in which panes take no input.
3. **Android's own status bar stays**, with its clock and notifications.
4. **Bindings start from one leader** ([0042](0042-the-trmx-key-is-the-leader.md)).
