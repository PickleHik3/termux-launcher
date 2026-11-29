---
status: accepted
date: 2026-11-29
amends: 0024 decision 1 (the launcher ships no scenes of its own); the 2026-10-06 removal of the wallpaper vision models
---

# A photo wallpaper can be layered, by an effect the launcher ships

Spec: [#464](https://github.com/PickleHik3/termux-launcher/issues/464).

The phone could make a depth map from a photo, and nothing used it except a shader the user wrote
by hand. On 2026-11-29 the developer decided to turn that into a finished feature: the **Layered
photo**, with a **wallpaper clock** behind the photo's subject, **slide depth**, an opt-in
**wallpaper tilt** and an entrance on unlock.

1. **The launcher ships one effect.** A Layered photo is drawn by an effect of the launcher's
   own. It is how that wallpaper draws: it is not listed among the user's shaders and cannot be
   picked or edited. ADR 0024 still holds for everything else: no catalogue of scenes, and the
   Shader kind stays the user's. The alternative, leaving depth to user shaders, kept the feature
   out of reach of nearly everyone.
2. **Wallpaper vision models return, for making only.** The subject comes from ormbg on the
   phone's GPU, or from U-2-Net on the CPU where the GPU cannot open ormbg, and tap-to-choose
   from SAM 2.1 Hiera Tiny. They download on demand with the depth model (about 328 MB with
   ormbg, about 240 MB with U-2-Net) and are loaded only while a wallpaper is being made. The
   models removed on 2026-10-06 fed a wallpaper reader and living stills that stay removed;
   these feed one deliberate, one-off make, where a wait with visible steps is acceptable. A
   phone on which neither subject model runs cuts the depth map instead.

   The first choice, BiRefNet-Lite, was dropped after measuring on pong (2026-11-29, #465): on
   the CPU it passed 3.7 GB before one run finished, and on the GPU it does not compile. ormbg
   on the GPU takes about 2.3 s per photo near 1.1 GB. A model being published for LiteRT says
   nothing about whether a phone can hold it, so every subject run carries its own memory
   guard: it cancels the run when free memory falls under a floor and, when a cancel cannot
   land, ends the AI runtime process rather than let the home screen starve.
3. **The subject is a layer, the hole behind it is filled without a model.** Pushing pixels by
   depth alone stretches the subject's edge; an inpainting model was one more large download.
   The background is filled by spreading surrounding pixels and the layers move only far enough
   that a thin band of the fill is ever seen.
4. **The clock belongs to the wallpaper, not to a page.** It is a picture between two wallpaper
   layers, so it pans and blurs with them and shows under glass on every page. The cost is
   accepted: while the clock is on, the frame all glass samples is remade once a minute, the one
   exception to "at rest, nothing draws". A widget between the layers was ruled out, because a
   widget is a view that takes touches and could not live inside the wallpaper.
5. **Tilt is opt-in and never reaches the Terminal page.** Tilting repaints while the phone is
   held; under the Terminal page it would re-blur every glass surface each frame. It runs on Home
   pages only and stops when the phone is still, on battery saver and when the launcher is not in
   front.
6. **The clock's resting state is shown.** The launcher is not a wallpaper service and cannot
   see the lock screen's clock or its unlock animation, so the entrance is a flourish played on
   unlock and cold start, never a gate: if it cannot play, the clock is simply there.

Video wallpapers are outside this decision.
