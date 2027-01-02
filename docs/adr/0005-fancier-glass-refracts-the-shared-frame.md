---
status: accepted
date: 2026-09-28
---

# One shader bends every glass surface

On screen the switch is **Glass refraction**.

## Decision

1. **One program** (`chrome/GlassRefraction`) draws the glass everywhere. For the stored frame it is the surface's paint, with the frame as
   its input and the aim as uniforms, so a surface at rest costs nothing and a moving one a few numbers. For a live picture it runs as an effect.
2. **Programs are compiled when the look changes, never in a draw.**
3. **Where two surfaces are one sheet, the shared edge is a seam**: no rim and no bend there.
4. **One rule says when it runs** (`FancierGlassPolicy`): Android 13 or later, the switch, and a wallpaper set in the launcher, one for the
   launcher alone included. Elsewhere glass is drawn flat.
5. What the glass looks like is [0033](0033-glass-is-a-physical-material.md).

## Rejected

- **An effect for each surface over its own view**: it needs a layer of its own for every surface in every frame, and bends the tint and
  the grain along with the picture.
