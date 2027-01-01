---
status: accepted
date: 2026-10-27
---

# Legibility is one contract

Red on a light grey dialog was 1.00:1, and grey text was lost over a bright part of the wallpaper. Each fix had moved one pair of colours
against one ground, so the next pair nobody had listed failed the same way.

## Decision

1. **One table of pairs.** Every ink, ground and least contrast the terminal promises is listed in one place, and the palette is solved for all of
   them, by day and by night and at every Contrast level. It includes black, red and blue on ANSI white at 3:1, which is what dialog and whiptail draw.
   Green and yellow on white are left out, as in kitty and xterm.
2. **One measurement of the whole wallpaper is the default.** Ink is worked out from it for everything on glass, so nothing changes its colours because it was
   moved. It is measured again only for another wallpaper or scheme, and a moving wallpaper is measured from its still.
3. **Adaptive legibility** (off by default) measures behind each thing instead, where it rests. A window's text is then held to the darkest or
   lightest part of its window, whichever reads worse. The palette stays one for all terminals, always from the one measurement (`WindowWallpaper`).
4. **Contrast** (Softer, Default, Harder) sets how much contrast ink is held to, for the terminals and for the Dock, bars and keyboard alike.
5. **Neither switch changes glass.** Only Thicker glass behind text does ([0031](0031-one-look-and-what-may-differ.md)).
6. **Widgets, the keyboard and the drawer also even out the picture behind them** after the blur, as far as their ink needs, and less the
   more opaque they are. Terminals do not.
7. **One test holds every pair**, over a set of themes, each Contrast level and both ends of the ground.

## What is not promised

- With the one measurement, coloured text over a part of the wallpaper far from its average may fall short. Adaptive legibility is the answer to that.
- Over a window with both bright and dark parts, in a see-through Look by day, no ink may read on all of it.
- A Bare widget draws nothing behind itself, so on a busy wallpaper it may fall short. Its user chose that.

## Rejected

- **A fixed dark band under every pane**, and **a veil sized by the brightest spot**: both are darker than the sliders say.
