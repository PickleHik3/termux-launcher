# The top row is a Dock row (2026-12-10)

Status: decided by the developer on 2026-12-10 (top-row session; handoff
`~/reports/architecture-review-2026-12-10/handoff-top-row-dock.md`), built on
`feat/top-row-dock-row`. Architecture review candidate "3 + 6 · One Dock". The details marked
**(agent)** were left open and decided while building, on the developer's word to build through.

## The idea

The status bar and the Dock are one **Dock**. The top of the screen is only a place one of its rows
stands. Whatever a Dock row can do, the top row can do, unless it does not fit one line.

| Rule | |
|---|---|
| One Dock | Each layout (Home, Terminal, Linux apps) holds its rows. One of them may stand on top |
| One row on top | A layout has at most one top row. Dropping a row there swaps it with the one standing there |
| Rows move whole | A row moves between the Dock and the top as a whole, with its groups and dividers |
| What fits on top | Anything one line tall on one page: buttons, Search, status items, groups, dividers. Not the pinned apps yet (see below) |
| Refused on top | A row taller than one line, an item taller than one line, a second page, the A-Z strip |
| Each item once | A block stands once in a layout at a time (as before). A button on top does not also stand in a Dock row (agent) |
| Coming down | A row that leaves the top shows in both keyboard states (`ALWAYS`) **(agent)**: simplest, and what a new row gets |
| Workspaces | A Workspace's top row is Terminal's layout's, as today. Its windows start under it |

## How it is drawn

The top is a second `ControlBarView`, in its **top spot**: one row, the top row, as an ordinary row
in a one-line capsule (`StatusPlacement.TOP_BAR_DP`), placed under Android's status bar, wearing the
Dock's glass. No deck pages, no morph, no reel turning, no editor stage. `TopStatusBarView` and its
own placing, drawing and touch code are deleted.

`ControlBar` feeds both views from one place: the status feeds (readings, glyphs, weather, notes,
inks, clock face, status look) go to every view it holds, through one fan-out, never written by hand
twice. A tap on the top view runs the same handler as on the Dock; a popover or menu opens from the
view that was touched.

**(agent)** The pinned apps' art cache is per view. The top view builds its art only when its row
holds pinned apps, so a top row of status items costs no more than the old bar.

## Model

The top row stays `DockRow.Show.TOP` in the model and `bar.<kind>.top` in the saved text: no format
change. What changes is what it may hold: `StatusItems.fitsTop` becomes "one line, one page, not the
A-Z strip", `DockLimits` checks groups and dividers there like any row, and `DockEdit` lets the row
move, group and divide.

## Slices

1. **Draw** (no change on screen): the top spot of `ControlBarView`, the fan-out, `TopStatusBarView` gone.
2. **Model and editor**: the top row an ordinary one-line row; moving a row up swaps, moving it down
   returns it to the Dock; groups and dividers on top; the once rule across the two.

## Left out on purpose

- The pinned apps on top (agent, 2026-12-10, open for the developer). Their deck is 68dp: 48dp
  icons over a 17dp band of page dots, and the top capsule is 44dp. Fitting it is a design choice:
  smaller icons without the page dots, or a capsule that grows (which moves every Workspace's
  windows down). Until then the editor refuses them there: "The pinned apps are too tall for the
  top row."
- Rows move on and off the top from the row card's Shows (On top): the editor's board has no row
  grips. A drag of the row itself waits for grips on the board.

- A rail (landscape) shows no top row differently than today: the top bar ends beside the rail.
- Candidate 3's full Dock body module (every concern of `ControlBarView` out of the view) is not
  part of this. The top spot reuses the view as it is; the body can follow.
