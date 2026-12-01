# Linux windows: what was tried after the baseline, 2026-12-01

Follows [the baseline](linux-window-baseline-2026-11-30.md). Every number is from pong (Nothing
Phone (2), Android 16, staging builds, plugged in, battery saver off), two rounds of 20 s per
phase unless a row says otherwise, measured with `scripts/perf-linux-windows.sh`. A difference
under about 10% is noise. Raw data: `~/.cache/claude-work/lw-perf/` on the build machine.

Pong runs the Terl desktop (`terl.desktop = true`), so every Linux window measured here and in
the baseline was a tile.

During these runs the display ran at 90 Hz for these windows (measured vsync period 11.1 ms), so
90 frames a second is the ceiling, not 120.

## Results

| Change | Verdict | What it did |
|---|---|---|
| Tick from vsync, timer as backstop (`9195440d4`, fix `7c5070239`) | Keep | Frames on screen with the `TextureView` unchanged: GL window 67 to 85 of 85 posted, GTK app 46 to 59 of 60, Firefox through Xwayland 68 to 76 of 88. Total CPU up about 0.1 core (the launcher draws the frames it used to drop). The first version halved full-screen windows (it asked for the next vsync when a tick ended); asking when a tick starts fixed it (full-screen GL 48 back to 78 shown). No fallback tick was ever needed. |
| `MESA_VK_WSI_DEBUG=sw` for turnip-zink clients (`b90857379`, branch `perf/lw-wsi-sw`) | Developer's decision; recommended | X11 GL programs on the GPU profile run (87 posts a second; they exited at once before), Chromium through Xwayland paints (52 posts a second; never before). Native GL clients send shm, not dmabuf: the compositor thread drops 335 to 226 ms/s (800x600) and 761 to 536 ms/s (full screen) because the content hash is not needed, and a frame arrives complete. Price: a full-screen native GL client's own rate, 169 to 92 frames a second, and its CPU 183 to 307 ms/s. Reverses the dmabuf choice recorded in `project-docs/active/linux-windows-wayland-2026-11-24.md`. |
| A Linux window on a `SurfaceView` (spike `87875d017`) | Proves the direction; not shippable | Every posted frame reaches the screen (GL window 67 to 86; GL window beside a scrolling launcher terminal 43-51 to 88); launcher main + render threads 380-510 to 13-15 ms/s; about a quarter of a core less per animating window. Breaks corners, Overview cards, the departure picture, transforms during swipes, glass. |
| Promote a settled window to its own layer (`cd7b43741` to `cd00ba5d1`, behind the debug switch `debug_linux_window_surface_view`) | Works for windows that clear the tile's corners; the rest is the developer's decision | Design in [the surface-layer note](linux-window-surface-layer-2026-12-01.md). On pong (Terl desktop on, so every window is a tile) an 800x600 X11 GL window is promoted about 0.6 s after it settles, is demoted when it moves and promoted again at rest. Promoted: 88 of 87 posted frames on screen against 66 unpromoted; beside a scrolling launcher terminal 88 against 34-38; launcher main thread 167 to 13 ms/s. A screenshot of the promoted tile shows the glass around the window intact. Windows that fill their tile (the GTK app, Firefox, the GTK terminal) are not promoted: the log says `corners: the frame draws over them`, and the tile's backdrop on pong is glass, which the corner mask cannot repaint. |
| Compositor thread at display priority (`83049c79a`) | No gain | Every phase within noise. Kept only because the vsync thread reuses the constant; safe to remove with a one-line change there. |
| Damage-limited copies | Dropped before building | AOSP `Surface::lock` copies the whole previous frame back whatever rect is passed (its dirty-region bookkeeping never shrinks), so the copy only moves from our code into Android's. A real saving needs buffers the compositor owns. |
| Ask Android for the window's frame rate (`383749bee`) | No measurable effect | The display stayed at 90 Hz with and without it. Not proposed for merging. |
| Faster pixel conversion | Not tried | The copy is at most a tenth of a core against one to two for Android's side. |

## What the baseline got wrong

- "The tick runs late when clients are busy" was the metric, not the compositor: lateness was
  measured against a deadline armed for the previous frame, which is stale when a client commits
  irregularly. Against real vsync the tick starts 1.5 to 2.5 ms after it, in every phase.
- "The display reports 120 Hz": the mode list does, but vsync for these windows was 90 Hz.

## Other things seen

- **Desktop sessions** work and cost what an X11 window costs: the session draws through its own
  full-screen Xwayland (0.38 to 0.46 of a core while something animates). One round each inside
  Xfce: glmark2 83 of 87 frames shown at 1.82 cores; a scrolling GTK terminal 47 of 47 at 1.27.
  An idle desktop posts nothing.
- The compositor logs `frame 1080x2412 is over the limit 1208x2274; showing its top-left part`
  for the Xfce session, and the same for a native GTK window (2868x1620): the right edge is cut
  off on screen. Not a speed problem; not chased.
- **Chromium forced to Wayland** still loses its connection within a second. The compositor now
  logs protocol errors when it drops a client (`fix(wayland): log why the compositor dropped a
  client`) and logged none, so the cause is not a protocol error it raised. Open.
- **Tearing** on a fast native GL client was seen by eye. The settle re-read fired 3 to 4 times in
  20 s on such a client, so it rarely catches a half-drawn frame. With shm presentation a frame is
  complete on arrival; that the tearing is gone has not been checked on screen.

## Open

- Promotion at rest for a window that fills a rounded tile over glass. Choices: the hidden
  corner-radius call that targetSdk 28 permits; promoting with the layer inset to the corner-free
  rectangle; a mask that samples the same blurred backdrop the tile draws; or leaving such windows
  on the `TextureView`, which the vsync tick already brought to 76-85 of 88 frames.
- A Terl Float over a promoted tile is not excluded from promotion (it draws over the hole).
- Promotion was only driven by the runner: swipes, Overview, the keyboard and tile moves by hand
  have not been looked at on screen with the switch on.
- Input latency is still unmeasured (the swipe coordinates in the scenario are placeholders).
- Nothing was measured on another device, on a release build, with Qt apps or in a container.
