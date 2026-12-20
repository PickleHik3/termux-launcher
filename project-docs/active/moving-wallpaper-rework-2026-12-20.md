# Moving wallpaper rework: rest, wake, knobs and a new bundled set (2026-12-20)

Status: spec. Behaviour decided with the developer on 2026-12-20, in two rounds; the decision record
is [ADR 0066](../../docs/adr/0066-a-shader-wallpaper-rests-until-something-wakes-it.md). Builds on
ADR 0024 and the two specs it came with, both deleted in `919f018112` and readable at
`919f018112^`:
- `project-docs/active/shader-video-wallpapers-2026-11-09.md`: the renderer, safety, video and
  storage;
- `project-docs/active/photo-shader-wallpapers-2026-11-18.md`: photo and depth channels and the
  AI-tool flow.

Background research: [`docs/research/kitty-custom-shaders-2026-12-20.md`](../../docs/research/kitty-custom-shaders-2026-12-20.md),
whose event model (an effect that is not woken draws nothing) this follows.

## What the user gets

- A shader wallpaper costs nothing while Home sits there. It comes alive when the screen comes on,
  when they swipe pages and when they touch it, then settles.
- A shader can be retuned from its page (speed, how much is going on, colours) without touching
  code.
- A new, polished set of bundled shaders.

## Decisions (developer, 2026-12-20)

As in ADR 0066:
1. Shaders rest by default.
2. They wake on screen on or unlock, page or stack swipes, and a touch on the wallpaper.
3. A wake plays about 4 s after the last wake, then eases to a stop and freezes there.
4. "Keep moving" is a per-shader switch, off by default.
5. Video keeps playing.
6. Knobs: Speed, Intensity and Colours, plus up to two of the shader's own.
7. The Live blur tie stays.
8. The renderer stays.
9. The bundled set is re-picked from original candidates, with today's four competing.

## Design

These are my choices, made under "decide internals myself"; the developer is asked only about the
open questions at the end.

### 1. The wake clock

A new pure class, `SceneWake`, in `chrome/scene`, tested on the JVM. It holds:
- `awakeUntilMs`: the last wake plus `WAKE_MS = 4000`;
- `easeEndMs`: `awakeUntilMs + EASE_MS`, where `EASE_MS = 600`;
- `keepMoving`.

It answers two questions per frame:
- `clockRate(nowMs)`: 1 while awake, then smoothstep down to 0 across the ease, 0 at rest.
  Keep moving gives 1 always.
- `needsFrames(nowMs)`: true while the clock rate is above 0.

`SceneLayerView`'s Choreographer callback asks `needsFrames` after its existing gates. At rest it
posts no callback at all, as it already does while hidden. A wake posts one.

- **The clock.** `ShaderInputs.advance` multiplies its step by `clockRate × speed`, so `iTime` slows
  to a stop instead of jumping. `iTimeDelta` is the scaled step, and `iFrame` counts drawn frames.
- **The glass.** The low-res pass runs while frames run, at its rate as today, plus one last pass
  on the frame where the clock reached 0. The glass then shows exactly the frozen frame.
- **A shader that never reads `iTime`** (Starfield, any rate-0 "Still" shader) draws only when an
  input it reads changed (pan, touch, keyboard). That is today's Still behaviour, now the rule for
  any such shader.

### 2. Where the wakes come from

| Wake | Source today | Rule |
|---|---|---|
| Screen on / unlock | `SceneController`'s gates: screen on, visible | The rising edge of "the layer can be seen", when the screen came on within the last 2 s (on, or keyguard gone) |
| Page or stack swipe | `SceneController.setPageOffset` and the view offset `SceneLayerView` already takes (ADR 0047 reach) | Every change wakes; continuous movement keeps it awake |
| Touch on the wallpaper | `SceneController.onWindowTouch` (every window touch except over the keys) | Only a gesture no launcher view takes: a down that lands on Home's empty space. The hit-test belongs to the Home view, not the scene (see open question 3) |

`onWindowTouch` keeps feeding `iMouse` for every touch, as today. Only the wake is narrowed.

### 3. Holds still win

The existing holds stay in force: hidden, screen off, Lazy mode, animators off, battery saver or
heat (`SceneFramePolicy.holdAtStill`), the typing hold (`TYPING_HOLD_MS`), too heavy, and Live blur
off.
- A wake during a hold is not queued; it extends `awakeUntilMs` as usual. If the hold ends first,
  the remaining wake plays.
- With "Remove animations" on, nothing wakes.

### 4. Knobs

