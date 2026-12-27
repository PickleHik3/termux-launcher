---
status: accepted
date: 2026-11-22
amends: 0031 (the one look: glass values become physical parameters; Grain, Rim, Edge and Vibrancy leave the editor and are set by the presets)
---

# Glass is a physical material; its controls scale physical parameters

Research: [`docs/research/glass-realism-2026-11-22.md`](../research/glass-realism-2026-11-22.md).

Our glass read as a graphics effect, not as glass: widget rims that look stitched together, thick,
soft, saturated "neon" edge bands, and slow swipes that look artificial. The research traced each to
a stylisation and the compensations built around it. Built-in widgets drew two rims (the shader's
light and a stroke over it); the rim multiplied the backdrop's own colour by up to `1 + 1.6 × 2.25`
in gamma space; Slide thickened its leading band and added a glint with speed
(`GlassMotionLight`). About 35 pieces of code (research §5) existed to make that rim behave, and each
new complaint added another.

## Decision

1. **Glass is modelled as a physical slab.** One rounded-box signed distance gives the slab's
   outline, its bevel or lens profile, its normal and its rim, the same everywhere: no per-edge or
   per-corner logic. Refraction is Snell's law through the slab's thickness, light is computed in
   linear light, output is premultiplied, and the edge samples the sharp frame. The rim is drawn
   once, by the shader, matched to the view's clip outline.
2. **The realistic look is the default on every glass surface** (panes, widgets, dock, keyboard,
   sheets, bars, chips). Small pieces get a lens proportional to their size.
3. **The controls are physical parameters, scaled past realism for a dramatic look.** Frost (surface
   roughness) and Opacity stay per surface; Depth (thickness and lens) and Shine (light intensity,
   with a little dispersion at the high end) are app-wide. Presets (Clear, Frosted, Tinted, Solid,
   Liquid, plus Custom) set everything else.
4. **Motion comes from the page's pose, not its speed.** A translation changes nothing in the glass;
   a turn, tilt or scale changes it the way it would change real glass. Reduced motion and Animation
   speed Off keep the glass flat. No sensors.

## Consequences

- The compensations for the stylised rim are gone; the capture pipeline, its guards and the
  SurfaceView recording rule stay (research §5.3, ADR 0029).
- Existing users' settings were mapped to the nearest physical value; nothing was reset.
- Living glass (the speed spring) and its Settings toggle are removed.
- A new look complaint is answered by a physical parameter or a preset, not by a new gain or an
  overlay. A request for a stylised look is a slider end or the Liquid preset.
- Default numbers are tuned by eye on pong and frozen in one pure parameter class with tests.

## Amendments (rules as they stand)

**Lit by its surroundings (2026-11-23).** Supersedes the fixed room light of decisions 1 and 4.
- The glass has no fixed light. The lens zone reflects the blurred wallpaper just outside its outline
  (one tap at the pixel mirrored out across the outline), weighted by Schlick Fresnel from the slab's
  normal, in linear light, added and never multiplied. A bright patch next to a surface brings its
  colour into that edge; a dark one brings nothing. A faint constant sky tone stays as a floor.
- The rim is an even line, the same on every side; a finger still lights it.
- Under a turn the reflected patch follows the slab's normal; there is no glint.
- Shine scales how much of the wallpaper's light shows in the glass.
- The fixed light's terms stay as debug tuning keys that ship at 0.

**The under-light marks the focused window (2026-12-03).** The focus cue (ADR 0037) is part of what
the glass shows, not a stroke, gain or overlay.
- The glass has one light of its own beneath it: a lamp under the slab whose light runs nearly flat
  along the underside (grazing). It is used only for the focused window.
- The edge bends the eye's ray into it. Through the flat face the ray never meets a grazing light;
  through the edge's lens zone the Snell bend leans the ray, and the seen share is the refracted
  ray's lean as a share of the steepest lean the index allows, cubed (`LEAN_POWER` 3). So the light
  is whole where the bevel stands at the outline, fades within a dp or two, parts into colours with
  the dispersion, and is let through by the same Fresnel as the picture. The rim's even line stays
  over it. Depth is the one control for it (a thicker slab leans the ray further).
