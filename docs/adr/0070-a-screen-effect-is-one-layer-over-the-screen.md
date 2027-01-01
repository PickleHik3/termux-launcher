---
status: accepted
date: 2026-12-22
amended-by: 0074 (points 1, 4 and 5 for the CRT effects), 0077 (points 1 and 5 for TFT and Starfield)
---

# A screen effect is one layer over the screen, and each pane bends and lights its own picture

_For the CRT effects points 1, 4 and 5 are replaced by
[ADR 0074](0074-a-crt-makes-the-chrome-a-television-set.md): the chrome is solid and only the panes
have lines. For TFT and Starfield points 1 and 5 are replaced by
[ADR 0077](0077-every-screen-effect-dresses-the-controls.md). No effect has a veil over its panes since,
so of point 3 only the pane's own program is left: it draws its lines everywhere as on Home, and a pane on
the move holds the picture it has, lines and all, until it stands._

A terminal's screen effect used to be drawn by every surface for itself: each pane, the Dock, the
top bar and the keyboard ran its own copy of the CRT program and lined its scanlines up with the
others. A pane also gained a solid bezel with margins, a dark tube face behind the bent corners and
a recess, and the bars took an opaque "deck" look with push-button keys. On the new Dock this broke:
its top row and the floating pills have no ground of their own, text runs under both, and the
borders showed as black corners and strips of a different tint.

1. **One layer, the screen veil** (`RetroVeilView`), lays the scanlines, the phosphor stripes and
   the tint (or the TFT grid) once, over panes, top row, pills, Dock and keyboard. Whatever passes
   under a clear bar is lined with it. It fades with the stack's share: whole on a Workspace, gone
   on Home.
2. **It also draws behind the window's clear pixels** (`RetroVeil.BEHIND_AGSL`), since multiplying
   leaves a clear pixel clear and the system's wallpaper would show unlined between panes. The
   tint there is worked out from the sharpest stored wallpaper frame already in memory, so a gap is
   the colour of the glass beside it on any wallpaper. Where a Linux app's or the Display's surface
   stands behind, and with no frame, it is worked out for a mid tone.
3. **A pane's own program** (`PaneRetroEffect`) keeps what belongs to one screen: the bend, the
   glow, the phosphor colour and the vignette. It divides out what the veil will lay over it, so
   text keeps its brightness. A Float on Home has no veil over it: it draws its own lines, and its
   slot multiplies the glass and titlebar by the phosphor (`RetroVeil.glassTint`), by as much as
   the veil leaves. On the move the frame holds the finished picture as a layer
   (`PaneContentFrame#setCarried`): Android works a render effect out again whenever another part
   of its view shows, which on a slide is every frame. The picture is made once, for a whole veil
   with its lines averaged, and the veil's fade only scales the layer (`RetroVeil#carryScale`).
4. **No bezel, margins, recess or tube face.** Turning an effect on never resizes a terminal. The
   corners a bend leaves show the pane's own glass.
5. **The deck look is gone.** The Dock, bars and keyboard keep the Look they have.
6. **What a finger points at is what it sees.** Touches, the mouse, the cursor trail and the
   selection handles go through the same bend (`ScreenBend`).
7. **Strength and Screen curve** are two settings: strength moves every effect, curve only a CRT's
   bend, down to flat.
8. **On a light ground text is ink**: no glow, and a darkened phosphor.
9. **Starfield is drawn under the text by the pane**, so it needs no terminal glass, and the glass
   programs no longer take the wallpaper's stars off what they sample.

10. **The wallpaper in a pane's glass bends with its text** (`ScreenCurve`, one more input of the
    glass program). The slab's outline, rim and titlebar do not: they are the set, not the tube. A
    bare window's glass runs on round the screen by the same map, so there is no seam at the pane.
11. **A Float follows the terminals' effect; a Terminal widget has its own**, none until chosen in
    its settings. Strength and Screen curve are shared by all of them.

This replaces waves 6 to 8 of `project-docs/active/agsl-crt-trail-effects-2026-11-02.md`: the tube
face, the solid bezel the developer asked for on 11-03, and the deck look.

## Considered

- **Each surface lines itself** (as before): the clear top row and pills have nothing to line, and
  every new surface has to join by hand.
- **One effect on the whole window**: one bend for the whole screen, but it would bend the Dock and
  keyboard under the finger, and every changed cell would redraw the window through the program.
