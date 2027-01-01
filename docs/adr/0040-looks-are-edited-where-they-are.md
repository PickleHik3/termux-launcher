---
status: accepted
date: 2026-11-27
---

# Looks are edited where they are; Settings holds behaviour

## Decision

1. **What can be seen is changed where it is**, in edit mode on the live desktop ([0052](0052-one-edit-mode.md)): glass, the Dock, the keyboard's height, a terminal's text.
2. **Settings holds behaviour only**, grouped by place and no deeper than two levels. It opens on its search, and a Changed filter lists what is not at its default.
3. **Every change applies at once and stays.** There is no draft and no question about saving. Undo steps back and Revert takes back the visit. What was changed from outside meanwhile (a file, `launcherctl`, the Assistant) is left alone by both.
4. **One Look for all glass**, from a row of shipped ones and Custom ([0031](0031-one-look-and-what-may-differ.md)).

## Consequences

- A meter beside Opacity and Blur shows the contrast on screen and offers to dim the wallpaper. Nothing is blocked.
- A stray tap on Revert is one Undo away.
