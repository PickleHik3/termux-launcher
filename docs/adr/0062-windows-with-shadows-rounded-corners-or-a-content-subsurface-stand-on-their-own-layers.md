---
status: accepted (built and merged 2026-12-17; no phone check is on record)
date: 2026-12-17
---

# 0062. Windows with shadows, rounded corners or a content subsurface stand on their own layers

Builds on ADR 0058 (own layers) and ADR 0059 and 0060 (lent buffers).

## Context

A window on its own layer is a SurfaceView below the launcher's window, so a see-through pixel in
it shows what is under the launcher. ADR 0058 therefore asked for a window whose posted pixels
are all opaque. The host answered that from the client's opaque region covering the whole
buffer, and a composed view of several surfaces was never opaque. Two common kinds of client
failed it on pong (Android 16, scale 2):

- **GTK3 (mousepad).** One surface, a 1118x630 buffer: the 519x275 window plus 20 px shadow
  margins at scale 2, `set_window_geometry(20,20,519,275)`. Tiled, its opaque region is the
  geometry exactly; untiled, the geometry with the top corners rounded. Only the geometry is
  shown, but the host asked whether the region covered the whole buffer, shadows included:
  "not promoted: opaque". A lent buffer was shown only whole, so a shadowed one was copied too.
- **Firefox 162 (Adreno driver).** A shm root surface (frame and shadows, opaque region the
  geometry minus 8 px rounded corners) and a desynchronised subsurface at the geometry's origin
  holding WebRender's lent buffers (1038x550, `wp_viewport` destination 519x275, that is scale 2
  with no real scaling), plus a 2x2 lent subsurface parked at (-200,-200). A "view of 2
  surfaces": always composed, always copied, never opaque.

Both stayed on a TextureView, so the launcher uploaded each frame again (ADR 0058's cost) and a
lent frame was still read and copied.

## Decision

- **Opacity is asked of what is shown.** The host reads the committed opaque regions of the
  surfaces over the rectangle the view shows (the window geometry, as `shown_rect` and
  `window_content` decide; shadows are cropped away), not the whole buffer, for a lone surface and
  for a composed tree alike (`opaque::clear_corner`). A pixel is opaque where a surface's region
  says so (later rectangles over earlier ones), or anywhere a surface has an alpha-free format; a
  pixel any surface makes opaque stays opaque under the ones over it. A tree's composed frame is
  opaque by the union over all its surfaces.
- **Corners may be clear.** Pixels that no region covers may lie only inside the four corner
  squares of side `c`: `c` is the smallest side for which they do (0 when none), and none is
  allowed when `c` would pass half the window's shorter side, or the regions pass 48 rectangles.
  The host tells the launcher `c` in the launcher view's pixels (rounded up from logical units
  times the window's scale) with the new `onWindowClearCorner`, before `onWindowOpaque`;
  "opaque" now means opaque but for those corners. The layer's own transparency flag stays
  translucent while `c` is not 0.
- **The launcher accepts clear corners only under the corner mask.** `LinuxLayerPolicy` holds the
  window opaque when `c` is 0, or when the corner mask is ready, the window's rect reaches all four
  corners of what paints the mask (the tile's frame, or the page, within 1 px), and the mask's
  radius in px is at least `c`. A larger radius cuts away more of a corner, and the square an
  arc of radius `c` leaves is inside what an arc of radius `R >= c` cuts, so the client's clear
  pixels lie under the mask. A client that steps its corner (a staircase of rectangles, not an
  arc) may leave a pixel or two beside the arc; the mask paints the wall there only if its radius
  is a little larger. Otherwise the window stays on its view (`not promoted: clearCorners`).
- **A lent buffer is shown with a crop.** The layer's source rectangle is the shown part of the
  buffer (`ASurfaceTransaction_setGeometry` source, now `crop`, was always the whole buffer), so
  a lent buffer with shadow margins, or a lent buffer of a tree that is bigger than the canvas,
  is shown without a copy; the display scales it as it did a whole buffer. A crop that was cut
  to the post limit is still read and copied.
- **A tree with one covering lent surface is shown as that surface.** When the topmost
  non-overlay surface that reaches the canvas is a lent buffer at the canvas's own density
  (one buffer pixel to one canvas pixel, no viewport source crop), covers the canvas, and its own
  region leaves only corners clear, no larger than the whole tree's (so a window promoted on the
  tree's corner never shows more clear on its layer), and no popup or other overlay reaches the canvas, the host
  shows that buffer with its crop, counts `posts_lent`, and does not compose. Surfaces wholly
  outside the canvas (Firefox's parked 2x2) are ignored. Anything else is composed as before, but
  the composed frame is now reported opaque by the union rule, so a copied GTK or Firefox frame
  still stands on a layer and the launcher stops uploading it. A surface whose viewport really
  rescales is never shown as it is (composing resamples it); a lone surface's viewport scaling is
  read as before, since a copy shows the buffer's pixels unscaled either way.
- **Frame callbacks and releases are unchanged.** A part shown directly is held like a root lent
  buffer (`holds_lent`: released to the client once the display lets go); the hidden surfaces keep
  getting their frame callbacks and releases from the tick as before.
- **Interface.** `ILinuxWindows` 19: `onWindowClearCorner(id, px)`.

## Consequences

- Mousepad, gtk3-demo and other GTK windows, and Firefox, can stand on their own layers; Firefox's
  WebRender frames are shown with no copy where the surface covers the window.
- A window with rounded client corners stays on its view where nothing paints its corners
  (full screen, a window short of the page's or frame's corners, a tile under a tab bar), as a
  window with square corners was never held back there.
- A popup (a menu, a tooltip) over a Firefox window makes the tree compose again while it shows:
  one copy per frame, and the layer shows the composed frame.
- Damage is not tracked for a surface shown directly from a tree: the display is told the whole
  crop changed each frame.
