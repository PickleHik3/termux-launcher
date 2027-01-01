# Glass and screen effects

How glass and the CRT, TFT and Starfield effects work now, for someone changing their code. What the user sees is in
[the guide](../en/Look_And_Themes.md), why it is so in [the decisions](#decisions), the words in
[the glossary](../glossary/look-and-motion.md). Change this page in the commit that changes what it says.

## Before you change it

- **Never work out what a glass wears.** Name the wearer and take the whole answer: `TrmxLookStore.wear(Wearer)` gives Opacity,
  Blur, grain, tint and corners together. Glass that wore its neighbour's look was the bug that kept coming back.
- **Join through `GlassService.join`.** The service decides the kind, the layers, when a picture is taken again and when it is let go.
  A surface decides nothing about timing. Keep the `GlassHandle` while attached, and `release` it.
- **A surface keeps one picture for its life.** It may not change as a slide starts or lands: that was every glass pop.
  Its kind changes only on a policy event: the Live blur switch, battery saver, short memory, a Live slot coming free, or a sheet at rest over it.
- **Never draw a SurfaceView by reference into a recording.** It moves the real surface. `BackdropRecording` holds the rule.
- **Blur 0 is a choice, not "no glass".** Live glass and the stored frame both show their picture then, sharp and bent. Only an opaque glass takes none
  (`SheetGlass.samplesBackdrop`, `asksLive`). Never ask for `blur > 0`.
- **Ink is measured on what stands behind**, which is `ScreenGround`'s to say, and the same class paints it. Measure anywhere else and the words
  are judged on a ground nobody sees.
- **A look complaint is answered with a physical number or a Look**, not with a new gain or overlay: some 35 such fixes once had
  to come out again.

## Where the picture comes from

| Kind | What the glass shows | When |
|---|---|---|
| Wallpaper (the stored frame) | The wallpaper, blurred once for each radius and kept (`WallpaperBlurCache`) | Live blur off, or nothing but a still wallpaper beneath |
| Live | What the window draws beneath it, recorded (`LiveBackdrop`) | At most 8 surfaces that record at once. A pane over a still wallpaper counts as Live too, but draws the stored frame and takes none of the 8 |
| Snapshot | One picture of it | Menus, which stand in a window of their own |

Every glass aims the same stored frame at where it stands on the screen, so a slide blurs nothing again. The Dock and the keyboard go back
to the stored frame while only a still wallpaper lies beneath them (`GlassRoutePolicy`): going back waits for rest, going live does not.
A playing wallpaper keeps them live.

**In the Docked style the Dock and a docked keyboard are one sheet.** The bar's own glass runs on behind the keyboard, which then paints none and wears the Dock's Opacity and Blur
(`DockedSheet`). That needs Android 13 and the Dock at the bottom; with a side Dock, in the Floating style or on an older Android the keyboard has its own.

Below Android 13 glass does not bend, and Live blur, which needs the bend, is out. The stored frame works on every version.

## Parts

Packages are under `app/src/main/java/com/termux/app/`.

| Part | Owns |
|---|---|
| `look/TrmxLookStore`, `look/TrmxGlass`, `look/Wearer` | What each glass wears. Pure |
| `glass/GlassService`, `glass/GlassRegistry` | Who has which kind, and the commit: the frame table's last step |
| `glass/GlassResidency` | What the windows' glass holds by how far away they are |
| `chrome/LiveBackdrop`, `chrome/BackdropLayers` | The live picture: the ground, the pages and what is near, each taken again for its own reason |
| `chrome/GlassRefraction`, `chrome/GlassSlab` | The shader, and the same sums in Java for the tests. Change both |
| `chrome/GlassStack` | One surface's whole material: frame, frost, bend, tint, grain, rim |
| `chrome/ScreenGround`, `chrome/GroundStripView` | What stands behind the windows |
| `chrome/LiveBlurPolicy` | Whether Live runs at all |
| `memory/MemoryBudget` | How much each store of pictures may hold, and the order they let go |

## Screen effects

- A pane's own program is `terminal/PaneRetroEffect`: bend, glow, colour and vignette. What a finger points at goes through the same
  bend (`ScreenBend`), or a tap lands a cell off near a corner.
- The Dock, the bars and the keyboard wear a **case** (`RetroCase`), painted by `RetroCaseSkin` alone. Ask it for a slab, a well, a key or a display;
  never draw plastic in a view. Null is the whole off-switch.
- `RetroStage` fades the case and the lines together with the slide, from Home to a Workspace.
- An effect never resizes a pane's terminal. A Terminal widget in a case is resized once where the Look's corners are under 18 dp.
- A new effect answers to something that happened and ends. One that runs by itself is off until chosen, and stops out of sight.
- A new glass, battery or motion setting gets a line in `EffectsPreset`, or a reason in `EffectsPresetTest` why not.

## What must stay fast

- **Compile no shader in a slide.** They are made ahead on a worker (`f6c1fc31af`), and Live glass makes only the one it draws with (`1b437128e7`).
- **Take pictures between gestures** (`238c513fb5`). A retake at the first move, in the settle and at the landing cost a frame each.
- **Don't clip with a path the GPU cannot.** It is drawn into a mask the size of the screen on the processor, every frame. Use rounded rectangles, one
  clip each, and past four windows one layer (`026a190b3a`, `71cd776a55`).
- **Layers over the whole screen add up.** Glass that fades is drawn through two layers, not one for each part (`0d6f066b3c`).
- **Android runs a render effect again when another part of its view shows.** A pane that slides is held as its finished picture
  (`4d7d7c4dec`, `73dfaddd17`), and so is one under a sheet of glass (`50794ee913`).
- **Only the edge needs the lens.** The flat middle has a small shader of its own (`9ed2f7af39`).
- **Never wait for the GPU on the main thread.** That once held it 1.1 s in a swipe (`PageLayerCapture`).
- **Let go of what no glass can ask for.** Trying Looks left 48 MB of blurred frames behind (`89c5b8fc73`). From Android 14 the
  system no longer warns in time, so the launcher reads free memory itself.

## Decisions

| For | Read |
|---|---|
| One stored frame, and its bend | [0004](../adr/0004-every-glass-surface-samples-the-shared-frame.md), [0005](../adr/0005-fancier-glass-refracts-the-shared-frame.md) |
| One picture for life, and the kinds | [0029](../adr/0029-each-glass-surface-keeps-one-picture.md) |
| Glass as a physical slab, and its numbers | [0033](../adr/0033-glass-is-a-physical-material.md) |
| One look, and the tiers | [0031](../adr/0031-one-look-and-what-may-differ.md) |
| Wearers, and one way in | [0063](../adr/0063-glass-is-resolved-per-wearer-and-handed-out-by-the-service.md) |
| Live only where it shows something | [0067](../adr/0067-glass-goes-live-only-where-something-is-beneath-it.md) |
| Words that stay readable | [0014](../adr/0014-legibility-is-one-contract.md) |
| Memory | [0065](../adr/0065-the-launcher-judges-memory-pressure-itself.md) |
| Screen effects and their case | [0070](../adr/0070-each-pane-is-a-screen-of-its-own.md), [0074](../adr/0074-a-crt-makes-the-chrome-a-television-set.md), [0077](../adr/0077-every-screen-effect-dresses-the-controls.md), [0100](../adr/0100-a-screen-effects-controls-are-as-see-through-as-their-glass.md) |
| Presets | [0071](../adr/0071-an-effects-preset-names-the-switches.md) |