- A lamp beneath the outline would never be seen (a convex edge bends every ray inward), and one
  further in shows as a ring of constant width; only a light whose share follows the bend gives an
  edge light with the slab's physics.
- Its colour is the accent (the Look's rim colour when set), in linear light. It is an emitter
  (`UnderLight.LAMP_RADIANCE` 1): where a ray meets the whole lamp it sees the accent's own colour.
  Strength is `FocusRim`'s: whole for the focused window among others, `QUIET` for a lone window with
  Rim on, nothing otherwise. It changes in a step on a focus change; nothing repaints at rest
  (`UnderLightTest`).
- Where the glass cannot show the light, the drawn rim is the cue: Opacity 100 (Solid), Blur 0,
  Depth 0, no wallpaper to sample, below Android 13, or where the program cannot run. There the window
  wears the thin drawn rim (`FocusGlowDrawable` RIM at `FocusRim.cueStrength`); the cue never
  vanishes.
- **Halo** (`FocusHalo`): the same light spilling a few dp past the edge: four 1 dp rings of the
  accent from alpha 0x30 halving outward, at the cue's strength. It lies outside every slab, so the
  page draws it beneath its windows, in a layer of its own that scrolls with them: the cut that keeps
  the next window out of sight leaves it whole. It shows wherever the cue does (Opacity 100 included),
  never on a Float, and is drawn again only when a lit window moves or its light changes.

**Grain, Edge width and the Looks under Terl (2026-12-09).** "No new sliders: three glass controls"
no longer holds for edit mode's Global card (`project-docs/active/dock-editor-polish-2026-12-08.md`).
- Opacity, Blur and Tint show under every Look with what it wears. Moving one makes Custom of the
  worn Look and wears it; own values, Depth and Edge brightness stay.
- Grain is an app-wide control in Blur's eight stops. Until set, it is each surface's Blur stop's; a
  pick of a shipped Look puts it back to that.
- Shine is named Edge brightness. Vibrancy, Rim and Dispersion stay out.
- Edge width is app-wide: the lens zone's share of a small piece's short side, 10% to 50%, 25% by
  default. The dp ceiling (32 dp at 25%) is kept and moves with the share. Without a ceiling, pieces
  meeting at a seam (Peek card and foot, dock and keyboard) would each bend by their own short side
  and their pictures part (`PeekCardFootGlassTest`); dropping it needs the zone taken from the
  joined surface, and is left for the developer.
- Shipped Looks (2026-12-13): Clear is Opacity 8, Blur and Grain 2 of 8, Depth 60, Edge brightness
  60, Edge width 25. Prism is Opacity 0, Blur and Grain 1 of 8 (none), Depth 100, Edge brightness 80,
  Edge width 40. Frosted, Tinted and Solid carry Edge width 25. A pick sets Depth, Edge brightness
  and Edge width together; Undo puts all three back. A new install wears Frosted. v1's presets in the
  Appearance editor keep their numbers, Liquid included.
- A glass asks for its Live picture whenever its tint lets anything through, at any Blur
  (`SheetGlass.asksLive`); only the stored frame needs a Blur. Every Live glass (bar, sheets,
  keyboard, palette, Floats) draws through the program; its half-scale bend pass counts with its
  effect layer in the residency's area budget (`LiveBackdrop.bendAreaPx`), and each RAM tier's
  screens grow by that quarter (`GlassResidency.BEND_SHARE`). A tile stays on the parity route and
  bends its stored frame as it draws it; at no Blur it takes the sharp frame, and a bare glass keeps
  a frame that bends (`GlassStack`).
- Edge brightness past the default lights the rim's crisp line alone: the lens zone's reflection
  stops at the glass as it ships (`GlassSlab.reflectShine`), since taking it to 2.5 times read as a
  milky wash.
- A Look wears the same numbers on every surface by default (2026-12-12). The legibility floors (bar,
  keyboard and sheets lifted toward their opacity floors, raised surfaces given a least Blur) apply
  only while Global › Reading › **Thicker glass behind text** is on (`TrmxLookStore.readableGlass`,
  `terl.look.readable_glass`, absent is off). Edit mode's own bar and cards stay floored either way.
  Amended 2026-12-17 (ADR 0031, "Glass tiers"): raised glass wears its least Blur in every Look,
  switch or not; the switch lifts only the Opacity floors.
