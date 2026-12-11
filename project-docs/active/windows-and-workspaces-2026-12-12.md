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
  into the edge plus a small chevron on it.
- **AI page to Home 1** slides exactly as Home 1 to Home 2 does: the same motion, distance and
  timing.

## Open questions

1. **Labels.** Windows were to be B1, B2…, and the plan also had Workspaces as W1, W2… With
   "window" the user word, W reads as both. My recommendation:
   - windows numbered 1, 2, 3 in the Dock row, since the row is already the windows of one
     Workspace;
   - Workspaces keep a terminal glyph plus their number, as Overview's titles show today.
2. **Renaming "bay" in the code** (`Bays`, `BayPlacement`). ADR 0054 already made "window" the
   user word and kept "bay" in the code, because `TilingWindow` means a pane there. My
   recommendation: leave the code's word alone and change every user-visible "bay".
