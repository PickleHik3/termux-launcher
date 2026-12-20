# Moving wallpaper rework: rest, wake, knobs, a new set and a scene gallery (2026-12-20)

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
- A new, polished set of shaders: a few in the app, more in a gallery they can browse on the phone
  or on the web and add with one tap.
- A scene they made can be exported as one file and shared.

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
9. The bundled set is re-picked from original candidates, with today's four competing; three to five
   ship in the app.
10. Scenes travel as `.tlscene` packages. A gallery site and a row on the shader page both browse
    the hosted ones; a Get link on the site opens the launcher's import.
11. The shader editor exports the same package.
12. An imported scene is a saved shader of the user's own, behind the same safety rules.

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

Every wake rides on work the launcher is already doing (ADR 0066 decision 2, as the developer set
it on 2026-12-20). `SceneLayerView.wakeMotion()` records the time; the scene thread hands it to
`SceneWake`.

| Wake | Where it is heard |
|---|---|
| Screen on | `SceneLayerView.onScreenStateChanged` |
| Unlock | `ACTION_USER_PRESENT`, on the controller's power receiver. A wake heard while the window is still hidden counts from then, so it plays as Home shows |
| Page or stack slide | `SceneLayerView.setWallPan` / `setWallPanDown`: every change wakes, so a slide keeps it awake |
| Window switch | `SceneController.onFocusedWindow`: the focused window's label changed |
| Touch on Home | `SceneController.onWindowTouch`: a down while `Host.homeInFront()` |
| Touch on the Dock | a down where `Host.overDock()` |
| Long press | a finger held within the touch slop for the long-press timeout, anywhere (`TouchWake`) |

`onWindowTouch` keeps feeding `iMouse` for every touch, as today, and a rate-0 shader still draws
a frame for a touch whether or not it wakes. Only the wake is narrowed. The rules for touches are
the pure `TouchWake`.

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

**The bundled four** (developer, 2026-12-20, final): **Sea Lanterns** in its window form (jellies
rise through the frame and leave it), **Slow Burn** (a lava lamp; Astra's round-2 candidate refined
by Astra on the developer's ask to behave like a real lamp and take every colour from the Material
theme, `tlColor0..2` and `tlDark`), today's **Starfield**, and **Storm District** from Astra's second
round (a squall over a neon waterfront: wind-driven rain, lightning, reflections). Sea Lanterns and
Starfield do not change with the light Look: the deep sea and space have no daytime; Slow Burn
follows the theme's colours in both. Storm District has one: by day it keeps the same city under an
overcast sky. Every other scene goes to the gallery. The animated effects (Glass Ring, the pebble
ring) were left out "for now" (developer, 2026-12-20, replacing Glass Ring with Slow Burn).

- **Helper names.** The office emulator's GL refused Sea Lanterns' `float hash(vec2)` ("overloaded
  functions must have the same return type") and later its `float noise2(vec2)` (`noise1..4` are
  desktop GLSL built-ins, and the emulator translates ES to desktop GL). Bundled scenes and gallery
  scenes avoid the bare names `hash`, `noise` and `noise1..4` (`ShaderExamplesTest`, the site's
  `build.py`), and every bundled scene is tried on the emulator before it ships.

- **Layout.** `assets/shaders/scenes/<slug>/image.glsl` + `scene.json`, the package's own fields
  (§5a) less `minLauncher`, which means nothing for a scene that ships with the app. A top-level
  `index.json` is the slugs in order.
- **A scene over the photo** (`channel0: "photo"`; none of the bundled four is one now): picking its tile copies the Home
  photo into the saved copy; with no Home photo to copy, its editor opens so the Photo row can
  pick one.
- `ShaderExamples` reads the new layout. Picking a bundled scene still saves a copy
  (`ShaderListPage.onPickExample`), now with `keepMoving` taken from `keepMovingDefault`.
- A saved copy of a scene that leaves the bundled set keeps working, since it is the user's own.
- **Starfield.** The pane look (`terminal/StarfieldEffect.java`) and the one-sky rule (`StarfieldSky`,
  `StarlessGlass`) are tied to the bundled Starfield. If Starfield leaves the set, they keep their
  own copy of its maths and match the user's saved Starfield copy only.
- **Licences.** Every bundled scene is original, MIT, Apache-2.0 or CC0, with a
  `THIRD_PARTY_NOTICES.md` entry when not original. Shadertoy's default licence (CC BY-NC-SA) is
  not GPL-compatible.

### 5a. Scene packages

One format serves the bundled set, the gallery, import and export.

- **The file.** `<slug>.tlscene`, a zip holding:
  - `scene.json`: `format` (1), `name`, `tagline`, `author`, `licence`, `credit` (when adapted),
    `source` (a link), `keepMovingDefault`, `quality`, `rate`, `minLauncher`, `channel0`
    (`"photo"` for a scene drawn over the user's own photo, else absent), and the own knobs'
    defaults;
  - `image.glsl`;
  - `poster.jpg`, optional, used only by the import preview.
- **Bundled scenes use the same layout** unzipped under `assets/shaders/scenes/<slug>/`, so one
  reader (`ScenePackage`) serves both.
- **Import** writes a new saved shader through `ShaderStore` (source, meta, and the photo channel
  wired to the current photo when `channel0` is `photo`). Everything downstream is unchanged.
- **Checks before anything is saved** (pure, tested):
  - only the known entry names, no folders, no `..`;
  - a cap on entry count and on each entry's unpacked size (text within `ShaderStore.MAX_TEXT_BYTES`);
  - the poster decoded with bounds first and refused past a pixel cap (memory rule);
  - `scene.json` parses and names a known `format`;
  - `minLauncher` against the running release, the way tlstore's `min-launcher` works (a `dev`
    build reports a stale version, so the same caveat applies);
  - a gallery download must match the sha256 the gallery's index gives it.
