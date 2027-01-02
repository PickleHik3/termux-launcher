---
status: accepted
date: 2026-09-27
---

# Every glass surface samples one stored frame, where it stands

Glass that held a cut-out of the blurred wallpaper had to be cut again whenever it moved. Each cut was a bitmap the size of the
surface, made on the main thread in the middle of a slide, and five blur levels at full size overran the memory meant for them.

## Decision

1. **The wallpaper is blurred once for each blur level** and kept (`WallpaperBlurCache`). Every glass surface draws that one frame
   through a shader, aimed on every draw at where the surface stands (`SharedFrameDrawable`, `GlassAnchor`). Nothing cuts a bitmap in a slide.
2. **The frame is kept at the size it was blurred at**, about a quarter of the screen, and scaled up as it is drawn. Only the sharp
   frame, the wallpaper itself, and very light blurs stay larger.
3. **One place says which part of the screen a frame stands for** (`WallpaperBlurCache.frameRectRef`), whatever its size in pixels.
4. **What a surface lays over its frame is built in one place** (`chrome/GlassStack`), so two surfaces of one material cannot drift apart.

## Rejected

- **Cutting the pieces off the main thread**: they still jump as they are swapped in, and still cost a bitmap for each surface.
