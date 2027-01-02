---
status: accepted
date: 2026-11-22
---

# Glass is a physical material, and its controls are physical

Our glass looked like an effect: two rims, thick neon edges, glints that grew with speed. About 35 fixes existed to make that rim behave, and each complaint added another. Research:
[`docs/research/glass-realism-2026-11-22.md`](../research/glass-realism-2026-11-22.md).

## Decision

1. **Glass is a slab.** One distance field gives its outline, its rounded edge, its normal and its rim, the same everywhere. Light is bent by Snell's law through its thickness and worked out in linear light. The rim is drawn once, by the shader.
2. **It is lit by its surroundings.** The edge reflects the blurred wallpaper just outside it. There is no fixed light and no glint, and the rim is an even line.
3. **The controls are physical numbers.** Opacity, Blur, Tint, Grain, Depth, Edge brightness and Edge width. Near its top, Edge brightness also splits the colours at the edge. A Look sets them together: Clear, Prism, Frosted, Tinted, Solid, and Custom. A new install wears Frosted, and the
   numbers are in `look/TrmxLooks`.
4. **Motion comes from how a page is turned, not from its speed.** Moving sideways changes nothing in the glass.
5. **The focused window is marked by light under its glass**, in the accent colour, which the edge bends into view. With nothing to bend it (an opaque window, Depth 0, or no Glass refraction, as below Android 13) a thin line is drawn instead. The mark never vanishes, and nothing repaints at rest.
6. **A glass asks for its live picture whenever its tint lets anything through**, at any Blur.

## Consequences

- A complaint about how glass looks is answered with a physical number or a Look, not with a new gain or an overlay.
- Edge width is one share for all glass, with one limit in dp, because pieces that meet at a seam would otherwise bend apart.
