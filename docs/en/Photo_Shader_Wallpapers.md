# Photo shader wallpapers
<!-- asked: how do I make my photo move as wallpaper | my photo wallpaper does not move when I swipe | animated photo wallpaper -->

A shader wallpaper can move your own photo: leaves sway, clouds drift, the picture leans a little as
you slide between pages, and a touch pushes it and lets it settle. An AI tool you already use writes
the shader; the launcher runs it. This page covers the three steps, what a depth image is and how to
generate or bring one.

## Make one from a photo
<!-- asked: how do I turn my photo into a shader wallpaper | I pasted the shader but it shows a compile error | create photo shader wallpaper -->

Open **Wallpaper**, choose **Shader** and tap **From a photo**. One page holds the whole flow, top
to bottom: the name, the **Quality** and **Frame rate** choices, then the steps.

1. **Copy the instructions.** Tap **Copy**. They tell an AI tool what the launcher's shader can read
   and how much it may cost per frame, so the shader it writes fits.
2. **Paste them into an AI tool with your photo.** Any tool that takes a picture and writes code
   will do. Ask for the shader, then copy its answer. Back in the launcher, choose the same photo
   with **Choose image** on the **Photo** row.
3. **Bring the result back.** At the bottom, under **Bring the result back**, tap **Paste**. The
   shader is checked as any pasted shader is. A compile error shows under the code; paste it back to
   the AI tool and it will return a fixed shader.

Then tap **Apply**. From there it is the usual flow: the wallpaper previews, **Done** keeps it and
Back goes back to what you had. **New shader** and the pencil on a shader open the same page without
the copy step.

The wallpaper works without a depth image. A depth image adds to it.

## What a depth image is
<!-- asked: how does a depth image change my photo wallpaper | my depth image does not line up with the photo | depth image explained -->

A depth image is a grey picture of the same photo, with the same framing: white where something is
near, black where it is far. A shader uses it to move near things more than far ones, so the photo
seems to have depth.

It has to line up with the photo. If it is cropped or framed differently, parts of the picture move
in the wrong places.

## Generate depth
<!-- asked: how do I generate a depth image for my photo | depth generation failed and I cannot try again | generate depth image -->

Once a photo is chosen, **Generate depth** appears under the **Photo** row. Tap it and the launcher
generates a depth image from your photo on the phone. The first time it downloads a small model
once, and tells you the size before it starts; nothing is downloaded without your yes. After that,
**Generate depth** starts at once. The photo never leaves the phone.

You can cancel a download or a run. If it fails, **Try again** starts it over, or choose a file
yourself. The model can be deleted from **Settings → AI**, under **Models** (**Wallpaper depth**); the
next **Generate depth** downloads it again.

Changing or removing the photo removes a depth image generated from the old photo.

## Bring your own depth image
<!-- asked: how do I add my own depth image to a photo | it says my depth image may not match the new photo | choose depth image -->

Tap **Choose depth image** under the **Photo** row and pick any greyscale image of the same photo
with the same framing, white near. If you change the photo afterwards the depth line says **May not
match the new photo**: tap **Generate** for a new one, or **Remove** it.

## Moving between pages
<!-- asked: how does the wallpaper move between home screen pages | the wallpaper shifts strangely when I change pages | wallpaper page movement -->

A shader is told how far along your pages you are, from 0 at the first page to 1 at the last. With
the tiling desktop on, the AI page counts as the first page, to the left of Home page 1, so Home page
1 sits a step in from 0.

## Where the view is, and where home is in the photo
<!-- asked: how do I frame my photo for the shader wallpaper | the photo framing does not match my home screen view | set photo home framing -->

Two more values tell a shader what a photo wallpaper knows. A shader that does not name them is not
affected, and `tlPageOffset` keeps its meaning and its 0 to 1 range.

- `tlViewOffset` (`vec2`): how far the view has moved from the home view, in screens. `x` is how far
  the pages have panned the wallpaper, divided by the screen's width: 0 on Home page 1, 0.5 half a
  screen along, negative to the left of it. `y` is 0 on Home and grows
  as you go down the Workspaces: a positive `y` is the view moving down the wallpaper. Every shader
  gets it, with or without a photo.
- `tlPhotoHome` (`vec4`, `u0 v0 u1 v1`): where the home view sits inside the photo in `iChannel0`,
  in the same coordinates `texture(iChannel0, uv)` reads, `0` to `1` across the whole photo with
  `(0, 0)` at the bottom left. A shader with no photo gets `(0, 0, 1, 1)`.

When you choose a photo for a shader the launcher first shows the same framing view as for a photo
wallpaper: drag and zoom to place the home screen, and the dotted overlay shows the pages' reach.
The shader still gets the whole photo; `tlPhotoHome` is the part you framed. A photo chosen before
this existed has no framing, and `tlPhotoHome` is the centre of the photo cut to the screen's shape.

This shader pans the photo the way a photo wallpaper pans. `v` counts up from the bottom, so the
view goes down by taking `y` off:

```glsl
void mainImage(out vec4 fragColor, in vec2 fragCoord) {
    vec2 uv = fragCoord / iResolution.xy;
    vec2 size = tlPhotoHome.zw - tlPhotoHome.xy;
    vec2 low = clamp(tlPhotoHome.xy + vec2(1.0, -1.0) * tlViewOffset * size, vec2(0.0), vec2(1.0) - size);
    fragColor = texture(iChannel0, low + uv * size);
}
```

A depth image stays lined up: framing never crops the photo, so the depth image fits it as before.

## A Layered photo as the photo
<!-- asked: how do I use a layered photo as my shader wallpaper | the subject mask does not line up with my shader effect | layered photo shader -->

When you choose a photo for a shader, **Choose a photo** also lists the Layered photos you have made.
Pick one and the shader gets its photo and its depth image, and a third input:

- `iChannel2`: the subject mask, a grey picture the same shape as the photo, white where the subject
  is, black elsewhere, and grey along a soft edge such as hair, the same cut-out the Layered photo
  draws. Read it with `texture(iChannel2, uv).r`, at the same `uv` as the photo.
  When the photo has no subject mask, because it came from the gallery or the Layered photo is gone,
  `iChannel2` reads `0` everywhere and `iChannelResolution[2]` is `(0, 0, 0)`, so a shader can tell.

A shader that does not read `iChannel2` draws as it always did.

If the Layered photo has a widget behind the subject, the launcher draws it over the shader's
output, and then the subject in front of it, so the widget sits behind the subject. The subject is the photo at the
home view (`tlPhotoHome`) cut out by the mask. It lines up with a shader that draws the photo there,
as the example above does with no pan. A shader that moves, warps or recolours the photo does not
line up with it: the subject then shows over the shader as a flat copy of the photo. To avoid that,
remove the widget on the Depth effects card in edit mode. The subject is left out too, and the
shader draws alone. A photo with no subject shows the widget on top.

## Without depth
<!-- asked: how do I remove the depth image from my wallpaper | I want the shader to work without depth | remove depth image -->

**Remove** takes the depth image away. The shader then works from the photo alone, and the wallpaper
looks right either way.
