---
status: accepted
date: 2026-12-07
amends: 0052 (how a thing is reached and where the Dock is arranged)
---

# Edit mode shows a miniature

Spec: `project-docs/active/edit-mode-miniature-2026-12-07.md`, with the reviewed prototype beside
it (direction approved by the developer on 2026-12-07). Builds on ADR 0052, whose rules stand
except where this one names them. Applies under Terl.

ADR 0052 edited the screen at full size: a tap selected the smallest thing under the finger and its
card rose over the lower part of the screen. The card covered what it changed, small things (a Dock
item, a reading) were hard to hit beside each other, and a surface with no place on the page in
front could only be reached through the selection's list.

## Decision

1. **The desktop is drawn as a miniature above one sheet.** The live shell is drawn scaled at the
   top through one canvas transform; nothing is a picture of it. One sheet under it holds the
   selected card, at two heights; the miniature shrinks as the sheet rises. One mapper turns
   screen positions into desktop positions for every touch.
2. **A strip of seven surfaces comes back**: Global, Wallpaper, Home, Workspace, Dock, Status,
   Keyboard, in that order. This amends ADR 0052 §3, which removed edit mode's chips: the bar still
   names the path and opens the list, and the strip is the plain way to a surface.
3. **The miniature's targets are surfaces, not their smallest parts.** A tap in the miniature
   selects the surface under it, with a touch box of at least 44 dp. This amends ADR 0052 §1
   ("the smallest thing under the finger") for the miniature; widgets on Home stay things of their
   own, moved after a hold.
4. **The Dock is arranged on a board.** Dock rows and items are not targets in the miniature. The
   Dock card's Arrange opens the Dock at full size as a board of cells, where an item is held and
   carried, sized by its handles, and dropped on a bin to remove it, with a shelf of things to add
   in the sheet. This amends ADR 0052 §2 ("the Dock is edited the way widgets are") and the
   consequence that removed a Dock screen of its own: Arrange is a pose of edit mode, with the same
   bar, journal and Undo, not a second editor.
5. **Cards hold tabs.** A surface has one card whose groups are tabs, so the sheet never scrolls
   far; the tab in front is carried over a rebuild with the selection.

Unchanged from ADR 0052: every change applies at once into one journal; Done and Back both leave;
the wallpaper is set on the phone on Done; one Add sheet; the doors; looks through
`surfaces/EditSurfaceLook`.

Amended 2026-12-08 (spec `dock-editor-polish-2026-12-08.md`): §4's Arrange is no longer a pose
with a door of its own. The board is the Dock card's **Layout tab**: choosing the tab stands the
board in the miniature's place, the strip of §2 stays under it, and every door into Dock editing
opens that tab. The word Arrange, its "Arrange items" row, the grid glyph, the quick add menu on
a held empty cell, the Add sheet's Dock section and the Dock card's own Cells, Rows and Row height
rows are gone; the Grid row on the tab is the one place the grid is set.

Amended 2026-12-24 (developer: the miniature "should only be shifting selection of the surface being
edited"): a press that travelled, or a second finger, used to be handed to the desktop so that pages
still turned under a swipe. That let the miniature be used: a terminal scrolled, a window was dragged,
a Linux app was touched. Now no touch, hover or wheel on the miniature reaches the desktop, and a press
that begins while edit mode is up is on no bar, seam or pane where those stand at full size. A tap
selects; widgets are still moved and sized, which is edit mode's own touch. Pages are changed with the
buttons beside the miniature, where a tap on the lit one steps to the next page. A tap on the Dock selects it like any surface, where
it opened Edit Dock at once: that is a row of its card.

Amended 2026-12-28 (developer: "it just feels like it does not follow the finger"; picked from a page of
three to try): §1's two heights are where the sheet rests, not the only places it stands. A drag on the card
or its handle used to set off a fixed glide and spend the rest of the drag. Now the sheet goes by the
finger's own travel, the miniature with it, and the same drag scrolls the rows once the sheet stands raised;
down, the rows come back first. Let go, it settles at the nearer height or the way it was thrown, and a hard
flick up runs on into the rows. Not picked: a sheet that stays at any height, and one only its handle resizes.
`editmode/SheetRise` alone owns the height, `SheetDrag` holds the rules.

## Consequences

- Geometry is pure in `editmode/MiniatureGeometry` (rest, raised, side by side in landscape, and
  the board's pose); views apply its answers, and every leave path puts the shell back at full size.
- Every coordinate reaching a thing goes through `editmode/MiniatureMapper`; a raw screen position
  handed to a provider is a defect.
- Glass and blur inside the miniature are drawn by the live surfaces themselves, so their cost
  while editing is the desktop's own; to measure on pong.
