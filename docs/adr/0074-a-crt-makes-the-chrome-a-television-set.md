---
status: accepted
date: 2026-12-26
---

# A screen effect dresses the controls as equipment, and only the panes are screens

Lines over a glass Dock do not say "a television over a recorder". A set is solid, and only its screen has lines.

## Decision

1. **The case** (`RetroCase`) says what the controls are made of. None, for no effect, is the whole off-switch. The styles are [0077](0077-every-screen-effect-dresses-the-controls.md).
2. **One skin paints it** (`RetroCaseSkin`). A surface asks for a piece by what it is and never draws plastic itself: a *slab* (the Dock, the top row, the keyboard's bed), a *well* (what holds icons), a *key* (what is pressed, lit while it is on), a *display* (what is read) or a *cabinet* (the
   frame round a pane).
3. **It comes with the place** ([0080](0080-a-screen-effect-reaches-the-assistants-page.md)): none on Home, whole on a Workspace, and fading in between. `RetroStage` moves the skin and the lines together. The Dock's ink and accent turn into the case's print and light by the same share. What is not drawn
   again on each frame changes once, midway.
4. **The lines are the panes' own.** A bare window's picture runs on round the screen, under the chrome, so there is no seam at the Dock.
5. **A cabinet takes no room from a terminal**: it stands in the edge the text keeps clear anyway. A bare pane, a Linux app and the Display have none. A Terminal widget with an effect of its own has one while its Outline is on; where the Look's corners are under 18 dp, its terminal gives the case some room and is resized once as the case comes or goes.
6. **The keyboard is plastic first**, except where the user chose its colours. How much shows through is [0100](0100-a-screen-effects-controls-are-as-see-through-as-their-glass.md).
7. **The command palette is a piece of the set** over a Workspace, because it grows out of the Dock. The other sheets stay glass.

## Rejected

- **A switch for the case**: one more setting for a look nobody wants half of.
- **The lines over the plastic too**: it reads as a picture of a set.