- **Storage.** The shader's `meta.json` (`ShaderStore.Meta`) gains:
  - `keepMoving` (bool, default false);
  - `speed` (0.25..2, default 1);
  - `intensity` (0..1, default 0.5);
  - `colors` (`"look"` or three sRGB triples);
  - `params` (name → value).

  Absent fields read as their defaults, so existing shaders need no migration of their files.
- **Contract.** `ShaderPrelude.UNIFORMS` gains `tlIntensity` (float), declared only when named, like
  the rest. A shader's own knobs declare themselves:
  `uniform float uName; // @param "Label" min max default`.
  A pure `ShaderParams` parses those lines; at most two are honoured, and the rest are ordinary
  uniforms left at 0. `GlShader` sets each declared knob from `params`, or its default.
- **Colours.** With `"look"`, `ShaderLook` supplies `tlColor0..2` as today. With picked colours,
  those three values replace the Look's. `tlDark` always follows the theme.
- **Speed** needs nothing from the shader. Intensity, Colours and the own knobs show on the page
  only when the shader's text reads them (the same "names it" test the prelude uses).

### 5. Bundled scenes

- **Layout.** `assets/shaders/scenes/<slug>/image.glsl` + `scene.json`:
  `{"name", "tagline", "keepMovingDefault", "quality", "rate"}`. A top-level `index.json` gives the
  order.
- `ShaderExamples` reads the new layout. Picking a bundled scene still saves a copy
  (`ShaderListPage.onPickExample`), now with `keepMoving` taken from `keepMovingDefault`.
- A saved copy of a scene that leaves the bundled set keeps working, since it is the user's own.
- **Starfield.** The pane look (`terminal/StarfieldEffect.java`) and the one-sky rule (`StarfieldSky`,
  `StarlessGlass`) are tied to the bundled Starfield. If Starfield leaves the set, they keep their
  own copy of its maths and match the user's saved Starfield copy only.
- **Licences.** Every bundled scene is original, MIT, Apache-2.0 or CC0, with a
  `THIRD_PARTY_NOTICES.md` entry when not original. Shadertoy's default licence (CC BY-NC-SA) is
  not GPL-compatible.

### 6. The shader's page (proposed; mockup before build)

On `ShaderEditorPage`, above the code box, rows appear only when they apply:
- Speed (slider);
- Intensity (slider);
- Colours (Follow the Look / three swatches);
- one slider per own knob;
- Keep moving (switch).

Copy for the switch: **Keep moving**, "Plays all the time, not only when you wake it. Uses more
battery." Nothing existing is removed or renamed. The page is a settings-like page
(`settings-pages-fragile`), so the change is these rows only, shown to the developer as a mockup
first.

### 7. Removals

The retired Live picker's `LiveWallpaperChoice` (its speed, density and palette knobs) is used only
for:
- `isSupported()` (`WallpaperLiveHost.java:261`);
- `SceneThumbView.setChoice`.

Fold the first into `SceneController.isSupported`, delete the second if nothing calls it, and drop
the `TERMUX_APP` live-wallpaper speed, density and palette constants that become unused.

## Waves

Each wave is merged alone after review.

1. **Rest and wake.**
   - `SceneWake` and its use in `SceneLayerView`.
   - The three wake sources.
   - The last glass pass.
   - `keepMoving` in meta, and the switch on the shader's page.
   - This is the battery change.
2. **Knobs.** `tlIntensity`, `ShaderParams`, the meta fields, colour override, Speed in
   `ShaderInputs`, and the rows of §6, after the mockup.
3. **The bundled set.** The developer's pick from the candidates page, moved into the new layout and
   polished to their notes; `ShaderExamples` on the new layout; retire what lost.
4. **Cleanup.** §7.

## Tests (at the seam where each behaviour lives)

- `SceneWake`:
  - the clock rate across wake, ease and rest;
  - a wake during the ease;
  - Keep moving;
  - a wake inside a hold.
- `ShaderParams`:
  - parsing (labels, ranges, defaults);
  - the two-knob cap;
  - malformed lines ignored.
- `ShaderStore.Meta`: absent fields read as defaults, and a round trip.
- `ShaderPrelude`: `tlIntensity` is declared only when named.
- `ShaderExamples`: the new layout's index and `scene.json`.
- Whether frames stop at rest is shown by a frame trace on a device, not a unit test.

## Open questions for the developer

1. **Existing installs.** Today every saved shader moves while visible. After the update, should
   saved shaders rest too (Keep moving off), or keep moving until the user turns the switch off?
   My recommendation: rest. The battery win is the point, and pre-release users get a Notes line.
2. **The candidates page.** Which five or six scenes to keep, and what to polish in each.
3. **"The wallpaper itself" on Workspaces.** On Home it is empty space. On a Workspace the
   wallpaper shows only around windows and panes. Does a touch there count?
