---
status: accepted
date: 2026-11-03
amends: performance.md rule 3 (glass samples the shared frame), ADR 0002 and 0004 (the stored frame stays the default, no longer the only picture)
---

# Glass records what is beneath it

Spec: [`project-docs/active/live-glass-2026-11-03.md`](../../project-docs/active/live-glass-2026-11-03.md).

Glass was a picture of the wallpaper alone, blurred once per radius and stored. A floating window over
Home could not show the widgets under it, and a card sliding in showed only wallpaper. The panels that
did show what was behind them (drawer, palette, sheet, menus) used `RealtimeBlurView`, a software blur
that redrew the whole decor into a bitmap in a pre-draw listener, which caused most of their jank.

## 1. One backdrop service, three kinds

Every glass surface declares one kind:

- **Wallpaper**: the stored pre-blurred frame. The status bar (with its window chips), plank, A-Z host
  and the other bars. Costs nothing while moving. A floating window's titlebar is Live with its float.
- **Snapshot**: the drawer, command palette, terminal sheet and menus while Live blur is off. Recorded
  once into a GPU bitmap on open and on settle, frozen while moving.
- **Live**: the dock, floating windows (titlebars with them), widgets, and the panels too while Live
  blur is on. Re-recorded and re-blurred on frames where something beneath it changed.

Panels follow the switch: Snapshot and Live are the same recorded picture; the switch only decides
whether it refreshes while the panel is open.

## 2. One recorder: only what is beneath

`LiveBackdrop.recordBelow(surface)` walks from the surface up through the `LiveBackdrop.Container`
parents and draws, in z-order, only what is drawn before it: siblings, the page, the wallpaper. A
surface never records itself or anything above it, so glass on glass falls out. The recording reuses
each view's cached display list and is blurred on the GPU at a quarter of the scale (`RenderEffect`).
Every recording draws the window's ground first (`LiveBackdrop.drawGround`), so a flat or self-drawn
ground never leaves the picture see-through.

A float's titlebar costs no slot: the float's one picture records `titlebarHeight` more above its slab
(`LivePicture.setReachTop`), which is what lies beneath the strip, and the strip's glass draws that
picture from where it stands (`LivePicture.aimAt`, `aimedDrawable`). Both go with the float: same gate
(`FloatLiveGlass.wants`), same release.

## 3. One effect builder, one picture seam

`GlassEffects` builds the refraction effect for every dock style, the nav strip and Live widgets. What
a surface draws behind its glass comes through `GlassPicture`: `StoredPicture` wraps the stored frame,
`LivePicture` draws the recorded node at the surface's aim. No copy per dock style or surface; a dock
style changes only `DockSurfaceSpec` numbers.

### 2a. The page layer (2026-11-07)

While the wall moves (`LiveBackdrop.Wall`, `PaneWallLayout.isMoving`), a surface whose beneath holds
the wall draws two layers (`BackdropLayers`, then `WallSwipeGlassPolicy`): the ground and the chrome
stay in the recording and are drawn live, so parallax, scene, bars, dock and keyboard move as usual;
in the wall's place is a quarter-scale picture of the pages, rendered once offscreen as the swipe
starts (`PageLayerCapture`) and only moved by the pages' travel. What animates in place on a page holds
still under the glass for the swipe. When the pages stop moving together, or the picture has not landed
yet, the surface records as in §2. At rest under a live scene the page layer is the pages themselves on
a cached layer, so a scene frame does not re-blur them. The page layer counts in the picture's share of
the budget (§4). A float's picture that reaches above its slab has its page layer cover the titlebar
strip too.

### 2b. Backdrop layers (2026-11-07)


While the wall moves, the one recording is replaced by **backdrop layers** (`BackdropLayers`,
`LiveBackdrop.layersPlan`), composited in the glass's one draw (`LivePicture.showLayers`); §2a's page
layer becomes the pages layer:

