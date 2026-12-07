# Starfield: a still star wallpaper with swipe parallax, and the same sky in the panes' glass

Agreed with the developer in a grilling on 2026-12-06. Source: a video of 18 desktop glass
effects whose "Starfield (stars at three depths)" shows two things the developer wants here: stars
in a window's glass whose layers slip at different speeds while the window moves, without any
sensor, and nothing that costs anything while nothing moves.

Reference shader: [`starfield-reference-2026-12-06.glsl`](starfield-reference-2026-12-06.glsl)
(rendered and checked on the desktop; the layer table below is copied from it).

## Decisions

### Bundled shader wallpapers

1. The bundled list (`assets/shaders/examples/index.json`) becomes **Starfield, Aurora, Caustics,
   Water**, in that order. Plasma, Drift, Mesh gradient and Fluted glass are removed (their `.glsl`
   files too). Users already running one keep it: applying an example saves the user's own copy
   (`ShaderExamples`), so nothing migrates.
2. **Starfield** is replaced by the reference shader: three layers, points with a cross glint on a
   few near stars, always a night sky (no light-look variant, no `tlDark`), no `iTime`.
   It ships with rate **Still**.
3. The frame-rate knob gains **Still** beside 15 / 30 / 60 fps, for every shader (bundled and the
   user's own). Still draws nothing at rest; it draws once for each change of the pan
   (`tlViewOffset`, the page slide and the Terl stack), once for a touch, and once when the look or
   size changes. Videos keep their knob as is.
4. Swipe parallax, in screens moved per page (or per stack level) slid:

   | Shader | Layers and factors | Default rate |
   |---|---|---|
   | Starfield | far 0.05, mid 0.15, near 0.35 | Still |
   | Aurora | stars 0.05, curtains 0.20 | 30 fps |
   | Caustics | one sheet 0.30 | 30 fps |
   | Water | one sheet 0.30 | 30 fps |

   The pan reaches a shader as `tlViewOffset` (screens; x from the pages, y down the stack). A
   shader that names it already gets one draw per pan change (`SceneLayerView#setWallPan`).
5. **The glass over a Still scene.** The low-res pass the glass samples refreshes at half the
   scene's rate, which is 0 at Still. At Still it must still be redrawn with each pan change (and
   touch frame), or the glass shows a stale sky during a swipe.

### The Starfield pane look

6. **Starfield** is a new choice in Settings › Performance › Terminal effect, after TFT grid
   (`PaneRetroStyle`, `settings_terminal_retro_effect_*`). One choice for every pane; it excludes
   CRT and TFT; hidden below API 33 like the rest of the list. The chrome (status bar, dock,
   keyboard: `ChromeRetroEffect`) draws nothing for it: it is a pane look.
7. **At rest it holds still**: no timer, no ambient tick. It redraws only when what it draws moved,
   which `RetroEffectBinder` already detects (size, card, place on screen).
8. **One sky over the Starfield wallpaper.** When the wallpaper in use is the bundled Starfield,
   the pane's glass shows the wallpaper's own **far and mid** layers sharp, at exactly the screen
   positions the wallpaper draws them (same hash, same layer table, same pan factors, same
   pan), so they line up with the sky around the pane. On top, the pane draws its own **near**
   layer, fixed to the pane: dragging a window, the near glints ride with it while the sky stays
   put. The wallpaper's own near layer is not drawn in the glass.
9. **Over any other wallpaper** (a photo, a video, another shader) the pane draws its own three
   layers over a **faint night tint**, so the stars read over bright photos. Ride factors (share of
   the pane's own movement a layer follows): far 0.2, mid 0.5, near 1.0.
10. Stars sit **behind the terminal's text**: text stays exactly as readable as with no effect.
11. Name: **Starfield** in both places.

## The layer table (one source for both shaders)

Coordinates: `q` in screen heights, origin bottom-left (GL), over the full scene layer.
`view = tlViewOffset * vec2(width / height, -1)`; a layer samples at `q + view * pan + seed`.

| Layer | cells per height | density | size | bright | glint | pan | seed |
|---|---|---|---|---|---|---|---|
| far | 90 | 0.20 | 0.10 | 0.40 | 0 | 0.05 | 0 |
| mid | 38 | 0.16 | 0.08 | 0.80 | 0 | 0.15 | 7 |
| near | 14 | 0.20 | 0.05 | 1.00 | 1.0 | 0.35 | 13 |

Sky: `mix(#05060E, #0B0914, uv.y)` (0.020, 0.024, 0.055 to 0.045, 0.035, 0.080). Hash: Dave
Hoskins' `hash12` (`fract(vec3(p.xyx) * 0.1031)`), as in the reference.

The wallpaper (GLSL asset) and the pane look (AGSL) are two texts of the same function. A unit
test fails when their layer tables, hash constants or sky colours differ.

## Not in scope

- Twinkle, drift or any animation at rest (the developer chose Still).
- Starfield on the chrome surfaces.
- Sensors (accelerometer, gyroscope).
- Editions: no applicationId, manifest or bootstrap impact.

## Checks owed

- Emulator: the Shader list shows four entries; Starfield applies Still and slides with pages;
  Still on Water shows one frame and slides; the glass over a Still scene follows a swipe.
- Pong: the one-sky alignment at a pane's edge, the near glints riding a dragged floating window,
  a bright photo under the pane look, and that a starry home screen at rest draws no frames.
