---
status: accepted
date: 2026-10-21
---

# The launcher's own widgets: one Clock, measured ink, a small set

Two clocks had numerals of their own, and no widget checked its words against what lay behind them: text vanished on glass and on dark
wallpapers.

## Decision

1. **One Clock** with several faces, drawn by one renderer that the Dock's clock uses too. Each keeps its own choice of face.
2. **Widgets measure their ink** as the Dock does, at 4.5:1 for text and 3:1 for large numerals, against the glass or the wallpaper behind them.
   Where glass cannot be shown, the card is solid.
3. **A small set**: Clock, Calendar, Weather, Device, Notes, Notifications, Terminal and Glance, beside others that earn a place. A kind's stored
   id never changes: an old one opens the widget that took its work over.
4. **Bare**, without a card, is offered on every widget with a Glass row. Glance is always Bare.
5. **The Terminal's edge line is a switch**, Outline. Until it is moved it is on while the widget is Bare, and it is measured on the terminal's
   own ground.
6. **On glass a terminal's ground is the card's only tint**, as see-through as every widget's card. Only Thicker glass behind text thickens it.

## Rejected

- **Copies of the faces for the Dock and the widget**: they part with the first fix.
- **A contrast check of each widget's own**: two things on one wallpaper could then choose opposite inks.

The research is `docs/research/widget-redesign-2026-10-21.md`.
