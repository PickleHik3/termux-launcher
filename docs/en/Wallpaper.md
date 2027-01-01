# Wallpaper
<!-- asked: how do i change my wallpaper | i cant find where to pick a new background | change wallpaper -->

This page covers choosing a wallpaper, framing it, parallax, video and shader wallpapers, and Depth
effects (a widget behind the subject of a photo). The wallpaper is changed on edit mode's
**Wallpaper** card: touch and hold an empty area of Home and tap **Wallpaper**, or select Wallpaper in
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

Bundled shaders are **Sea Lanterns**, **Slow Burn**, **Starfield** and **Storm District**. Slow
Burn takes its colours from your theme. Starfield also shifts with your
swipes. A shader moves for a few seconds when you unlock, slide pages, switch windows or touch Home,
then rests; turn on **Keep moving** in its settings to play it all the time, which uses more
battery. Its page also has Speed, Intensity, Colours and any sliders the shader offers. A video keeps playing while it
is on screen, so it costs more battery than a photo.

More shaders are in the **Gallery** at the end of the Shader row, and on the
[gallery site](https://picklehik3.github.io/scenes/). Tap one to see it and **Add** it. A shader
someone sends you as a `.tlscene` file opens the same way from Files or the share sheet, or with the
shader editor's **Import file**; **Share** in a shader's editor sends yours. To put your own scene
on the gallery, see its [guide](https://github.com/PickleHik3/PickleHik3.github.io/blob/main/CONTRIBUTING.md).

**Apply** and **Delete** in a shader's editor are changes like any other on the edit page: **Undo** takes one back,
**Discard** all of them, and **Done** keeps them.

Scripts can set a photo with `launcherctl wallpaper set FILE --home|--lock|--both`; see
[launcherctl](LauncherCtl.md).

Glass bends and catches the light of the wallpaper only when the wallpaper was set through the
launcher; see [Look and themes](Look_And_Themes.md#glass).

## Frame it
<!-- asked: how do i fit my photo to the screen | my wallpaper gets cut off at the edges | frame picture -->

A picture you choose with **+** on the Wallpaper card opens in its own framing step. The middle
of the dotted overlay is what Home's first page shows at rest (and the lock screen); the dotted
lines show how far the picture reaches beyond it on each side, the room the wallpaper travels into
as you move. Pinch to zoom: the further out, the less room is left and the less each swipe moves the
wallpaper, until Home shows the whole photo and it stands still. Zoomed in, more pages, windows and
Workspaces show a part of their own. It works the same for photos, videos and Depth effects photos; a
shader over a photo keeps its own steps.

## Parallax
<!-- asked: how do i stop the background from sliding | my wallpaper does not move when i swipe pages | stop background slide -->

Turning Home's pages, or swiping between a Workspace's windows, slides the wallpaper sideways, and moving down
the stack drifts it a little. Each page, window and Workspace always shows the same part of the picture.
A photo opens larger for this, up to 1.4 times, with Home on its middle, so there is something left to show
further along; the framing step is where you change that. **Parallax** on the Wallpaper card (also **Settings → Home → Wallpaper parallax**) turns it off, and the photo
goes back to the size you framed it in. A side the picture does not reach past does not move that way. Only a
wallpaper set through the launcher moves.

## Depth effects
<!-- asked: how do i put a clock behind my photo | i cant move the clock on my wallpaper | wallpaper clock | put a widget behind the subject -->

**Depth effects** on the Wallpaper card turns a photo wallpaper into layers: the background, a widget
between them, and the subject in front. It works on any photo you set through the launcher.

Everything is on the Depth effects card:

- **Choose what is in front**: Depth effects starts with only the photo's main subject in front,
  so floating specks and sparks stay behind. Open this to change it: what stands behind dims, and
  a tap on the picture puts a thing in front or takes it out. **Undo** takes back one tap,
  **Start over** goes back to the main subject, and **Done** (or Back) closes it.
- **Behind the subject** puts one widget between the background and the subject: one of the
  launcher's own, such as the Clock, or one from another app. With none there, it opens the list
  of widgets to pick one. With one there, it opens the widget's card: **Widget settings**,
  **Replace** and **Remove**. A widget from another app may show that app's own setup first.
- **The widget itself**: drag it anywhere on the picture (it lands on the middle when you let go
  near it). Pull the bracket at its corner, or pinch it with two fingers, to make it bigger or
  smaller. Behind the subject it is part of the wallpaper: it shows what the widget shows (the
  launcher's own without their glass card) and takes no touches outside edit mode. It shows on Home
  and on the Assistant's page, and fades out on the way to a Workspace.
- **Tilt** moves the layers as you tilt the phone, on Home pages: the subject most, the widget
  less and the background least, all the same way. **Strength** sets how far. Off by default.
- **Lock screen** puts the layered picture on the lock screen too.

The widget, Tilt and Lock screen stay as you set them when you make Depth effects for another
photo. A clock set up behind the subject before this choice of widgets is now the Clock widget,
with the same face, date line, size and place. Choosing the same photo again sets it plain. Turn on **Depth effects** to bring back the
layers you made, with your taps, without making them again.

## Moving photos
<!-- asked: how do i make my photo move | my picture does not move or animate | moving photo -->

A photo can also be made to move with a shader made from it by an AI tool; see
[Photo shader wallpapers](Photo_Shader_Wallpapers.md).
