# Terl — workspace reel variants

Three independent, self-contained HTML/CSS/JS prototypes. No dependencies, build steps, or combined preview.

| File | Rows × columns | Preview size (CSS px) | Arrangement |
|---|---|---|---|
| workspace-reel-1x1.html | 1 × 1 | 40 × 40 | Adaptive (vertical by default) |
| workspace-reel-1x2.html | 1 × 2 | 76 × 40 | Horizontal |
| workspace-reel-2x1.html | 2 × 1 | 40 × 76 | Vertical |

## Preview
Open each HTML file directly in a browser. Drag along the reel axis, tap a visible adjacent glyph, scroll, or focus the reel and use the matching arrow keys. Home/End selects the first/last workspace. The default state is Terminal 1, with Home at index 0 followed by six numbered terminal glyphs. No wrapping at the ends.

For the square variant, append `?axis=x` to preview horizontal orientation (or `?axis=y` for vertical). All variants accept `?n=4` to preview four terminal workspaces. The example supports up to 100 terminal workspaces.

## Approved visual geometry
- Consistent outline Home and numbered terminal glyphs, 28 × 26 CSS px SVG viewport.
- 17 px container corner radius; same translucent-style blue-gray gradient and subtle border.
- 170 px camera perspective, 49° angular step, 23 px cylinder radius in the square version and 34 px radius in the other two.
- One shared cylindrical trajectory: rotateX for vertical travel; rotateY for horizontal travel. Neighbouring glyphs recede in depth and fade with distance. Axis-aligned edge masks soften clipping.
- Drag sensitivity: 27 px per workspace. End resistance: 0.18. Snap: 0.21 interpolation per animation frame, as in the approved preview. Reduced-motion mode skips the settling animation.

## Integration
`window.workspaceReel.select(index)` synchronizes the active workspace; `setCount(n)` updates the number of terminals; `setAxis('x'|'y')` changes orientation on the 1 × 1 only. `index` and `count` expose current state. The reel dispatches a bubbling `workspacechange` event with `{index, kind}` on selection changes. The files are isolated browser prototypes, not native Android code. No haptic feedback or launcher workspace integration is implemented. CSS pixel sizes are preview values, not validated Android dp dimensions or touch target sizes. In the native launcher, use the launcher state as the source of truth and make the settle animation frame-rate independent; preserve the existing visual footprint while ensuring sufficient hit area.