- **Ground**: the stored pre-blurred frame the Wallpaper kind samples (`WallpaperBlurCache.peek`),
  drawn where the surface stands and at the parallax offset, never re-recorded or re-blurred for a
  move. Over a live scene it is the scene's frame, blurred over the band the surface sweeps, recorded
  again only for a new scene frame.
- **Pages**: under the dock or a float on the pinned layer, §2a's capture, taken blurred (stored
  frame's colours and frost) and moved by the pages' shift.
- **Local**: what is beneath the surface on its own page or float, or the chrome under the dock,
  recorded once into the record node; the blur node blurs only it.

A move is a translation property on an aim node outside the blurred layers; a tilted or sunk page
re-records a two-operation aim node around its matrix. The glass's display list does not change and no
layer is blurred again for a move. A page that is a hardware layer (tilt, sink, posed transitions)
still re-renders the glass's rect of that layer each frame.

The first frame of a swipe and the landed frame are the one resting picture, recorded as in §2. A layer
that cannot be held falls back to the §2 recording for those frames: pages that turn, fade or overlap a
surface on a page (plank tilt, sink, Depth, Carousel, Stack, Fade under the dock), a capture still
rendering, no resident stored frame, or chrome beneath the wall in the band a page surface sweeps.
Layers blurred apart differ from their blurred composite at soft edges of translucent content; accepted.

**See through** (Battery & performance): All layers (default) or One layer. Under One layer a Live
surface with another Live glass above it keeps its content but draws its own glass as the Wallpaper
kind (stored frame at its offset, ground layer alone) and records nothing; the glass above records it
(`BackdropLayers.drawsStored`, `LiveBackdrop.markGlassAbove`). (Removed by §2c when it lands.)

Memory: the ground shares the stored frame; the pages capture is the size §2a's was; the local layer is
the blur node's. A scene ground adds one quarter-scale layer of its band, counted in the picture's
share (`LiveBackdrop.MAX_LAYER_BYTES`).

### 2c. One picture per surface for its life (2026-11-17)

[ADR 0029](0029-each-glass-surface-keeps-one-picture.md) amends §1 and §2b. There is a fourth kind,
Compositor (the keyboard's frost over the X11 screen). A Live surface always draws its backdrop layers,
so the switch between one recording at rest and layers while moving goes, and so do each picture's own
stale test. Kinds change only on a policy event. **See through: One layer** and its Battery &
performance row are removed. Until that build lands (step 4 of
`project-docs/active/window-restructure-2026-11-17.md`), the app is as §2a and §2b describe.

## 4. Live is opt-in and budgeted

One **Live blur** row in Battery & performance, off by default, covers the dock, floats and widgets.
`LiveBlurPolicy` also requires Android 13 or later, Glass refraction, an in-app wallpaper, no battery
saver, no low-memory preset and not lazy; when any term fails the surface draws the stored frame at
once.

The recorder holds at most 8 live surfaces, about 8.8 MiB, asserted by `LiveBackdropBudgetTest`. When
more want a slot the priority is dock, then floats, then widgets. Layers are released when a surface
leaves the screen, under memory pressure and when the switch goes off.

## 5. Android 8 to 11

A `RenderNode` cannot be blurred before Android 12. Panels there take a software Snapshot:
`LiveBackdrop.drawBelow` on a software canvas, blurred with RenderScript, about 2.1 MB while a panel is
open and released on close. A failure falls back to the frost or the tint. The bars use the stored
frame. `RealtimeBlurView` and its blur implementations are deleted.

## Consequences

- Rule 3 of `performance.md` is narrowed: blur through `RenderEffect` on the RenderThread, and a
  re-record only when content beneath changes, are allowed; a software capture in a pre-draw listener
  is not.
- The default is unchanged. With Live on nothing draws at rest, but a frame where something beneath the
  glass changes (a slide, a printing terminal, the clock's seconds hand) re-blurs the surfaces above it.
- Built-in widgets take the live picture; third-party AppWidgets wear no glass and stay out.
- The thick-glass shape (bevel, dispersion, Fresnel reflection, key light) is parked.
