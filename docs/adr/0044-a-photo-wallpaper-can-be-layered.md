---
status: accepted
date: 2026-11-29
---

# A photo can have depth, by an effect the launcher ships

On screen it is **Depth effects**; the code says Layered photo.

## Decision

1. **The launcher draws it itself.** It is how that wallpaper is drawn, and no shader the user could pick or edit. Leaving depth to shaders kept it out of reach of nearly everyone.
2. **Models find the subject, and only while a wallpaper is made.** ormbg on the GPU, or U-2-Net on the processor, and SAM 2.1 Tiny for taps. They are downloaded when asked for and loaded for that one job. Each run watches memory and stops, or ends its process, before
   the home screen starves. Where neither runs, the depth map is cut instead.
3. **The subject is a layer, and the hole behind it is filled without a model**, by spreading what is round it. The layers move only so far that a thin band of the fill is ever seen.
4. **What stands between the layers is a picture of a widget** ([0064](0064-one-widget-stands-behind-the-subject.md)). So it moves and blurs with the wallpaper, at the price of a new frame for the glass once a minute.
5. **Tilt is off until chosen and moves on Home pages only.** Under terminals it would blur every glass surface again on each frame.
6. **The movement at unlock is only an ornament.** If it cannot play, the picture is simply there.

## Rejected

- **BiRefNet-Lite**: it took 3.7 GB on the processor and does not compile for the GPU. That a model is published for phones does not say that one can hold it.
- **Moving pixels by depth alone**: it stretches the subject's edge.
