---
status: accepted
date: 2026-12-26
amended-by: 0080 (§3: the case also comes with the Assistant's page), 0100 (§6: the bars and the keyboard are as see-through as their glass)
---

# A CRT makes the chrome a television set, and only the panes are screens

_The colours of point 1 and what TFT and Starfield wear are replaced by
[ADR 0077](0077-every-screen-effect-dresses-the-controls.md)._

[ADR 0070](0070-a-screen-effect-is-one-layer-over-the-screen.md) laid a CRT's lines over the whole
Workspace and left the Dock, bars and keyboard in their glass. The developer missed what the old
deck look gave: a stack of equipment, a television over a recorder. Lines over a glass Dock do not
say that; a set is solid, and only its screen has lines. So 0070's points 1, 4 and 5 no longer hold
for the CRT effects. TFT grid and Starfield keep 0070 whole.

1. **The case** (`RetroCase`) is the palette of the plastic: bed, well, key, lamp, display. It is
   worked out from the theme's raised panel, so light, dark and Material You each get their own.
   `RetroCase.of` answers null for an effect that is not a television, and null is the whole
   off-switch: there is no setting of its own.
2. **One skin paints it** (`RetroCaseSkin`, one per window). A surface never draws plastic itself:
   it asks for a piece by what it is, a slab, a well, a key, a display or a cabinet. A new Dock
   reading gets its display by itself; a new thing to press draws `drawKey`, moves its print by
   `printShiftPx` and prints in `litInk` while lit, as `ToolDrawer` does.
   - *Slab*: the Dock, top row, status bar, keyboard bed.
   - *Well*: what holds icons (the pinned and frequent apps).
   - *Key*: what a finger presses; lit in the lamp's colour while it is on.
   - *Display*: what is read. Dark glass, everything on it in the tube's one colour.
   - *Cabinet*: the frame round a pane.
3. **It follows the slide.** `RetroCaseSkin#share` is 0 on Home and 1 on a Workspace, from the same
   place the veil's fade came from, and the pieces fade over the glass by it. `RetroStage`, one per
   window, holds the skin and both veils and moves them together; the activity tells it when the
   stack moves and when the setting or the theme may have changed, and is told what to ink again. Home's Dock and
   widgets stay glass; a Float there keeps its cabinet.
   The Dock's ink is chosen on its glass, which says nothing of the plastic: a pale ink over a dark
   wallpaper is unreadable on a light case. So `BarDrawKit#followCase` turns the bar's own ink and
   accent into the case's print and lamp by the same share. What is not drawn again on each frame
   (the clock's face, the keyboard's handle, a title line) changes over once, midway
   (`RetroCaseSkin#inkOn`, `lampOn`).
4. **The lines are the panes' own.** With a case worn the screen veil draws nothing by itself and each
   pane draws its lines, as a Float on Home always did. A pane that is no terminal (a Linux window, the
   Display) borrows the veil's painter for its own box (`RetroVeilView#drawOver`). A bare window's
   picture runs on round the screen, so a second veil lies on the ground, under the panes and the
   chrome (`retro_ground`), leaves out the bare panes and comes and goes with how bare the window is:
   there is no seam at the Dock or the status bar.
5. **A cabinet takes no room from a terminal.** It is drawn in the edge the text already keeps
   clear, so turning an effect on still never resizes one. A bare pane, a Linux window and the
   Display have none. A Terminal widget with a CRT of its own has one while its **Outline** is on
   (2026-12-28), nearly square whatever the Look's corners; with Outline off it stays a plain card.
   Where the Look's corners are too tight to leave the case room (under 18 dp), that widget's terminal
   gives it some, and is resized once as the case comes or goes.
6. **The keyboard is plastic before it is anything else**, except where the user chose its colours:
   those stay, as they do over a window's colours. It is solid until the person sets the Opacity its
   card in edit mode shows (its own, or the Dock's in the Docked style); then its bed and keys let
   some of its glass through, never so much that the letters are hard to read
   (`RetroCase#keyboardBed`, `keyboardKey`). A thin Look or Global leaves it solid
   (`TrmxKeyboardLook#plasticPercent`), and the Dock is always solid. In the Docked style the Dock's
   slab runs on behind the keyboard, and gives way to the keyboard's bed as it rises (`GlassFoot`).
7. **The command palette is a piece of the set** (2026-12-26). It grows out of the Dock and is typed
   on the keyboard, so over a Workspace it is a slab too: its search line is a display, its chips are
   keys and the picked one is lit. On Home it is glass, as everything there is. The other sheets
   (drawer, menus) stay glass: they are not part of what one types on.

## Considered

- **The old deck look's code**: it was laid out for a status bar on every page and one fixed Dock,
  and each surface painted its own share of it.
- **A switch for the solid Dock**: one more setting for a look nobody wants half of.
- **The lines over the plastic too**: it reads as a picture of a set, not as a set.
