---
status: accepted
date: 2026-12-07
---

# Edit mode shows a miniature

At full size a card covered what it changed, and small things side by side were hard to hit.

## Decision

1. **The live desktop is drawn small over one sheet**, by one transform. It is never a picture. One mapper (`editmode/MiniatureMapper`) turns every point of the screen into one of the desktop: a raw position handed to a provider is a fault.
2. **A strip names what can be edited**: Global, Wallpaper, Home, Workspace, Dock, Keyboard. It is the plain way to each.
3. **A tap in the miniature picks the surface under it**, with at least 44 dp to hit. Widgets are things of their own, moved and sized there. No other touch reaches the desktop: nothing scrolls, opens or turns. Buttons beside it change the page.
4. **A card's groups are tabs**, so the sheet never scrolls far.
5. **The sheet follows the finger** and settles at the nearer of two heights, or the way it was thrown. `editmode/SheetRise` owns its height.

## Rejected

- **A sheet that stays at any height**, and one that only its handle moves: tried side by side, and not picked.
