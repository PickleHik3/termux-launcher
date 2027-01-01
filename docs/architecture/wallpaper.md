# The wallpaper

How photos, videos, shaders and Depth effects work now, for someone changing their code. What the user sees is in
[the guide](../en/Wallpaper.md), why it is so in [the decisions](#decisions), the words in
[the glossary](../glossary/wallpaper-linux-apps-terminal.md). Change this page in the commit that changes what it says.

## Before you change it

- **The launcher draws its own wallpaper.** Android shows one at a zoom it does not tell, so glass cut from our own picture would never line up.
  `WallpaperBackdropView` paints the very frame the glass is cut from. `WallpaperBackdropPolicy` says when that is possible.
- **Ask `HomeWallpaper` what is on Home.** A wallpaper set by another app is foreign: there is no original of it, and the one on disk belongs to
  an older photo.
- **Every change to the kept picture takes `WallpaperMutationLock`**, on a worker, never on the main thread. The picture, its framing and its
  preferences change together (`FramedPicture`).
- **What the user framed is never written over.** The view shown is worked out from it each time (`HomeViewPolicy.shown`), so Parallax and an
  update need not rewrite it.
- **One class moves it.** `WallpaperPan` is the only writer of where the wallpaper stands, from `WallMap`'s spot for the place in front.
- **A user's shader runs inside the home screen's process.** Keep it behind `ShaderSafety`: a slow one loses quality, and one that has
  not yet drawn for 3 s when the process dies is put back to a photo. After those 3 s it is trusted, and starts again even after a crash.
- **A shader's helper may not be called `hash` or `noise`.** Some drivers refuse them. `ShaderExamplesTest` checks the shipped ones; try each on an emulator as well.

## Kinds

| Kind | Drawn by | Moves |
|---|---|---|
| Photo | `WallpaperBackdropView` | With the places, when Parallax is on |
| Photo with Depth effects | The same view, as background, widget, subject | The subject further than its background, and with a tilt of the phone if the user wants |
| Shader | `SceneLayerView`, on a surface and a thread of its own | For about 4 s after a wake, then it stops and freezes |
| Video or GIF | The same layer, through `VideoChannel` | While it is in sight |

**Shaders and videos play only with Live blur on** (Android 13 and later); otherwise their still shows. Battery saver, heat, Reduce idle activity and Remove animations stop them.
`SceneController` owns the moving layer and feeds it. With a photo chosen there is no such view at all.

## Shaders

- `SceneWake` is the clock. At rest no frame is asked for, and the glass holds the picture it stopped on. A wake only rides on work the launcher already
  does: the screen coming on, a slide, a touch on Home or the Dock, a long press. Never add a timer.
- Keep moving, on a shader's page, runs the clock always. Lazy mode, battery saver, heat and Remove animations still stop it.
- A scene is one package (`ScenePackage`): `image.glsl`, `scene.json` and a poster. The shipped ones are in `assets/shaders/scenes/`, a shared one is a
  `.tlscene` file, and an import checks names and sizes before anything is saved.
- Hosted scenes are in another repository, `PickleHik3/PickleHik3.github.io` under `scenes/`, and come in by pull request.
- A shipped scene needs a licence the GPL takes, and a line in `THIRD_PARTY_NOTICES.md` when it is not original. Shadertoy's default licence does not do.
- A scene names no function of its own `hash`, `noise` or `noise1` to `noise4`: an emulator's GL refuses them (`ShaderExamplesTest`).

## Depth effects

- In code it is a Layered photo (`LayeredPhotoWallpaper`). What stands in front belongs to the photo. The widget behind it, Tilt and the lock screen are one choice
  for every photo (`DepthLook`).
- The widget is a picture of itself, taken again at most once a second (`BehindLayer`). Glass takes that picture at most once a minute.
- On the home view the layers add up to the plain photo. `LayeredPhotoLayers` is the one rule for how far each may move.

## Trying one on

Edit mode shows a pick in the launcher at once, and sets it on the phone once, on Done (`PendingWallpaper`, `EditWallpaper`). A record on disk says what was under way, so a
preview a dead process left is put back at the next start. A picture can also be for the launcher alone: then the window stops asking for Android's.

## What must stay fast

- **At rest a shader draws nothing**, and a scene's frame never redraws the launcher's window.
- **Time a video by the clock, not by the last frame.** Sleeping from the frame's own time turned 30 frames a second into 22 (`5b4a0c7494`). The
  decoder has a thread of its own (`d4e4126fd2`), and the next frame waits before it is due (`2d9e9cedb8`).
- **Draw a Depth photo's layers straight into the blur.** Full copies for each page were about 530 MB of short-lived pictures in 22 s of swiping
  (`bb800b8ae1`, `b3710de531`).

## Decisions

| For | Read |
|---|---|
| User shaders in GLSL | [0024](../adr/0024-the-wallpaper-moves-in-glsl.md) |
| Rest, wakes, knobs and packages | [0066](../adr/0066-a-shader-wallpaper-rests-until-something-wakes-it.md) |
| Layers, and the widget behind the subject | [0044](../adr/0044-a-photo-wallpaper-can-be-layered.md), [0064](../adr/0064-one-widget-stands-behind-the-subject.md) |
| Framing, and the room around it | [0047](../adr/0047-a-wallpaper-is-a-home-view-with-reach.md), [0097](../adr/0097-a-place-is-a-column-and-a-row.md) |
| A wallpaper for the launcher alone | [0102](../adr/0102-the-launcher-can-wear-a-wallpaper-of-its-own.md) |
