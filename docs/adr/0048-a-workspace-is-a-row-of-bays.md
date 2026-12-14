---
status: accepted
date: 2026-11-30
amends: 0045 §1 (a Workspace's layout is bays, not Auto's row of columns); 0038 §2 (windows carry a window pill and gaps show a handle)
amended-by: 0050 (§2: new windows split the focused one along its longer side, three to a portrait bay and four to a landscape one, then a new bay; Auto tile per Workspace)
---

# A Workspace is a row of bays

Spec: `project-docs/active/tiling-wall-2026-11-30.md`. Builds on ADR 0037 and ADR 0045.

ADR 0045 made Auto the one layout: a sideways row of columns, at most two windows stacked in a
column, where a new window could always be a column of its own. A day of use and a design session
showed three things it did not give a phone that is also a home screen. A launcher wants small
dashboards (a clock, a calendar) beside the one window used for work, which is a shape a column
cannot hold. Resizing a gap shrank the neighbour, so its program redrew on every drag. And the
56 dp header decided the same day cost each window three rows and duplicated controls the bar and
the keys already had.

## Decision

1. **A Workspace is a row of bays.** A bay is one phone-sized group of windows that clips its own
   contents; the view rests on whole bays, as many as fit.
2. **A bay fills by a fixed loop**: one window, then two rows, then the bottom row split in two (a
   T), then the next new window opens a new bay to the right. The order does not depend on focus.
   A bay wider than tall runs the same loop turned on its side. Manual splits stay and may go
   further, down to a minimum pane size.
3. **Resizing pushes and does not shrink.** A drag changes one window, the one behind the first
   movement, with its far edge anchored. Growing it slides its bay-mates aside at their own size,
   clipped at the bay's edge and never into the next bay. Only a drag past home, which makes that
   window smaller than its tiled size, resizes the neighbours; home then moves there.
4. **Navigation follows the layout's shape, not its current sizes.** Where a move has two
   candidates it goes to the window focused last in that bay.
5. **A window has a window pill, not a header.** A tap opens minimize, maximize, close and a
   chevron for a short window menu; a drag picks the window up. A Tab group shows a tab bar on the
   same border. Gaps between windows show a thin handle.
6. **The keyboard has its own pill**, and with the keyboard up windows keep their places: the
   focused one takes the room and the others are covered, not resized. (Superseded 2026-12-03:
   a keyboard the user drags down was kept down until they swiped it up; the keyboard model,
   `project-docs/active/keyboard-model-2026-12-03.md`, replaces that with "whoever raised the
   keyboard lowers it", and nothing keeps it down.)

ADR 0045 §2 (where a dropped window goes) and Tab groups stand.

## Considered

- **Keep Auto's columns and add a third stacked window.** Small change, but it cannot make a
  full-width window over two narrow ones, and every new window still either halves a column or
  hides off to the side.
- **Plain Dwindle.** Gives the T and more, but keeps halving: the fourth window is an eighth of a
  phone. The loop stops at three and starts a new bay instead.
- **Let pushed windows overflow along the row** (the first idea, one seamless wall). One resize
  would move every bay after it, a hole would open beside the top of a T, and there is nowhere to
  overflow downward, since the Workspace below is another place.
- **Stop a drag at home.** Simpler and resizes nobody, but a window could never be made smaller
  than its tiled share in one gesture. The anchor rule keeps the drag on one window in both
  directions and accepts that going past home resizes the neighbours.
- **Tabs inside the window, or only after a tap on a segmented pill.** The first takes back the
  rows the pill freed; the second hides the names. The tab bar rides on the border.

## Consequences

- `AutoPlacement` is no longer the owner of new-window placement; the loop is. The layout policy,
  the saved layout form, the Overview cards, navigation settle and the Switcher's steps all take
  the bay as their unit. Stored layouts need a conversion (each column becomes a bay).
- Each bay clips its own contents, and a pushed window is drawn although mostly hidden. Both press
  on the live-surface and memory budgets and must be measured on pong before they ship.
- The header spec of 2026-11-29 and the two-row Workspace bar are replaced. The Keyboard, Split
  and window-menu tools leave the bar for the keyboard pill and the window pill.
- A bay of two windows can be two rows or two columns, because closing a window lets its neighbour
  take the space instead of refilling the loop.
- On wide views a single bay never spans the display; maximize does that.
