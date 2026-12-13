---
status: accepted
date: 2026-11-22
amends: 0031 (the one look: its glass values become physical parameters; Grain, Rim, Edge and Vibrancy leave the editor and are set by the presets)
---

# Glass is a physical material; its controls scale physical parameters

Research: [`docs/research/glass-realism-2026-11-22.md`](../research/glass-realism-2026-11-22.md).
Spec: [`project-docs/reference/glass-physical-material-2026-11-22.md`](../../project-docs/reference/glass-physical-material-2026-11-22.md).

Our glass reads as a graphics effect, not as glass. On pong the developer pointed at three
things: widget rims that look stitched together (corners that do not match the straight edges),
thick, soft, saturated "neon" edge bands, and slow swipes that look artificial. The research
traced each to a stylisation and the compensations built around it:

- Built-in widgets draw two rims: the shader's light, and a stroke drawn over it
  (`BuiltinWidgetView` sets the slab's rim). The shader turns its light round a corner 1.5× the
  drawn radius, and puts the colour split only at the corners (`cornerWeight`).
- The rim multiplies the backdrop's own colour by up to `1 + 1.6 × 2.25`, in gamma space, over
  the blurred frost, and still shows about 20% at 4 dp, about 10–15 px on pong (iOS fades within
  2–6 px).
- Slide moves a pane only sideways, which leaves real glass unchanged; ours thickens its
  leading band and adds a glint with speed (`GlassMotionLight`).

About 35 pieces of code (listed in the research, §5) exist to make that multiplied, blurred rim
behave: the gain, its tint boost, clipping holds, the pale-backdrop cut, the grey lift, the bold
fringe, parity filters that re-add baked colours. Each new complaint so far has added another one.

## Decision

1. **Glass is modelled as a physical slab.** One rounded-box signed distance gives the slab's
   outline, its bevel or lens profile, its normal and its rim, the same everywhere: no per-edge
   or per-corner logic. Refraction is Snell's law through the slab's thickness, light is a fixed
   room light computed in linear light, output is premultiplied, and the edge samples the sharp
   frame. The rim is drawn once, by the shader, matched to the view's clip outline.
2. **The realistic look is the default on every glass surface** (panes, widgets, dock, keyboard,
   sheets, bars, chips). Small pieces get a lens proportional to their size.
3. **The controls are physical parameters, scaled past realism for a dramatic look.** Frost
   (surface roughness) and Opacity stay per surface; Depth (thickness and lens) and Shine
   (light intensity, with a little dispersion at the high end) are app-wide. Presets (Clear,
   Frosted, Tinted, Solid, Liquid, plus Custom) set everything else. No new sliders: a normal
   user gets three glass controls.
4. **Motion comes from the page's pose, not its speed.** A translation changes nothing in the
   glass; a turn, tilt or scale changes it the way it would change real glass. Reduced motion
   and Animation speed Off keep the glass flat. No sensors: the room light is fixed.

## Consequences

- The compensations for the stylised rim go with it (research §5); the capture pipeline, its
  guards and the SurfaceView recording rule stay (research §5.3, ADR 0029).
- Existing users' settings are mapped to the nearest physical value; nothing is reset.
- Living glass (the speed spring) is removed; the Settings toggle goes.
- A new look complaint is answered by a physical parameter or a preset, not by a new gain or an
  overlay. A request for a stylised look is a slider end or the Liquid preset.
- Default numbers are tuned by eye on pong and frozen in one pure parameter class with tests.

## Amendment 2026-11-23: lit by its surroundings

Decisions 1 and 4 said the glass is lit by a fixed room light. Tuning on pong, the developer
turned that light off everywhere (the lens zone's specular drew "a thick milky line under the top
border of every glass surface"; the rim's lit side and the turn's glint went with it) and asked
for the light to come from the wallpaper instead: "I don't like the global light shimmering from
a set place. Is it possible to have the light dependent on the wallpaper? Like the bright areas
with colours just come into the glass instead of an invisible white light."

- **The glass has no fixed light.** It is lit by its surroundings: the lens zone reflects the
  blurred wallpaper just outside its outline (one tap at the pixel mirrored out across the
  outline), weighted by Schlick Fresnel from the slab's normal, in linear light, added and never
  multiplied. A bright, colourful patch next to a surface brings its colour into that edge; a
  dark one brings nothing. A faint constant sky tone stays as a floor.
- **The rim is an even line**: its baseline white and dark line, the same on every side. A
  finger still lights it.
- **Under a turn** the reflected patch follows the slab's normal, so the edge going away sees
  further out; there is no glint.
- **Shine** scales how much of the wallpaper's light shows in the glass.
- The fixed light's terms stay as debug tuning keys that ship at 0.

## Amendment 2026-12-03: a light beneath the slab marks the focused window

The focused window's cue was drawn over the window: an accent glow band and a lit rim line, with a
darker hairline beside it (`FocusGlowDrawable`). On the Terl desktop the developer asked for it to
be glass: "the glass pane edge light looks kind of artificial ... for the focussed terminal i
meant ... check the adrs on glass and light, i want realistic glass, maybe bend the light more and
place it under the glass instead of above it, so it has real physics".

- **The glass gains one light of its own, beneath it: the under-light.** It is a lamp under the
  slab whose light runs nearly flat along the slab's underside (grazing). It is used for one thing,
  the focused window (ADR 0037's focus cue), and it is part of what the glass shows, not a stroke,
  a gain or an overlay.
- **The edge bends the eye's ray into it.** Through the flat face the ray from the eye goes
  straight down and never meets a grazing light. Through the edge's lens zone the same Snell bend
  that shifts the picture leans the ray over, and the further it leans, the more of the lamp it
  meets in place of the wallpaper beneath: the seen share is the refracted ray's lean, as a share of
  the steepest lean the index allows, cubed (`LEAN_POWER`). So the light is whole where the bevel
  stands up at the outline, fades within a dp or two to nothing well before the face, parts into colours with the
  dispersion (each channel leans by its own index), and is let through by the same Fresnel as the
  picture. The rim's even line stays over it unchanged (fixed material).
- **Depth bends it more.** A thicker slab leans the ray further across more of the zone, so the
  light reaches deeper and brighter; Depth stays the one control for it, no window-only knob.
- **Why grazing and not a lamp lying beneath the outline.** A convex edge bends every ray inward:
  a lamp under the outline is never seen through the lens, and a lamp further in shows on the flat
  face as a ring of constant width. Only a light whose share follows the bend gives an edge light
  with the slab's physics.
- **Its colour is the accent** (the Look's rim colour when one is set), in linear light, so it
  reads on light and dark grounds alike: where the ray meets the lamp it sees the lamp's colour
  instead of the ground. Its strength is `FocusRim`'s: whole for the focused window among others,
  `QUIET` for a lone window with Rim on, nothing otherwise. It changes in a step on a focus change
  and nothing repaints at rest.
- **Where the glass cannot show the light, the drawn rim is the cue.** At Opacity 100 (Solid) the
  window is opaque; at Blur 0, at Depth 0 (no lens zone), without a wallpaper to sample, below
  Android 13, or where the program cannot run, the glass cannot show the lamp. There the window
  wears the thin drawn rim (`FocusGlowDrawable` RIM at `FocusRim.cueStrength`), and nowhere the
  light is lit: the focus cue never vanishes. A Float's glass on the Live route does not run the
  program yet, so a Float wears the drawn rim until its Live glass refracts
  (branch `feat/glass-live-refraction`); then it takes the same light.
- **The lamp is an emitter** (`UnderLight.LAMP_RADIANCE`): where a ray meets the whole of it, it
  sees the accent's own colour (radiance 1), brighter than a dark ground it replaces, and the share
  seen follows the lean cubed (`LEAN_POWER` 3): a lamp this flat is met mostly by the steepest
  leans, the bevel's outermost dp or two. Both are physical terms; no gain or overlay is added on
  top. (Pong, 2026-12-04: at radiance 1.6 and the lean's first power the light filled the whole
  zone, about 40 px in at 1080 wide, and read as too strong; now at Depth 6 to 24 dp a sixth to
  three fifths shows at the outline, under a tenth by 2 dp, under 3% by 4 dp, `UnderLightTest`.)
- **A faint halo outside the outline** (`FocusHalo`): the same light, spilling a few dp past the
  edge it catches, four 1 dp rings of the accent from alpha 0x30 halving outward, at the cue's
  strength. It is not glass and lies outside every slab, so the page's strip draws it beneath its
  windows, where the outline cannot clip it and a neighbour's glass stays over it; it shows where
  the cue does, Opacity 100 included, never on a Float. It is drawn when the strip records, which a
  lit window asks for when it moves, so nothing repaints at rest.

## Amended 2026-12-09: Grain and Edge width under Terl, and the Looks

"No new sliders: a normal user gets three glass controls" no longer holds for edit mode's Global
card (`project-docs/active/dock-editor-polish-2026-12-08.md`, "Global card and Looks"):

- Opacity, Blur and Tint show under every Look with what it wears. Moving one makes Custom of
  the worn Look (its three numbers) and wears it; own values, Depth and Edge brightness stay.
- Grain returns as an app-wide control in Blur's eight stops. Until it is set the grain is each
  surface's Blur stop's, as before; a pick of a shipped Look puts it back to that.
- Shine is named Edge brightness. Vibrancy, Rim and Dispersion stay out.
- Edge width is new and app-wide: the lens zone's share of a small piece's short side, 10% to
  50%, 25% by default. **Not as specified:** the spec asks for no dp ceiling. The ceiling (32 dp at
  25%) is kept and moves with the share, so 50% is twice as wide on every size and the default
  is the glass as shipped. Without a ceiling two pieces that meet at a seam (the Peek card and
  its foot, the dock and the keyboard) each bend by their own short side and their pictures part
  along the seam (`PeekCardFootGlassTest`). Dropping the ceiling needs the zone taken from the
  joined surface, not from each piece; left for the developer to decide.
- Terl's Looks: Clear wears what Liquid wore (Opacity 8, Blur 7 dp, Depth 90, Edge brightness
  85). Prism stands in Liquid's tile (Depth 100, Edge brightness 100; first 4 and no
  blur, then from 2026-12-11 Opacity 10 and the first frost stop's 5 dp Blur, so what stands on it
  reads on glass: clear glass with very dramatic light, the developer's words). A new install wears Frosted. An install wearing Clear or Liquid wears the
  new Clear, taking its slab and light only where it still had the old Clear's
  (`StoredTerlLookStore.adoptLooks`, once); no appearance reset is raised. v1's presets in the
  Appearance editor keep their numbers, Liquid included.
- 2026-12-13 (the developer): Clear is Opacity 8, Blur and Grain 2 of 8, Depth 60, Edge
  brightness 60, Edge width 25; Prism is Opacity 0, Blur and Grain 1 of 8 (none), Depth 100,
  Edge brightness 80, Edge width 40. A shipped Look now carries an Edge width too, set by a pick
  with its Depth and Edge brightness (Frosted, Tinted and Solid the default 25); Undo puts all
  three back. Installs already wearing Clear or Prism take the new Opacity and Blur at once and
  the new slab and light at their next pick; nothing adopts them. A glass asks for its Live
  picture whenever its tint lets anything through, at any Blur, as the Home widget cards' does
  (`SheetGlass.asksLive`); only the stored frame needs a Blur. With none the Dock drew a bare
  rim and the panes none. Every surface now bends as the widgets do (the developer: "increase
  the memory budget as much as needed so that all surfaces will look the same"): every Live
  Trmx glass (the bar, sheets, keyboard, palette, Floats) draws its picture through the program,
  its half-scale bend pass counted with its effect layer in the residency's area budget
  (`LiveBackdrop.bendAreaPx`), and each RAM tier's screens grow by that quarter
  (`GlassResidency.BEND_SHARE`): 6.5 MB more at most on pong. A tile stays on the parity route
  and bends its stored frame as it draws it, at no layer cost; at no Blur it takes the sharp
  frame, and a bare glass keeps a frame that bends (`GlassStack`).
- 2026-12-13: Edge brightness past the default lights the rim's crisp line alone. The lens
  zone's reflection of the surroundings stops at the glass as it ships
  (`GlassSlab.reflectShine`): taken up to 2.5 times it lifted every dark in a wide band and read
  as a milky plastic wash.
- 2026-12-12: a Look wears the same numbers on every surface by default. The legibility floors
  (the bar, keyboard and sheets lifted toward their opacity floors, raised surfaces given a least
  Blur) apply only while Global › Reading › **Thicker glass behind text** is on
  (`TrmxLookStore.readableGlass`, `terl.look.readable_glass`, absent is off). Existing installs
  move to it too: nothing pins the floors on for them.
  Edit mode's own bar and cards stay floored either way.
