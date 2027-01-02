---
status: accepted
date: 2026-12-22
---

# Each pane is a screen of its own

What the Dock, the bars and the keyboard wear while a screen effect is on is [0074](0074-a-crt-makes-the-chrome-a-television-set.md).

## Decision

1. **Each pane runs its own program** (`PaneRetroEffect`): the bend, the glow, the colour, the darker edge and the lines. A pane that is no terminal, such as a Linux app, gets its lines from the one painter (`RetroVeilView`).
2. **A pane that moves keeps its finished picture** until it stands. Android works a render effect out again whenever another part of its view shows, which in a slide is every frame.
3. **Turning an effect on resizes no pane's terminal.** The corners that a bend leaves show the pane's own glass.
4. **What a finger points at is what it sees**: touches, the mouse, the cursor trail and the selection handles go through the same bend (`ScreenBend`).
5. **Strength and Screen curve are two settings.** Strength moves every effect, curve only a CRT's bend, down to flat.
6. **On a light ground text is ink**: no glow, and a darker colour.
7. **Starfield is drawn under the text by the pane**, so it needs no glass.
8. **The wallpaper in a pane's glass bends with its text.** The outline, the rim and the title bar do not: they are the set, not the tube. A bare window's glass runs on round the screen by the same map, so there is no seam.
9. **A Float follows the terminals' effect; a Terminal widget has its own**, none until chosen.

## Rejected

- **One effect over the whole window**: it bends the Dock and the keyboard under the finger, and every changed character would redraw all of it.
