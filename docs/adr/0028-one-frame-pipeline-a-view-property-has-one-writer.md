---
status: accepted
date: 2026-11-17
amends: 0012 §1 and §6 (the crossing's work is the pipeline's scenes and writers; the landing writes nothing), 0018 §4 (a crossing lays out nothing, now enforced by a guard and a test)
---

# One frame pipeline; a view property has one writer

> Amended 2026-12-24: the order and the rule hold; two of the things they were written for are gone.
> §6's layer 2 is the Dock, its top row and the keyboard, with no status bar, window chips or rows
> of their own, and §9's Appearance editor is edit mode (ADR 0052). The bottom stack's scene is the
> keyboard's (`place/KeyboardScene`), written by `KeyboardRenderer`; the pipeline's table is
> `window/FrameStep`.

Spec: [#253](https://github.com/PickleHik3/termux-launcher/issues/253), map [#236](https://github.com/PickleHik3/termux-launcher/issues/236). Index: `project-docs/active/window-restructure-2026-11-17.md`.

The launcher's window was drawn by many writers and timed by many clocks: 31 pre-draw registrations in
25 files, five owners for the keyboard's numbers, eight glass mechanisms, six enums naming page kinds
and a 35,000-line activity receiving every wall event. It showed as pops at the landing of a crossing,
a keyboard that snapped up in one frame, and gates that could hold the window's drawing with no timer
behind them. ADRs 0012, 0018 and 0023 each said "a crossing lays out nothing" and "the landing writes
nothing"; nothing enforced it.

## 1. One frame order

```
input      record only: touch, wall offset, insets, IME
animation  record only: fling steps, look writes, session events
           STRUCTURE writes (visibility, text, sizes, layout params):
           only when the state's structure changed, each with a short reason
layout     Android
pre-draw   ONE hook, in this order:
             1 snapshot   one immutable state for the frame
             2 scenes     pure
             3 writers    one per layer; pose and material only, never a layout request
             4 glass commit
draw       Android
```

Structure is written before layout, pose and material in the one pre-draw hook. A scene reads geometry
laid out in the same frame; glass is recorded after everything beneath it is placed. The pipeline runs
only on a frame an input marked dirty, so nothing repaints at rest. Inputs only record state and ask
for a frame. A content change during a crossing (clock tick, chip, badge) is applied at the structure
point and may lay out; it is counted, not flagged (ADR 0023 §4 stands).

## 2. One writer per view property

Each layer has one writer, and only it sets the properties it owns. The Appearance editor, the
activity and every page are never second writers (§9).

## 3. Who may hook a frame

Only the pipeline registers a pre-draw listener or frame callback on the window. Code that touches a
view a scene owns joins as a named step in one ordered table in one file. A sheet, popup or widget that
only waits for its own first layout uses one shared helper and nothing else.

Nothing writes outside a frame. Where a result is needed before the next frame (recents snapshot,
pause, a test), the caller asks for a named flush that runs the whole table once, in order, and logs who
asked. `ChromeRenderer.commitNow` goes.

## 4. A Hold is state

A wait on something Android or another process delivers late is a named Hold in the state. The scene
keeps the waiting element at its before-pose, the rest of the window keeps moving, and the release is
the next frame's input. Every release logs its reason: signal, landing or backstop. Nothing in the
pipeline cancels a draw, with one exception: the window's first frame after a relaunch may be held,
with frame-count and time backstops. Where two things must appear on the same frame, both read the same
Hold.

## 5. Three guards and the counters

While the motion log is on, every layer's writer runs three guards, which log and never crash:

- **foreign writer**: a property the writer owns was changed by someone else since its last write;
- **landing wrote**: the landing frame changed anything, so the scene at progress 1 was not the
  arriving rest;
- **crossing laid out**: a layout request came from the pose writers or was caused by the crossing.

Each guard and each Hold keeps a count, first and last time and last detail in a small table that
outlives the motion log's ring and is dumped with it.

## 6. The window's layers

The layer number is the only Z between layers; inside a layer the order is the table's child order.
Elevation and translationZ draw shadows and never reorder. `bringToFront` goes. Runtime views join
their layer's host inside the root; nothing is added to the window decor or beside the root.

| Layer | Holds |
|---|---|
| 0 ground | wallpaper, the live scene below the window, the X11 display surface, the keyboard's frost over it |
| 1 pages | Home pages (widgets, glyph row, floats), windows (panes, the X11 frame, the Assistant) |
| 2 chrome | top stack (status bar, window chips), bottom stack (slab, rows, keyboard), A-Z tab, Home pill, page switch panel, find bar, rename chip |
| 3 sheets | drawer, palette, terminal sheet, terminal action sheet, menus |
| 4 editor | the Appearance editor's frame, tap layer and card sheet |
| 5 notices | notices, snackbars, help and tour |

The glass service commits back to front in this order. Anything that relied on drawing over the system
bars is checked on pong. Source: [#246](https://github.com/PickleHik3/termux-launcher/issues/246).

## 7. Packages and Hosts

Three new packages: `window` (pipeline table, snapshot, Holds, guards, flush, first-layout helper,
layer table), `glass` (the glass service) and `page` (Page, PageKind, Side). Each element's scene and
writer stay in the element's package (bottom stack in `dock`, top stack in `statusbar`). Imports flow
elements, then `page`, then `glass`, then `window`. `window` imports nothing app-level, and nothing
imports the activity, which wires everything.

One source-scan test enforces it: no frame hook outside the pipeline and its helper, the import
direction, no `bringToFront`, no Z used for ordering, no `addView` to the decor or beside the root
outside a short allow-list, and no Host over 15 methods. Existing cycles, activity imports and big
Hosts sit on allow-lists that may only shrink; the new packages have no exceptions. A Host names only
what its module needs; a Page gets a small PageHost from `window`, never the activity.
Source: [#252](https://github.com/PickleHik3/termux-launcher/issues/252).

## 8. Holds and gates: what goes, what stays, what moves

Decided in [#250](https://github.com/PickleHik3/termux-launcher/issues/250).

- **Deleted:** the geometry scheduler's async pass (structure is written before layout); the
  return-resize hold (resume never resizes unless the page's rest changed); the keyboard reveal gate and
  close correction (the keyboard shows on the frame it is asked for, [ADR 0030](0030-pages-sides-and-the-bottom-stack.md));
  the chrome commit's draw cancel; the apps row morph settle and stable-bounds waits (both sides' rows
  stay laid out); the Appearance editor commit hold (Done writes the draft once); the Display focus
  retry (focus is one-time work at the structure point).
- **Kept as a named Hold:** X11 surface first frame, X11 host size settling (another process); wallpaper
  colours callback, window-foreground resolver (a system service or IPC).
- **First-layout helper:** wall first-draw gate, Display touchpad layout wait (a local wait for its own
  first draw).
- **The one draw-holding exception:** the chrome first-frame gate and relaunch reveal, merged, with
  frame-count and time backstops.

## 9. The Appearance editor is never a writer

The editor previews through one draft layered over the store. The frame snapshot reads the store with
the draft on top, so scenes and writers show the preview and the editor writes no element. Done writes
the draft once; Discard drops it, so nothing is restored and the on-disk entry store goes. Its direct
writes to launcher views (group alpha, scale, translation, background, the frame scaling the live
launcher) become editor state in the snapshot, applied by each layer's writer; the editor draws only its
own frame outline, halo and clock-face tiles. Dirty is the draft against the store, so setting a value
back clears the unsaved dot, and a write from `launcherctl` or Settings survives Done and Discard; for a
cell both touched, the draft wins until Done.
Source: [#245](https://github.com/PickleHik3/termux-launcher/issues/245).

## Consequences

- Hard to reverse: every writer, pre-draw registration and Host moves behind the pipeline and the new
  packages. The pipeline's table is the one place to read the window's order; a new feature joins it as
  a step.
- Existing cycles stay until their step deletes the allow-list lines; the new packages start clean.
- Release bar: 2.0 stable only after a day of normal use on pong with every guard and counter at zero
  (no foreign writer, no landing write, no crossing layout or resize, no unexpected backstop).
