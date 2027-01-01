# Linux windows baseline, 2026-11-30

The first measured baseline of Linux GUI windows on the Wayland Display, taken before any
optimisation. Raw tables: the data file (`linux-window-baseline-2026-11-30-data.md`). Options and
sources: presentation research (`linux-window-presentation-2026-11-30.md`).

## How it was measured

`scripts/perf-linux-windows.sh` on pong (Nothing Phone (2), Android 16, Adreno 730, display
reporting 120 Hz), staging build of `2dbfa1b3d` (trace points only), plugged in, battery saver
off, thermal status 0. Sixteen phases, two rounds, 20 s each, each phase from a cold compositor.
Clients get the environment the app gives a drawer-opened Linux app. Staging is debuggable, so the
launcher's Java costs are inflated; ratios hold. Two rounds agree closely (ranges are in the data
file), but there was no separate noise-floor run: treat a difference under about 10% as noise.

The touch-input phase was not run (its swipe coordinates are placeholders), so there is no
input-latency number yet.

## What a moving window costs

CPU in milliseconds per second of trace (1000 = one core).

| Phase | Client | Xwayland | Compositor | Launcher main + render | SurfaceFlinger | Total cores |
|---|---|---|---|---|---|---|
| Nothing open | - | - | - | 10 | 114 | 0.12 |
| GTK 3 app with a spinner, X11 | 140 | 45 | 302 | 378 | 480 | 1.35 |
| glmark2, native, 800x600 | 343 | - | 335 | 500 | 589 | 1.77 |
| glmark2, native, full screen | 183 | - | 761 | 444 | 637 | 2.03 |
| GTK terminal scrolling, X11 | 1088 | 220 | 99 | 176 | 367 | 1.95 |
| GTK terminal scrolling, native | 1107 | - | 148 | 192 | 385 | 1.90 |
| Firefox animated page, X11 | 2422 | 243 | 250 | 379 | 524 | 3.82 |
| Firefox animated page, native | 1939 | - | 651 | 362 | 472 | 3.42 |
| Launcher terminal + glmark2 | 278 | - | 222 | 863 | 510 | 1.87 |
| Four windows | 3562 | 265 | 469 | 464 | 369 | 5.13 |
| glmark2, X11, software GL | 954 | 53 | 83 | 246 | 383 | 1.72 |

## Findings

1. **Android's side of a frame costs more than our copy.** For every animating window,
   SurfaceFlinger plus the launcher's main and render threads take 0.6 to 1.1 cores, against 0.1
   to 0.76 for the compositor thread. The window is a `TextureView`, so each frame is drawn again
   by the launcher's own renderer and the launcher's whole window is recomposited.
2. **Frames are lost between the compositor and the screen.** The display reports 120 Hz; the
   compositor's tick posts at most 84 to 87 frames a second (an 11.2 ms period); the `TextureView`
   picks up 67 to 77 of them. A GTK app posting 60 a second shows 47. One frame in five that we
   copy is never seen.
3. **A terminal beside a GUI window halves the GUI window.** In the mixed phase the launcher's main
   thread runs at 636 ms/s, 60% of its frames miss their deadline, and the GL window shows 43 of
   its 84 posts. The `TextureView` rides the launcher's UI thread, so terminal rendering stalls it.
4. **A spinner costs 1.2 cores.** `gtk3-widget-factory` only animates a spinner and a progress bar,
   yet every frame copies the whole window (3.05 ms per post) and recomposites the launcher. The
   compositor tracks no damage at all.
5. **Hashing GPU buffers costs as much as copying them.** `Wl.tick` exceeds lock + copy + post by
   1.5 ms a frame at 800x600 and 3.7 ms at full screen for dmabuf clients, and by nothing for shm
   clients. That is the content hash behind the settle re-read (no fence on this driver). Torn
   bands and flicker were also seen by eye on the native glmark2 window, so the re-read does not
   fully hide half-drawn frames either.
6. **The tick runs late when clients are busy.** Tick lateness p95 is 0.2 ms with a light client
   but 19 to 27 ms under the GTK terminal and 12 ms under software GL: the compositor thread waits
   for a core. Post-interval p95 there is 59 to 66 ms.
7. **Xwayland's hop costs about a quarter of a core** (220 to 265 ms/s under the terminal and
   Firefox). The native route is not cheaper in total, because native clients draw at the device
   scale and X11 clients at scale 1: the native buffers are larger (copy 2.68 ms against 1.33 ms
   for the terminal, 7.79 ms against 1.56 ms for Firefox).
8. **Things that do not work at all.**
   - An X11 GL client on the GPU profile exits at once: `vulkan: No DRI3 support detected`,
     `zink: could not create swapchain`. It works on software GL at 23 fps.
   - Chromium forced to Wayland loses its connection to the compositor within a second, in both
     rounds. Chromium opened from the drawer runs through Xwayland (its windows are X clients).
   - Chromium through Xwayland with a fresh profile burned 1.66 cores and never posted a frame.
   - The Xfce session phase opened no window through `launcherctl linux-app open session:xfce`;
     whether that is the runner or the product is not yet known.
9. **Not a finding:** glmark2 draws 250 frames a second and 65% are never posted. It runs with
   swap interval 0; Firefox and GTK commit only what is posted.

## Not measured

Input latency; desktop sessions; Qt apps; proot-distro containers; devices other than pong; the
X11 Display route. Memory moved by less than the spread between rounds (compositor 24 to 36 MB).
