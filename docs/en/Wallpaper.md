# Wallpaper
<!-- asked: how do i change my wallpaper | i cant find where to pick a new background | change wallpaper -->

This page covers choosing a wallpaper, framing it, parallax, video and shader wallpapers, and Depth
effects (a clock behind the subject of a photo). The wallpaper is changed on edit mode's
**Wallpaper** card: hold an empty spot on Home and tap **Wallpaper**, or select Wallpaper in
[edit mode](Edit_Mode.md).

## Choose one
<!-- asked: how do i set a video as my wallpaper | my moving background drains the battery | pick new background -->

The Wallpaper card is the picker:

- **Photo**, **Video** and **Shader**.
- Your recent picks: the last eight you tried are remembered.
- Android's own picker, for a wallpaper app.

A picked photo, video or shader shows at once on the live screen and is kept only on **Done**; Back
puts the old wallpaper back. A video or shader that has played once stays your wallpaper after a
restart.

Bundled shaders are **Starfield**, **Aurora**, **Caustics** and **Water**. Starfield also shifts
with your swipes. Video and shader wallpapers keep drawing while they are on screen, so they cost
more battery than a photo.

Scripts can set a photo with `launcherctl wallpaper set FILE --home|--lock|--both`; see
[launcherctl](LauncherCtl.md).

Glass bends and catches the light of the wallpaper only when the wallpaper was set through the
launcher; see [Look and themes](Look_And_Themes.md#glass).

## Frame it
<!-- asked: how do i fit my photo to the screen | my wallpaper gets cut off at the edges | frame picture -->

Placing a picture has its own framing step: tap the crop glyph on the Wallpaper card. The middle
of the dotted overlay is what Home's first page shows at rest (and the lock screen); the dotted
lines show how far the picture reaches beyond it on each side, the room the wallpaper travels into
as you move. It works the same for photos, videos, shaders and Depth effects photos.

## Parallax
<!-- asked: how do i stop the background from sliding | my wallpaper does not move when i swipe pages | stop background slide -->

Turning Home's pages slides the wallpaper sideways, and moving down the stack drifts it a little.
**Parallax** on the Wallpaper card (also **Settings → Home → Wallpaper parallax**) turns it off. A
side the picture does not reach past does not move that way. Only a wallpaper set through the
launcher moves.

## Depth effects
<!-- asked: how do i put a clock behind my photo | i cant move the clock on my wallpaper | wallpaper clock -->

**Depth effects** on the Wallpaper card turns a photo wallpaper into layers: the background, a clock
between them, and the subject in front. It works on any photo you set through the launcher.

Everything is on the Depth effects card:

- **Choose what is in front**: Depth effects starts with only the photo's main subject in front,
  so floating specks and sparks stay behind. Open this to change it: what stands behind dims, and
  a tap on the picture puts a thing in front or takes it out. **Undo** takes back one tap,
  **Start over** goes back to the main subject, and **Done** (or Back) closes it.
- **Clock** puts the clock between the background and the subject; its switch turns it on or off,
  and tapping the row opens its look: the face (eight to choose from), the colour and the date
  under the time.
- **The clock itself**: drag it anywhere on the picture (it lands on the middle when you let go
  near it). Pull the bracket at its corner, or pinch it with two fingers, to make it bigger or
  smaller. It is part of the wallpaper, not a widget, and takes no touches outside edit mode.
- **Tilt** moves the layers as you tilt the phone, on Home pages: the subject most, the clock
  less and the background least, all the same way. **Strength** sets how far. Off by default.
- **Lock screen** puts the layered picture on the lock screen too.

The clock, Tilt and Lock screen stay as you set them when you make Depth effects for another
photo. Choosing the same photo again sets it plain. Turn on **Depth effects** to bring back the
layers you made, with your taps, without making them again.

## Moving photos
<!-- asked: how do i make my photo move | my picture does not move or animate | moving photo -->

A photo can also be made to move with a shader made from it by an AI tool; see
[Photo shader wallpapers](Photo_Shader_Wallpapers.md).
