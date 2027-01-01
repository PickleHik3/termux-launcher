---
status: accepted
date: 2026-11-27
amended-by: 0042 (the leader), 0051 (the extra keys are Dock buttons), 0073 (the border hold retires)
---

# One control bar; windows keep every touch

Spec: `project-docs/active/tiling-desktop-2026-11-27.md`. Builds on ADR 0037.

Linux apps take every touch on their own content, so a tiling desktop on a touch screen needs a
place that belongs to the launcher, the touch version of the Super key. Today that job is spread
over a top status row, a dock, an extra-keys row, body swipes on terminals, edge drags, held marks
and corner tabs, and terminals and apps answer differently.

## Decision

1. One **control bar** at the bottom of every place, Home included, replaces the dock, the
   launcher's status row and, by default, the extra-keys row. Portrait: two rows, where you are and
   the window in front above, the tools for what is in front (on Home, the pinned apps) below; one
   row while typing and always in the Terminal launcher mode; a rail down one side in landscape.
   It rides on the keyboard when the keyboard is up.
2. Sliding along the bar's window marks changes window, sliding up raises the Workspace list,
   holding opens Overview, search opens anything. A window's own actions are on its held mark;
   windows carry no title bars or handles (a window's name shows in a thin display-only strip on its top edge, amended 2026-11-27).
3. Touches on a window always belong to its content, terminal or app. Navigation is the bar,
   **navigation mode** (windows take no input; one finger slides over the whole stack, a long press
   carries a window to a new place) and the **border hold**, which on any edge of a window steps
   the user one window or Workspace that way.
   Amended by ADR 0073 (2026-12-25): the border hold retires; the bar is the way to move.
4. Android's own status bar stays shown; the launcher's expanded status bar retires.
5. Hardware and launcher-keyboard bindings start from one leader, replacing Ctrl+Alt as the only
   way; the launcher keyboard gains a leader key (a north-east swipe on Ctrl) with live hints while
   it is held. Amended by ADR 0042: the leader is the Terl key (or Ctrl+Alt, or a custom chord), not
   Super, which Android takes from hardware keyboards.

## Consequences

- The dock styles, the status row and its expanded form, the extra-keys row's default place, the
  rim and corner tabs and body-swipe paging are retired; the extra-keys row remains an option for
  people typing with the phone's own keyboard.
  Amended by ADR 0051 (2026-12-03): the extra keys are buttons in the Dock's layouts and the
  separate row retires; a swipe up on the bar no longer opens the quick reply.
- The bar, the keyboard and a window share the screen's height; a portrait terminal with the
  keyboard up gets what the folded bar and keys leave.
- Notifications and the clock live in Android's status bar and Home widgets, not in the launcher's
  chrome.
