# One Dock and new default Docks (2026-12-10)

Confirmed by the developer on the grill board on 2026-12-10 (session `.grill/dock-defaults`, three
rounds). It replaces "What ships equals the Dock before the decision" (ADR 0051) and the "one look,
default wins" fix (325abbb9ab), which only kept the A–Z toggle from switching looks.

## One Dock

The grid draws every Dock layout. The fixed-rows placement (the Dock before ADR 0051, used while a
layout equalled the one the settings derive: `DockPlacement.Case.UNCHANGED`) and its look are
deleted. An edit can then change only what it touches.

## Landscape

The rail (the Dock down a side in landscape) is a grid too, built this round (the developer,
2026-12-10): the layout's rows turn into columns down the side, so an edit shows in landscape as in
portrait. Only then does the fixed-rows code go entirely.

## Three sets

The set follows **Use as** (asked on the welcome sheet's first page, kept in Settings › General ›
Launcher). Grid of 10 cells; the numbers are cells.

| Set | Layout | Dock row |
|---|---|---|
| Every set | Home | Row 1: Pinned apps 10. Row 2: Page marks 4, a stretch, then one group of Search 1 \| Weather 2 (2026-12-13) |
| Home screen | Terminal (Workspace) | New window 1, Pinned apps 6, a pill of Navigation, Search, Keyboard 3 |
| Home screen | Linux apps | New window 1, Mouse mode 1, Pinned apps 5, the tool pill 3 |
| Terminal only | Terminal (Workspace) | Place 2, Window marks 4, New window 1, the tool pill 3 |
| Terminal only | Linux apps | Place 2, Window marks 3, New window 1, Mouse mode 1, the tool pill 3 |
| Terminal Home screen | Terminal and Linux apps | Row 1: Pinned apps 10. Row 2: the A–Z strip 10. Row 3: one group in the middle of Search, Keyboard, Mouse mode (2026-12-13); status as Home screen's |

- No All apps button (swipe up opens all apps on Home). The A–Z strip ships only in Terminal Home
  screen's Workspaces.
- Terminal Home screen is Home screen opening on Workspace 1: choosing it sets Start in to
  Workspace, and Home screen sets it back to Home.
- Linux apps ship as their own layout in every set, not linked to Terminal. Terminals lose Mouse mode.
- No key rows ship.

## Status

- Status starts **at the top** of the screen in both sets (`bar.status_place` = `top`). It can still
  move to the Dock or be hidden, as today.
- The status holds the place and the marks where the Dock row does not (a Home-screen Workspace:
  the place and its window marks), then CPU, Memory and Weather. No clock, battery or GPU by
  default.
- Home wears no status (the developer, 2026-12-13, from pong): its Dock's second row holds the
  page marks, Search and the weather.
- On the Dock, the same items stand in a row over the Dock row, shown only with the keyboard down.
- While typing, status in the Dock steps aside; the top bar stays, and a Workspace's windows give
  the keyboard their bottom (developer, 12-10). The Dock row stays above the keyboard.

## Changing Use as, and existing installs

- Changing Use as later: Docks the user never edited switch to the other set; edited ones stay.
- Existing installs: every Dock gets the new set once, on the update that ships this. Edits are
  replaced.

## Not decided, on purpose

- Grids other than 10 cells: the items keep their cells; a narrower grid trims the pinned apps first.
- The weather with no location shows its placeholder glyph, as today.
- Order inside the tool pill: Navigation, Search, Keyboard.

## Order

1. The new default sets: layouts by Use as, readings, Linux apps unlinked, status at the top, the
   one-time replacement for existing installs, switching on a Use as change.
2. Portrait on the grid alone: every layout placed by `placeGrid`, the status stepping aside while
   typing; the fixed-rows path for rows goes.
3. The grid rail for landscape; the rest of the fixed-rows code goes.

## Pictures

`.grill/dock-defaults/round-3.html` (the spec round), on the board under Settled.
