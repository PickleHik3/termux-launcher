---
status: superseded by 0004
date: 2026-09-26
---

# Wallpaper parallax reads from a pre-blurred wide frame, not a real-time blur

The managed wallpaper was blurred once per radius into a frame 1.5x the screen width, and each glass
surface shifted where it sampled that frame as the places slid, so nothing was re-blurred while
moving. Real-time blur (`RenderEffect`, AGSL) was rejected as too costly per frame.

Superseded by [ADR 0004](0004-every-glass-surface-samples-the-shared-frame.md): the per-surface crops
are gone and every surface samples the shared frame through a shader. The full text is in git history.
