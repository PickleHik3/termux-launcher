---
status: accepted (the developer, 2026-12-17)
date: 2026-12-17
---

# 0058. A Linux window at rest stands on its own layer

Replaces the debug-only "promote
at rest" of 2026-12-01 (`docs/research/linux-window-surface-layer-2026-12-01.md`, option B) with
that note's option D.

## Context

Every Linux window was a `TextureView`. The compositor (`:linuxwindows`) copied each whole client
frame into it, and each new buffer made the launcher redraw and upload the window again: three
full-window uploads per frame for a tiled pane, one for a plain window. On pong, es2gears tiled
cost 76% janky launcher frames and 7 ms of RenderThread per frame; on a layer of its own the
launcher drew 7 frames in 4 s instead of 238
(`~/reports/traces/2026-12-16-linux-window-trace.md`). Pacing the host would not help: the
uploads follow the buffers.

## Decision

- **At rest, a layer.** A Linux window that may (`LinuxLayerPolicy.firstNo`: shown whole, opaque,
  alone, untransformed, its corners clear or paintable, nothing moving) and has rested and posted
  for the dwell moves to an **own layer**: a `SurfaceView` below its `TextureView`, under whose
  surface the host makes an `ASurfaceControl` child of its own (`createFromWindow`, from the other
  process) and presents from `AHardwareBuffer`s it owns, copying only the damaged rect
  (`wayland-host/src/android/own_layer.rs`, `frame_pool.rs`). The launcher draws nothing per frame.
- **In motion, the view.** Anything that moves or composes the window (a swipe, Overview, a drag,
  a resize, the keyboard, a window over it, edit mode's miniature) sends its frames back to the
  `TextureView` first (`useView`), which shows the live window through the motion; the layer keeps
  its last frame until the view has a fresh one, then goes. Backstops: 300 ms for a layer's first
  frame (else the window stays on its view), 160 ms for the view's.
- **Every eligible window, within a budget.** `LinuxLayerPolicy.chooseSet` keeps promoted windows
  first (no flapping), then the focused one, then the most recently posting, within
  `LinuxLayerBudget` (RAM ÷ 64, 32 to 128 MiB; a layer holds four buffers of the window's size,
  as the host tells through `onLayerBytes`). A trim drops every layer.
- **Desktops and full screen too** (2026-12-23). The first version left a desktop's window out, for no
  recorded reason; its picture is scaled by the layer as the view scales it. Full screen's handle
  is a plain pill over a Linux window: as glass it recorded the window beneath it, which kept every
  full-screen window on its view.
- **Corners.** A tile's frame paints the wall into its corner arcs over the layer, drawn last,
  and clips everything else it draws (its ground, content, tab bar, rim) to its rounded rect
  itself, as the outline did. The mask is cut to the corners at promotion: new corners (a Look or
  corner setting) end the window's rest like a move, and it promotes again with a mask for them. A window in a Float stays on its view
  while its rect meets a rounded corner: the Float clips everything to its own outline, so arcs
  cannot be painted from inside it.
- **Pictures.** A picture of a window on its layer would be the frame from before the move:
  `LinuxWindowTexture.pictureIsCurrent()` brings it back to its view and the picture is taken
  after (pane pictures retry; the departure picture shows none).
- **Interface.** `ILinuxWindows` 17: `setLayer(id, Surface, token)` (null lets it go),
  `useView(id)`, and the callbacks `onLayerBytes` and `onLayerLost` (the host could not make or
  keep the layer: the window stays on its view while it lives).
- **Android 12 and up** (`LinuxLayerPolicy.MIN_SDK`), where a SurfaceView's position follows its
  view in the same frame. Below, every window stays on its view.
- **No setting.** A debuggable build keeps every window on its view with the preference
  `debug_linux_window_view_only` (diagnosis only). Failure is handled where it happens: the host
  falls back to the view by itself.

## Consequences

- At rest an animating Linux app costs the launcher nothing per frame; the host copies only what
  changed, into buffers it reuses.
- Each promoted window holds up to four buffers of its size in `:linuxwindows`, counted against
  the budget.
- Terminal panes draw as before; the frame's clip over its children runs only while a mask stands.
