# Glass as a physical material: spec

Status: delivered. Agreed with the developer 2026-11-22 (grilling session); both halves shipped
(tickets #313-#323, 2026-11-24), with tuning on pong still owed. Decision record:
[ADR 0033](../../docs/adr/0033-glass-is-a-physical-material.md). Research and code citations:
[`docs/research/glass-realism-2026-11-22.md`](../../docs/research/glass-realism-2026-11-22.md)
(§2 today's glass, §4 proposals, §5 what to remove, §6 target architecture). Branch work
starts from `v2-redesign` (a change in behaviour; reaches users through a pre-release drop).

## Goal

Every glass surface in the app looks like physically realistic glass by default, and a few
simple controls let a user push it toward dramatic. On pong the developer judged today's glass
"a graphics effect"; the only change they could see clearly in the 2026-11-22 experiments was a
thinner, sharper edge. The visible gain therefore comes from the edge and the lens zone.

## Scope

All glass: terminal panes (`PaneGlassBackdropView`), built-in and third-party widget frames,
dock and capsule (`SharedFrameDrawable`), keyboard, sheets, the page bar, chips and pills.
Live blur and the stored still-frame routes, and glass over shader (scene) wallpapers.

Not in scope: the capture pipeline's structure (quarter-scale layers, page captures, pool,
GPU-resident frames), the software-canvas and Android-version guards, the corner mask, the X11
keyboard frost and the SurfaceView recording rule (research §5.3). They stay.

## The material

- **Outline:** one rounded-box signed distance per surface, with the same radius as the view's
  clip outline (`PaneShape.radiusForBounds` and the corner-radius rules). Everything below
  derives from it; no per-side or per-corner branches, and no light normal on a wider arc than
  the drawn corner.
- **Rim:** drawn once, by the shader. No rim drawable or stroke over a shader rim (built-in
  widgets restore one today: `BuiltinWidgetView.java:850`). A thin crisp line: a light line
  facing the room light, a dark line, and a baseline of equal strength all round, so no side
  vanishes in a horizontal motion (since 2026-11-23 the light line ships at 0: no fixed light,
  so the line is the even baseline). White light, not a multiple of the backdrop colour; in linear
  light (`toLinearSrgb`/`fromLinearSrgb`); premultiplied output. Precision: `float` for
  coordinates, distances and normals.
- **Lens zone:** the slab curves down to the edge over a lens zone (24 dp on large surfaces,
  tuned on pong 2026-11-23; on small pieces a share of the short side, capped at the Depth
  value). A smooth convex profile (a superellipse, p = 4, easing in from the face), C1 where it
  meets the flat face; its normal is the SDF gradient times the profile's slope. Refraction:
  Snell's law through the slab's thickness (`refract`, an index of refraction around 1.5 at the
  defaults), compressing and bending the background strongly toward the edge, with no colour
  gain. The zone shows the **sharp** frame by how much it bends there (its steepness): sharp
  across the steep outer part, easing to the face's frost as the zone flattens, so the nearly
  flat inner part never reads as an unblurred strip. Fresnel (Schlick) from the slab normal and
  the view. Dispersion only at high Shine, following the bend, never a corner-only split.
- **Face:** the flat middle carries frost (roughness), opacity, tint (absorption) and the veil,
  looking as today unless the controls change.
- **Light:** from the surroundings, no fixed light (ADR 0033 amendment, 2026-11-23). The lens
  zone reflects the blurred wallpaper just outside its outline (the pixel mirrored out across it,
  8 dp further), weighted by Schlick Fresnel less its head-on part where the zone is barely
  steep, in linear light, premultiplied, added and never multiplied (`GlassSlab.reflect`, 2,
  scaled by Shine), over a faint sky tone (0.1). A bright patch next to a surface colours its
  edge; a dark one adds nothing. The stored and scene frames are sampled past the surface
  (clamped at the frame's edge); the live route and the dock's effect hold the tap inside the
  surface. No gyroscope.
- **Motion:** from the page's pose (translation, rotation, scale) that each draw already has.
  Slide: optically still (only the background drifts under the glass). Turns (Carousel, Stack's
  turn, the plank's tip): the image shifts through the slab with the angle, the far bevel takes
  more Fresnel and so more of the wallpaper, which it sees further out; no glint. Depth and Stack's scale: a slight magnification
  change. The speed spring (`GlassMotionLight` lag) goes. Reduced motion and Animation speed
  Off keep the glass flat. No frames requested at rest; no per-frame allocation.
- **Gap between windows:** during a turning space-bar switch the gap between the departure card
  and the arriving window shows raw wallpaper today (it predates 2026-11-22; with glass on the
  Terminal's ground is only its wallpaper dim, `TerminalSurfacePolicy.pageGround`). It gets the
  wall's shade, as at rest.

## Controls

- **Glass sliders: Frost, Depth, Shine.** Frost = roughness of the face (today's Blur).
  Depth = thickness and lens zone (today's Depth). Shine = how much of the wallpaper's light
  shows in the glass (the reflected surroundings and the rim's white), adding a little
  dispersion at the high end (folds today's Rim and Edge). Realistic values sit
  at the defaults; the ends go past realism toward a dramatic look.
- **Per surface:** Opacity and Frost keep their per-surface rows (Dock, Status, Keyboard,
  Terminal). Depth and Shine are app-wide.
- **Unchanged:** Opacity, Tint, Corner radius, Accent.
- **Removed from the editor:** Grain, Rim strength, Edge, Vibrancy; set by the presets.
  The seven hidden keys (`fancier_glass_edge_light`, `_specular`, `_clarity`, `_face_clarity`,
  `_dim`, `_size_lens`, and the edge width) become derived or go (research §4(f)).
- **Presets:** Clear (clear glass, visible lens edge), Frosted (blurred face, same edge), Tinted
  (coloured glass), Solid (near-opaque, for readability), Liquid (dramatic: thick lens, strong
  shine, a touch of dispersion), and Custom. New installs start on **Frosted**.
- **Settings:** Glass refraction stays as the off switch (flat frosted glass, no lens or light,
  for weak phones). Living glass is removed (motion follows Animation speed and reduced motion).
  Live blur stays.

## Migration

No reset. Each stored value maps to the nearest value in the new model: today's Blur → Frost,
Depth → Depth, Rim/Edge → Shine; Grain and Vibrancy fold into the preset the user's look is
closest to (or stay as Custom's values). Old presets map Clear → Clear, Mist → Frosted,
Tint → Tinted, Solid → Solid; a Custom look stays Custom with mapped values. The mapping is a
pure, tested function, run once on upgrade. `AppearanceReset.NUMBER` is not raised.

## Delivery

Two halves, each shippable in a pre-release drop on its own.

**First half: the visible fixes, no settings change.**
1. Remove the widgets' second rim; one rim per surface (research §6 step 1).
2. Light normal on the drawn radius; dispersion no longer corner-only (step 2).
3. The thin crisp rim in linear light, removing the gain-based edge code with it (step 3).
4. The rim samples the sharp frame (step 4); measure layers and memory on the live route
   (research §7 q7).
5. The gap between windows takes the wall's shade.

**Second half: the material and the controls.**
6. The physical slab with the lens zone (step 5).
7. Pose-driven motion; remove the speed spring and Living glass (step 6).
8. Frost / Depth / Shine, the new presets, the migration, the Settings changes.
9. Colour bakes into the shader; shrink `LiveStoredParity` (step 7).
10. One source interface for stored, live and scene frames (step 8); remove the remaining
    compensations listed in research §5.

**In parallel:** bundle three Mirage shaders (Apache-2.0, GLSL ES 3.00) as shader wallpapers in
the scene system: mesh gradient, water, fluted glass, with their licence notice. Not Mirage
itself (it redraws inside the window every frame).

## Tuning

Default numbers (lens width, thickness, index, rim line strengths, baseline, Shine curve, turn
response, Frost range) live in one pure parameter class with unit tests. Each half exposes them
on a debug property; they are tuned by eye on pong with the developer, then frozen in code.
The experiments on `exp/glass-motion` are dropped from pong's build once the first half lands;
their tested maths (`GlassRealOptics`, `GlassEdgeModel`) is reused where it fits.

## Ship bar (each half)

- A perfetto trace round on pong against the 2026-11-22 sweep (`scratchpad perf/report.md`
  numbers): no glass frame over 11 ms (90 Hz) at rest or in swipes; drawer, palette, keyboard,
  page swipe, Home ⇄ Terminal and space-bar switch scenarios.
- The full unit suite green (`scripts/full-suite.sh`), including pinned look tests updated
  deliberately for the new look.
- Pong checks on every glass surface in light, dark, black and Material You, Docked and
  Floating, keyboard up and down; the emulator sweeps the other layouts.
- Owed checks recorded in `project-docs/device-checks.md` in the same commits.

## Docs

This spec moves to `project-docs/reference/` when the second half ships. The user guide in
`docs/en/` (Appearance and glass) is updated with the second half: the three sliders, the
presets, what Glass refraction off does.

## Open questions for the tuning sessions (research §7)

Whether widget corners still read as stitched after steps 1-2 alone; the rim's width in pixels
before and after; whether Slide reads as glass with the lag off; whether the turn glint and far
Fresnel read as glass at 60°; the cost of linear light on the drawer and palette scenarios;
whether the window is ever in a wide-gamut mode; whether the live route can bind the sharp frame
with no extra layer; whether third-party widget frames restore a rim too.

## Findings (tickets #313–#324, the 2026-11-22 and 23 waves)

Root causes, measured numbers and rejected approaches that the code and the ADR do not carry.
Hashes are on `v2-redesign`.

### The RenderThread crash (pong, 2026-11-23)

- **Symptom.** A native SIGSEGV on the RenderThread, process uptime 1656 s, an endless
  `RenderNode::prepareTreeImpl` recursion (stack overflow) while swiping Home 1 and Home 2 in
  Carousel with live glass on. A scripted round of 700 ms drags reproduced it in 18 s on pong. The
  emulator never did: 38 loop cycles, two 10-swipe bursts and two 60-cycle Home 1 and 2 loops,
  all on CPU rendering (swangle), no crash. Reproduce this class on pong only.
- **Cause.** `swapWithNeighbour` moves the Home cards between the grid and the neighbour layer by
  detach and attach (`WidgetGridView.adoptCellsFrom`), invalidating neither grid and telling the
  glass nothing. The cards' pictures had recorded the other grid by reference (the neighbour sits
  over the main grid in Carousel), so after the trade the display lists formed a loop: card, its
  picture, the old grid, the same card. It crashes when the frame after the trade draws before the
  glass commit re-records those pictures; why the commit missed that one frame was never settled.
- **Fix.** `b969c4d37` (with `47ef761ff`, which routes the tell through Home's glass seam):
  `adoptCellsFrom` invalidates both grids and calls `LiveBackdrop.reparented`, which builds the
  picture graph at that instant, finds every picture on a loop (`ReparentCycles`, transitive
  closure) and trims exactly those to the stored frost until the next pre-draw re-records them.
  Synchronous, so it holds whether or not the next commit runs first. The cost is about one frame
  of stored frost on the cards that just changed page. Pong: 100 and then 60 scripted rounds, no
  crash. Owed (device-checks): Slide, Stack, Floating.
- **A cycle guard that did not land.** `6dd3ae033` (branch `diag/rt-cycle`; `closesCycle` is not in the tree) refuses to record a view into the display list of
  a view inside it (`closesCycle`, parent walk plus one hop through other pictures' lists). It
  could not see a loop through a stale display list, which is why it did not stop this crash.
  Two-hop cycles through a pages layer are not checked.
- **How it was found.** Three diag tools, all reverted: a breadcrumb file written at each drag
  start and landing (tree size, picture counts, the last motion-log lines), a motion-log tee to a
  crash-safe file, and a record-graph dump over the first 800 ms of a drag. The tee ran at about
  1200 lines/s (roughly 240 KB/s, 83 % of it `scene-flash2`), so a 4 MB file held 17 s of swiping.
  A crumb written on a background thread can be lost when the RenderThread kills the process:
  write it on the main thread.

### Strips of sharp wallpaper at a card's edge

- **A turned live card** showed a sharp band inside its near edge, as wide as the turn's shift
  (28 px at 45 degrees with Depth 20 dp, about 60 px at 60 degrees, capped at 24 dp; 19 to 38 px
  at 30 to 45 degrees with Depth 27 dp). Cause: `PaneGlassBackdropView.drawLive` set the effect's
  content node to the card's own size while the live drawable draws the composite at minus its
  margin, so the effect's input held the card only (transparent outside) and the turn read past
  it. Fix `90799d23e`: the node is grown by the margin (about 180 KB per 500x644 card layer while
  live) and the shift is capped at the margin less 2 px, which is about 17 px against up to 63. Turning
  Glass refraction off did not remove the band, and the ground bleed below could not reach it,
  because the loss was in the effect's input, not in the recording. Alternative if the full shift
  is wanted back: grow the record margin to the maximum shift (about 30 % more on each live card).
- **The ground bleed** (`336832666`, `cf664c912`) repeats the stored ground's last row and column
  past its rect (`GroundBleed`, 8192 px, a clamped shader, no new layer) and draws four clamped
  strips around the scene region. It was built before the turn cause was known and did not touch
  the visible strip; it is the right fix for a hole in a recording and stays.
- **The switch gap** (#316). The brief's premise, that the shade lives on a view that moves or
  hides during a space-bar switch, did not match the code: `GroundStripView` is in the ground
  layer, does not move with a window, and already holds the Terminal's dim. What showed was the
  absence of frost between two frosted slabs, a design call; the developer chose to frost the
  gap (`0f1445a46`: `ground_frost`, shown only for a turning switch with glass on and a frame
  resident, held by a ticket and a backstop of travel plus 250 ms, left out of recordings). Slide
  switches and a hand swipe to a live neighbour are not covered.
- **The drawer flashing with the X11 Display running.** `View.draw` on a recording canvas draws a
  child's existing RenderNode, so a SurfaceView under a plain container went into the recording by
  reference whatever `skips` said (it only acts when that frame re-records). `8eebe19e6`
  (`BackdropRecording.drawWhole`) descends any container that holds a surface at the three sites
  that drew a page whole. The container's own `onDraw`, clip and foreground are dropped there, as
  in `descend`.

### Rejected or reversed

- **A sharp frame for the live route's edge** (#315, reverted in `3102a50a4`). An effect takes one
  input, so a sharp edge needs its own layer; strips only help when much shallower than the slab.
  Each strip must cover the band plus everything the bend samples inward (about 120 to 180 px at
  rest, up to 340 px in motion at 420 dpi). A full layer costs +1.15 MB on a 600x480 widget and
  +5.18 MB on a 1080x1200 float; strips cost 1.0 to 1.6 MB and 2.2 to 3.3 MB at rest and clamp
  to the whole slab in motion. None reached the 25 % target. Every live surface keeps frost at the
  edge. On the stored route the rule (`WallpaperFrostPainter.sharpFrame`) binds a frame only when
  one is already resident: the 2 dp clear frame, else the radius-0 wallpaper (both about 15.6 MB
  at 1080x2412 and 1.5x parallax, owned by `WallpaperBlurCache`), else none, and never captures.
- **Light over the tint** (#317) was not done: the tint is a separate drawable on each route, so
  folding it into the program is the colour-into-shader step (#321).
- **The brief's W cap** (#317): "W a share of the short side, capped at Depth" made W jump from 9
  to 16 dp at a short side of 64 dp with Depth 9 dp. Built continuous: W = min(16 dp, 0.25 of
  the short side), thickness scaled by the same share. On pong (2.625) at Depth 9: large pane
  W 42 px, T 23.6 px, shift about 25 px at the outline, 11 px at 2 px in, 5 px at 10 px in; a
  32 dp chip W 21 px, T 11.8 px. The linear-light round trip now spans the whole 42 px lens zone
  where #314 paid it within the rim's 9.5 px: the main added per-pixel cost.
- **#314** removed the gathered-light rim, the bold fringe and the gain machinery in
  `GlassRefraction`; its rim is one line in linear light (base 0.18 linear reads as about 46 %
  grey over black, so the numbers need tuning, which the 2026-11-23 amendment to ADR 0033 did).
  #313's second rim on widget slabs was `drawDressing` drawing `mRim` over a program that already
  drew the edge (`1d6859254`).
- **Mirage shaders** (#324): ported from Mirage's AGSL (mesh gradient, water, fluted glass) at its
  pinned commit, not Paper's GLSL, which could not be fetched; examples carry no texture, so water
  and fluted glass use the mesh gradient as a procedural picture. Checked only with
  `glslangValidator`; no device compile, look or frame cost seen (fluted glass evaluates the mesh
  twice per pixel). Owed in `device-checks.md`.

### On pong, 2026-11-23

- Build 3999d80e1 round: the upgrade kept Clear (opacity 10, Frost 20, Depth 27 dp, Shine 50),
  Carousel turns and Home to Terminal landed with no lag or lean. The emulator's int check of
  the same wave found two preset tiles both labelled "Custom" in the editor (the fifth is
  presumably Liquid); not rechecked.
- Home's keyboard: Back now puts it down (`f5843f189`; the drawer's search owns its keyboard
  path). A drawer-raised keyboard left up on Home while paging to Display is still remembered as
  Home's open, unchanged. The space-bar band took no touch on non-Home pages because
  `mCoversBelow` was set only on Home; `KeyboardContainerLayout.ownsItsBox` now says a keyboard
  that is up owns its box on every page.
