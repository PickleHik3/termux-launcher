---
status: accepted
date: 2026-12-18
---

# Glass is resolved per wearer and handed out by the Glass service

Four faults in glass kept coming back: a surface wore its neighbour's look, ink was measured on a ground the surface does not show, glass read in every Look only with some blur, and a surface changed its picture as it landed. Each came from a rule
that was applied in several places.

## Decision

1. **Glass is resolved for its wearer.** There are nine: the tiled window, the Float, the Home widget, the Dock, the docked and the floating keyboard, the sheet or popup, the drawer, and edit mode. A caller names its wearer and gets all it wears: Opacity, Blur, grain, tint, corners and the fills that
   follow. Tiers, floors and own values are decided in there. The resolver is pure and measures nothing.
2. **There is one way into the service.** A surface gives its view and its wearer and gets a handle. The service owns the kind, the layers, the picture and the release, and draws the stored frame until a picture is ready or where one is refused. A window's glass also names its pane, because its route comes first.
3. **One module paints the glass**, and the rim has one owner.
4. **Ink is asked of the service for a place**, and answered from the ground that the surface was given and the glass its wearer wears.

## Rejected

- **Callers that pass a surface and a tier**: a wrong tier is how a neighbour's look arrives.
- **Floats and tiled windows as surfaces of their own in settings**: a surface there is what holds its own values.
