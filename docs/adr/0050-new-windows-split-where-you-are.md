---
status: accepted
date: 2026-12-02
amends: 0048 §2 (a bay no longer fills by a fixed loop)
amended: 2026-12-24 (§1: a Linux app's own least width counts as the least pane)
---

# New windows split where you are

Spec: `project-docs/active/terl-tiling-rework-2026-12-02.md`, decisions 1 to 5. Builds on ADR 0048.

ADR 0048 filled a bay by a fixed loop: one window, two rows, the bottom row split in two, then a
new bay, whatever had focus. In use it did not feel natural: the new window landed where the loop
said, not where the user was working, and the only other key opened a full-screen window to the
left, with nothing to the right. Hyprland's numbered Workspaces and dwindle split are what the
users the keys were made for already know.

## Decision

1. **The keys split the focused window** along its longer side (side by side when it is wider
   than tall, else one over the other), and the new window takes the second half (Hyprland's
   dwindle). A bay holds three windows when it is taller than wide and four when wider; once the
   focused bay holds that many, or a half would fall under the least pane, leader+Return opens a
   new full-screen bay right of it. `BayPlacement` owns the rule and `Bays.sync` applies it.
   (2026-12-24: for a Linux app the least width is what the app says it needs, at the smallest text
   the launcher gives it, so an app too wide for half a phone never lands in the half, and no new
   window halves it. By hand it still can be: it is then shown whole, smaller, filling its tile.)
2. **leader+Shift+Return opens a full-screen bay right of the bay in front**, whatever the bay
   holds. No chord opens one to the left; a drop still can.
3. **Auto tile is per Workspace**, on by default and kept with the Workspace's saved form. Off,
   every new window opens as a full-screen bay to the right and the user arranges by hand.
   leader+T (`workspace.layout.toggle`) flips it for the Workspace in front with a short notice;
   the control bar calls `TilingDesktop.setAutoTile(number, on)`.
4. **Number chords follow Hyprland**: leader+N goes to Workspace N and leader+Shift+N sends the
   focused window there (0 is 10). Focusing window N keeps its tool (`window.go.N`) but no
   default chord: a leader-relative stroke is stored under Ctrl+Alt, so leader+Alt+N cannot be
   told from leader+N.

5. **A sideways swipe on a terminal pages the row** (spec decision 5, added 2026-12-02). A
   clearly sideways swipe on a terminal tile's text moves the row one bay and focuses the window
   focused last in the bay that lands (`Bays.bayStep`, `RowSwipePolicy`); nothing past the
   first or last bay. The view rests on whole bays, so a bay is the whole step. The terminal keeps
   the swipe while it selects, while a held finger is the program's mouse, or while a program asked
   for touch reports; Linux app windows keep their own
   swipes and the border hold (retired by ADR 0073; the control bar's swipes move there). This
   reverses the 2026-11-27 rule that nothing on a window's body changes the place, for terminals
   only: their text has no sideways use of its own. Since 2026-12-30 a program that tracks the
   mouse gives the swipe away too, as herdr does with a right-click: while it reads the mouse the
   pane's pill has a swipe button, and its card and the terminal's hold menu have **Send swipes to
   program**, which hands sideways swipes back to that pane's program and is kept with the pane.
   With no window to go to, or with Settings' Swipe on the terminal to switch windows off, the
   program keeps them.

By hand nothing changes: dragging a window or a gap keeps ADR 0048 §3, and splits from the window
card or leader+J still go down to the least pane.

## Consequences

- Rotating keeps a bay's tree (stored in its portrait form), so a portrait T becomes left, top
  right, bottom right; a landscape bay of four rotated to portrait holds four.
- A window shown again (unminimised, tiled from a Float, moved in) goes where a new window would.
- `window.new_left` is gone: it is retired like the pane splits, so no list or Settings row offers it and a bindings line naming it overrides nothing, so Terl's default for that key stands. A stored extra key that still names it opens a new window to the right.
