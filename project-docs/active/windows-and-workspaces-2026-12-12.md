# Windows across, Workspaces down (2026-12-12)

The developer's decisions of 2026-12-12, from the Dock asks round (ask 8a: "the split glyph").
Words follow the Terl glossary and ADR 0054. In user words, a **window** is what the code calls
a bay, and a **pane** is one shell or app inside a window.

## The one rule

- Sideways is always **windows**. Up and down is always **Workspaces**. Inside each window are its
  **panes**.
- This holds whichever way Workspaces stand against Home. Today Beside Home lays Home's pages and
  every Workspace's windows on one sideways strip. It changes:
  - Home's pages and Workspace 1's windows share one row.
  - Workspace 2 and later always stand below Workspace 1.
  - Beside Home now means only that Home sits to the left of Workspace 1 on its row. Below Home
    keeps Home on a row of its own above Workspace 1.
- `StackAxis` stays the one owner of the axis. Its BESIDE answers change to the above.

## The Dock

- The window marks item shows the **windows of the Workspace in front**: one entry per window,
  never one per pane.
- Each entry is one fixed picture of that window's split, with the focused pane lit.
  - The picture is not for tapping panes. A tap on the entry goes to that window.
  - Panes get no marks of their own: they are on the screen already.
- Holding an entry opens a small card just above it with two options:
  - **Rename**: typed with the in-app keyboard into our own text field above the entry. Never a
    system dialog or the system IME.
  - **Close**: closes the window's panes.
  - A window has no name today, so Rename adds one.
- Label: B1, B2… was picked. "Bay" then became "window" in user words, so the label follows: see
  open question 1.
- The "Home and workspaces" item (the place chip) is always its vertical variant, at every size.
  Amended the same day (dock-item-sizes-and-forms-2026-12-12): it still turns up and down at every
  size, and a one-line item with room for words also names the place in front beside a rail of dots.

## Overview

- **Overview always agrees with the real layout.** One module answers where every place, window
  and pane stands. The stack, the Dock and Overview all read it, so they cannot disagree. That
  module is part of this work.
- Every window shows as one card with its split panes inside. No card per pane.
- One row per Workspace, its windows side by side.
  - Under Beside Home, Home's pages and Workspace 1's windows share the first row. Home pages
    carry a home glyph, which tells them apart.
- The **AI page** joins Overview, where it stands.
- **Row titles move onto the rows.** The section headers at the start of each row ("Home", "1"
  with a terminal glyph, and so on) leave. Each row's rounded rectangle gets a thin strip along its
  top, like a pane's titlebar, carrying the title. The start of each row goes back to the cards.

## Also this round

- **Pushed-aside panes.** A resize can push a pane to one side of its window, and focusing back
  and forth slides between them. The pane pushed off the screen is cut flat at the screen's edge.
  It gets an edge that says "more this way". The developer left the choice to me: a short feather
  into the edge plus a small chevron on it. *Superseded 2026-12-16:* the pane dissolves to clear at
  every cut edge over up to 28 dp, and the chevron is gone (`dock-folders-workspace-view-2026-12-16.md`
  section 2, feat/pushed-pane-dissolve).
- **AI page to Home 1** slides exactly as Home 1 to Home 2 does: the same motion, distance and
  timing.

## As built (feat/split-glyph, 2026-12-12)

- `PlaceMap` (tiling) is the one map: lines of stops (the AI page, Home's pages, Workspaces).
  Overview's lines come from it. `StackAxis` answers by the stack's position: under Beside, only
  the step between Home and Workspace 1 runs sideways (`onHomesLine`, `sidewaysBetween`,
  `stepOf(direction, level)`). Every Workspace below Workspace 1 hangs under it, right of Home.
- Choices made where the decisions said nothing:
  - Under Beside, the wallpaper (and a scene) pans sideways along Home's line only. It holds still
    going down the Workspaces, because Beside keeps no reach below for it.
  - A drag resting on Workspace 1 picks Home's line or the Workspaces' column by its first step,
    and keeps that choice until it lets go.
  - On a Workspace laid out in windows, the Dock gives no mark to a Float or a minimised pane:
    the marks are the windows. A Workspace without windows keeps a mark per pane.
  - An Overview card of a split window stands for its pane in front. A tap focuses that pane and a
    drag carries that pane, not the whole window.
  - The rename field stands above the Dock, or below it when the Dock is at the top of the screen.
  - The Dock row shows no number labels yet (see open question 1). A window shows its split, or
    its kind's glyph, and its name once renamed.

## Open questions

1. **Labels.** Answered 2026-12-12 (dock-item-sizes-and-forms): a window reads the name the user
   gave it, else its number, 1, 2, 3 in the Dock row. The question as it stood: Windows were to be B1, B2…, and the plan also had Workspaces as W1, W2… With
   "window" the user word, W reads as both. My recommendation:
   - windows numbered 1, 2, 3 in the Dock row, since the row is already the windows of one
     Workspace;
   - Workspaces keep a terminal glyph plus their number, as Overview's titles show today.
2. **Renaming "bay" in the code**: answered 2026-12-12. The developer chose the full rename: the
   code says window for a bay (`Windows`, `WindowPlacement`) and pane for what it called a window
   (`TilingPane`, `PaneKind`); ADR 0054 is amended.
