---
status: accepted
date: 2026-12-05
---

# One edit mode

Looks, widgets, the Dock and the wallpaper each had an editor, with its own touch, bar and Undo. Who held empty space could not know which would open, and one could not undo what another did.

## Decision

1. **One edit mode, where you tap the thing.** The wallpaper, a widget, the Dock, the keyboard and a page are all **things**. A tap picks one and raises its **card** low on the screen, with everything about it. One owner of touch hands each touch to what is under it.
2. **One bar and one list of steps.** Back, what is picked, Undo, Revert, Done. Every change applies at once and is a step, up to 50, that goes back to the part it came from. The name of what is picked opens a list of everything, with a search.
3. **The wallpaper alone is set on Done.** It shows in the launcher at once, and Back puts the old one back.
4. **The Dock has a page of its own**, Edit Dock, in the same mode with the same steps: the real Dock at the bottom, and over it a list of what it can hold.
5. **One Add sheet** for widgets, apps and pages. What replaces a thing takes its place and size.
6. **Edit mode's own surfaces are solid**: bar, cards and list have to read over every wallpaper and every Look being tried. They take their look from one helper (`surfaces/EditSurfaceLook`), and a test fails on a background set elsewhere.
7. **Pages and Workspaces are added, moved, renamed and removed in Overview**, and those are no steps of this Undo.
8. **The Workspaces stand below Home or beside it**, as the user sets it.

New behaviour comes in through a `ThingProvider` and a `ThingCard`, not through `TermuxActivity`.
