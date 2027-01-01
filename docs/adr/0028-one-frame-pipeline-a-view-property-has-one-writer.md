---
status: accepted
date: 2026-11-17
---

# One frame pipeline; a view property has one writer

The window was drawn by many writers on many clocks: 31 hooks before a draw in 25 files, and five owners for the keyboard's numbers. It showed as pops when a slide
landed and a keyboard that jumped.

## 1. One frame order

```
input      record only: touch, the wall's offset, insets, the system keyboard
animation  record only, and STRUCTURE writes (visibility, text, sizes), only when something changed
layout     Android
pre-draw   ONE hook: scenes (pure), then one writer for each layer (place and material, never a layout), then the glass
draw       Android
```

The table is `window/FrameStep`, run by `window/FramePipeline` only on a frame that an input asked for, so nothing repaints at rest. Inputs record and ask.

## 2. One writer for each view property

Only the owner of a view sets the properties it owns. The activity and the pages are never second writers.

## 3. Who may hook a frame

Only the pipeline does. Code that touches a view a scene owns joins as a named step. A sheet, popup or widget that waits for its own first layout uses one helper (`window/FirstLayout`).
A result needed before the next frame is asked for with a named flush, which runs the whole table once.

## 4. A Hold is state

A wait for something that Android or another process delivers late is a named `Hold` with a backstop. What waits stays as it was, and the rest of the window goes on.
Only the window's first frame after a relaunch may be held back, for a limited time.

## 5. Three guards

While the motion log is on, each writer checks for a **foreign writer** (somebody else changed what it owns), **landing wrote** (the last frame of a slide changed something) and **crossing
laid out** (a layout was asked for in a slide). They count and never crash. The table outlives the log's ring and is printed with it.

## 6. The window's layers

Back to front: ground (wallpaper, moving wallpaper, Linux windows' own layers), pages, chrome, sheets, editor, notices. The layer's place is the only order between layers, and inside a layer the order of the children is.
Elevation draws shadows and never reorders. Nothing is added to the decor or beside the root.

## 7. Packages and Hosts

`window`, `glass` and `page` are apart from the elements. Imports go from an element to `page`, then `glass`, then `window`, and nothing imports the activity. A Host names only what its module needs, in at most
15 methods. `WindowSourceRulesTest` enforces these and the rules of 3 and 6. Its lists of old exceptions may only shrink.