- The first draw goes through `ShaderSafety` as for any user shader (offscreen compile, heavy-frame
  step-down, pending marker).

### 5b. Where a package comes from

- **The gallery row** on the shader page. It reads the gallery's `index.json` over HTTPS from the one
  host built into the app, only while the page is open, and shows posters through a bounded cache.
  Offline, the row says so in one line. Tapping a poster opens the import preview.
- **A Get link on the gallery site.** It opens the launcher's import preview for that scene; without
  the launcher it downloads the `.tlscene`. It is a verified `https` link (Android App Links) under
  `https://picklehik3.github.io/scenes/`: the site's root carries `/.well-known/assetlinks.json`
  listing every edition's package with its release signing certificate. Debug and staging builds
  sign with other keys, so on them the link falls back to the download; the `.tlscene` file path
  still works there.
- **A `.tlscene` file** opened or shared into the app. `FileViewReceiverActivity` and
  `FileShareReceiverActivity` already receive files for Termux; a `.tlscene` goes to the import
  preview instead.
- **The import preview**: poster, name, tagline, credit and licence, with **Add** and **Cancel**.
  Add saves it and selects it on the shader page.

### 5c. Export

The shader editor gets an **Export** action that writes the current shader as a `.tlscene` (its
source, meta, knob values and a poster drawn from its frozen frame) and hands it to the share sheet.
It appears in the mockup of §6.

### 5d. The gallery site

- The developer's user site, `PickleHik3/PickleHik3.github.io` (created 2026-12-20 with a
  placeholder `/scenes/` page, an empty `scenes/index.json` and `.nojekyll`; it is the user site so
  `/.well-known/` sits at the domain root), with the gallery under `/scenes/`: one folder per scene (`scenes/<slug>/image.glsl`
  + `scene.json`).
- CI renders each scene's clip and poster with the same headless renderer used for the candidates
  page (no GPU needed), packs each `.tlscene`, and writes `index.json`:
  `{format, scenes: [{slug, name, tagline, author, licence, minLauncher, poster, clip, package,
  sha256}]}`.
- The pages: the candidates page's design, one card per scene with its clip, the launcher-over-it
  toggle, credit, licence and Get.
- Curated: a scene lands by pull request, from the developer or anyone else (decided 2026-12-20), after the developer reviews it. The repository's CI checks a submission the way the app's import does, and renders it.
- **Licences.** Hosted scenes are not linked into the GPL app, so they need not be GPL-compatible,
  but each carries its licence and credit, and anything non-commercial or share-alike is published
  only on terms it allows. Bundled scenes keep §5's rule.

### 6. The shader's page

On `ShaderEditorPage`, above the code box, rows appear only when they apply:
- Speed (slider);
- Intensity (slider);
- Colours (Follow the Look / three swatches);
- one slider per own knob;
- Keep moving (switch).

The shader list gets the gallery row (§5b), and the editor gets Export (§5c).

Copy for the switch: **Keep moving**, "Plays all the time, not only when you wake it. Uses more
battery." Nothing existing is removed or renamed. The page is a settings-like page
(`settings-pages-fragile`), so the change is these rows only. Colours shows three swatches; a tap
opens that colour's field, and its Follow the Look button gives all three back to the Look.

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
   `ShaderInputs`, and the rows of §6 (built without a mockup, on the developer's say, 2026-12-20).
3. **The bundled set.** The developer's pick of three to five from the candidates page, moved into
   the package layout and polished to their notes; `ScenePackage` and `ShaderExamples` on that
   layout; retire what lost.
4. **Import and export.** The package checks, the import preview, `.tlscene` files received by the
   app, and Export in the editor.
5. **The gallery.** The site's repository and CI, the gallery row on the shader page, and the Get
   link.
6. **Cleanup.** §7.

**State, 2026-12-20:** waves 1 to 4 and 6 are merged. Wave 5's site is live
(`PickleHik3/PickleHik3.github.io`: CI checks each scene, renders its poster and clips with the
headless renderer, packs its `.tlscene` and writes `scenes/index.json`; `CONTRIBUTING.md` takes
outside scenes by pull request), seeded with the four bundled scenes; the gallery row is in review.
Left: App Links for Get (needs each edition's release certificate fingerprint in
`/.well-known/assetlinks.json`; until then Get downloads the file, which opens in the launcher),
and which hosted scenes go up first (open question 2). The row shows nothing until the index holds a
scene the app does not ship.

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
- `ScenePackage`:
  - a good package reads into the right source, meta and knob values;
  - each refusal: an unknown entry, a folder or `..`, an oversized entry, a poster past the pixel
    cap, a bad `scene.json`, an unknown format, a newer `minLauncher`, a sha256 mismatch;
  - export then import gives back the same shader.
- Whether frames stop at rest is shown by a frame trace on a device, not a unit test.

## Open questions for the developer

1. ~~Existing installs~~: decided 2026-12-20, saved shaders rest too (Keep moving absent reads as
   off); pre-release users get a Notes line.
2. **The gallery's first scenes.** A second round of candidates, briefed on natural motion after the
   first round's motion was judged unnatural (2026-12-20).
3. ~~Outside scenes~~: decided 2026-12-20, the gallery accepts scenes from others by pull request,
   reviewed by the developer before they land (§5d).
