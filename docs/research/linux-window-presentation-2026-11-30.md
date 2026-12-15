# Cheaper, smoother Linux windows: presentation, surface, pacing, Xwayland

Research note, 2026-11-30, on `v2-redesign` at `e1e7069c4`. Read-only; nothing built, no device
touched. "Here" means this repository. Claims about other projects cite their source at a pinned
commit or official docs (links at the end). **[inference]** = reasoned from source, not measured.
**[unverified]** = no primary source found. **[secondary]** = blog or forum.

Already known and not repeated: the copy path's cost (1.7 ms copy + 2.9 ms post at full screen;
30-57 % of a core), route 1 (bundled Turnip blit, 118 fps / 26 % of a core), route 2 (AHB handed to
clients, chosen as the zero-copy route), the patched `libEGL_mesa.so`, no dmabuf import on the
stock Adreno 730 driver as probed, no KGSL fence (`paced.rs` settle window).

## What the code does today (the facts the options rest on)

- `ANativeWindow_lock(..., dirty = NULL)` every post (`wayland-host/src/android/window.rs:130`):
  the whole buffer is relocked and recopied, even for a blinking cursor. The host keeps no
  per-buffer damage.
- The tick period is read once, from `Display.getRefreshRate()`, when the host starts
  (`WaylandAppRunner.java:1024-1030`), and the tick is a calloop timer, not vsync
  (`host.rs:1480-1499`, `paced.rs:18-29`). Nothing follows a later 60/90/120 Hz switch.
- Every frame posted into a `TextureView` also makes the launcher's RenderThread redraw its window
  and SurfaceFlinger recomposite it: that cost is in the launcher process and is not in the
  measured 30-57 % **[inference from the architecture page: "every visible pixel is composited
  twice"]**.
- Termux's `xwayland` is built `-Dglamor=false` (termux-packages `x11-packages/xwayland/build.sh`).
- The launcher sets `GDK_BACKEND=wayland,x11` and `QT_QPA_PLATFORM=wayland;xcb` but not
  `XDG_SESSION_TYPE` (`LinuxWindowsEnv.java:37-43, 171-172`).

## 1. Presenting a client buffer

**1a. Damage-limited copies into the same `ANativeWindow`.** `Surface::lock` takes a dirty rect,
keeps a dirty region per BufferQueue slot, and before handing you the back buffer copies back from
the last posted buffer only the area that is stale in this slot and not in your new rect
(`Surface.cpp:2646-2697`); the gralloc lock is then asked only for `newDirtyRegion.bounds()`.
So with damage, a frame costs: your damage + the damage of the last one or two frames (the slots
rotate), not the full 10 MB. Clients already send damage: Xwayland posts up to 256 rects per commit,
else their bounding box (`xwayland-window.c:2052-2072`), GTK and Qt send `damage_buffer`.
Sommelier does exactly this for ChromeOS's shm path: one intermediate buffer queue per surface, each
buffer carrying its own accumulated damage, only damaged rects copied (`sommelier/README.md`
"Damage Tracking"; `sommelier-compositor.cc:543-600, 681-716`).
- Replaces: the full-frame copy. API 26 (`ANativeWindow_lock`), every vendor, unprivileged.
- Gain: none published for Android. For typing, scrolling a short list or a clock, copy work drops
  from 1.7 ms to near zero **[inference]**; the post cost (lock/queue/unlock, 2.9 ms) only falls if
  gralloc limits its cache maintenance to the locked rect, which is vendor code **[unverified]**.
- Could stop it: a size or format change disables copy-back (`Surface.cpp:2656-2676`); popups and
  subsurfaces composed by `post_with` must add their own rects; dmabuf clients (GPU) usually
  damage the whole buffer anyway.

**1b. Own the buffers: AHardwareBuffers written by the CPU, sampled by the GPU.** This is
termux-x11's design: the X root pixmap is an `AHardwareBuffer` allocated with
`CPU_READ_OFTEN | CPU_WRITE_OFTEN | GPU_SAMPLED_IMAGE | GPU_FRAMEBUFFER` (`buffer.c:191, 244`), drawn
into by the X server, and sampled through `eglGetNativeClientBufferANDROID` + EGLImage
(`buffer.c:432-441`) into a SurfaceView with `eglSwapBuffers` (`renderer.cpp:1010-1045`). A start-up
probe writes a pixel by CPU and reads it back by GPU, because "some devices sample an
AHardwareBuffer written by the CPU with a different layout"; on a mismatch it falls back to
`glTexSubImage2D` of only the damaged rows (`renderer.cpp:403-460, 1024, 1059-1075`). Winlator does
the same per X window (`GPUImage`, `gpu_image.c:21-86`, fork source). For wl_shm one copy remains
(the client owns the memfd), but owning the buffers removes the BufferQueue dequeue/queue and lets
copy-back be the host's own rule. The spike already showed the view side here: a `HardwareBuffer`
drawn through `Bitmap.wrapHardwareBuffer` (API 29) in a plain view, alpha intact.
- API 26 (AHB, EGLImage), 29 for `wrapHardwareBuffer`; all vendors per termux-x11's install base,
  with the layout probe; unprivileged.
- Could stop it: a bitmap has no release signal, so the host needs its own double buffering and a
  guess at when HWUI stopped sampling **[inference]**; per-vendor layout quirks.

**1c. `ASurfaceControl` + `ASurfaceTransaction_setBuffer`.** Presents an AHB as its own SurfaceFlinger
layer: no BufferQueue, no app-side GPU composite, possible HWC overlay. API 29
(`surface_control.h`: `createFromWindow`, `setBuffer`, `setDamageRegion`, `setOnComplete`,
`setDesiredPresentTime`), 31 for `setCrop`/`setPosition`, 33 for `setFrameTimeline`, 34 for
`ASurfaceControl_fromJava`, 36 for `setBufferWithRelease`. The buffer "must be allocated with
`AHARDWAREBUFFER_USAGE_GPU_SAMPLED_IMAGE`". The parent must be a layer: a SurfaceView's surface, or
(API 33) the window's root via `AttachedSurfaceControl.buildReparentTransaction`; a TextureView's
Surface is not one. Who ships it: phiresky/android-wayland-apps (smithay, one Activity per toplevel;
`GPU_RENDERING.md:107-203`), DroidDeck's Wayland compositor (`sc_layer.c`, full-screen game layer
only), Xtr126/wlroots-android-bridge (labwc, minigbm gralloc buffers), termux-x11 for its cursor
only (`renderer.cpp:365-381`).
- Measured: phiresky, vkcube 304x286 on Adreno 830: dmabuf import + one GPU blit to an AHB + setBuffer
  280 µs/frame; zero-copy (client renders into a compositor AHB through a Mesa WSI patch) 140 µs,
  judged "<1 % of a 16 ms frame budget... marginal gain, high maintenance cost" (2,500 lines, blocked
  by BGRA vs RGBA). DroidDeck, against that: a ~20 % FPS gap Wayland vs X11 on Adreno 750 for
  full-screen Vulkan/D3D12 (596 vs 752, 336 vs 430), blamed on the per-frame blit plus linear
  swapchains (`ZERO_COPY_SPIKE.md:5-12, 128-140`). Both are GPU-client numbers; none for wl_shm.
- Could stop it here: the window contract. A SurfaceView child is either below the window (hole
  punch: transparent pixels show what is under the window, not the pane's glass) or above it (then
  no launcher view can draw over it). Rounded corners on a SurfaceView are `@hide`
  (`SurfaceView.setCornerRadius`, `SurfaceView.java:752-768`); the `clip_surfaceviews` flag clips to a
  rectangle only. Arbitrary alpha only from API 34. The DPU has 4-8 usable pipes, so many small
  layers overflow into GPU composition (DroidDeck §4). The copy path could bake corners into the
  pixels it writes **[inference]**.

**1d. Import a client dmabuf into the stock driver.** Option (b) of DroidDeck, a raw dmabuf turned
into an AHB, is closed: no public API, and `AHardwareBuffer_createFromHandle` needs a vendor
`private_handle_t` (`ZERO_COPY_SPIKE.md:97-106`). But phiresky reports the opposite of the spike's
finding for Vulkan: the **proprietary Adreno 830 Vulkan driver imports Turnip's KGSL dmabufs with
`VK_EXTERNAL_MEMORY_HANDLE_TYPE_DMA_BUF_BIT_EXT` even though the extension is not advertised**
(`DESIGN.md:87-93`, `dmabuf_import.rs:67-109`), and that Mali advertises it properly (Pixel 7 Pro).
Optimal-tiling import reads LINEAR as UBWC (stripes), so they copy to a LINEAR staging image first.
GLES `GL_EXT_memory_object_fd` is "broken on Qualcomm", and mixing GLES uploads with Vulkan in one
process corrupted frames (`GPU_RENDERING.md:205-227`). Whether pong's 730 driver behaves like the 830
is **[unverified]**; the spike note does not say whether it tried the unadvertised bit.

**1e. Smaller items.** Conversion: ABGR is already a `memcpy` and 1.7 ms for 10.4 MB is about
6 GB/s, near copy bandwidth, so NEON buys little **[inference]**. Gralloc usage: `Surface::lock`
always asks `SW_READ_OFTEN | SW_WRITE_OFTEN` (`Surface.cpp:2635, 2696`), so the lock path cannot pick
a write-only or uncached mapping; owning AHBs (1b) can (`CPU_WRITE_OFTEN` without READ, or
`_RARELY`); whether QTI gralloc then skips cache cleaning is **[unverified]**. Fences: Mesa's WSI
attaches its present semaphore to the dmabuf with `DMA_BUF_IOCTL_IMPORT_SYNC_FILE`
(`wsi_common_drm.c:70-76, 207`) and a host can `EXPORT_SYNC_FILE` it; DroidDeck probes this and
treats it as the zero-copy acquire fence (`sc_layer.c:670-684`). Those ioctls are Linux 6.0; pong's
kernel version is **[unverified]**. Where present they would replace the 60 ms settle re-read.

## 2. The Android surface type

| | TextureView (today) | SurfaceView | SurfaceControl child |
|---|---|---|---|
| Composition | app GPU composites it, then SF composites the app ("composited twice") | own SF layer, overlay-eligible | own SF layer, overlay-eligible |
| View clip, outline, alpha, motion | all, as any view | rect clip; alpha from API 34; rounded corners `@hide` | crop/position by transaction (crop API 31) |
| Views above it | yes | only if the surface is below the window (hole punch) | z by transaction; launcher views in the window cannot interleave |
| Latency | +1 app frame to latch **[inference]** | direct | direct |
| Moves in sync with views | yes | since API 24 (doc) and BLAST sync since 12 | the caller's job |
| Frame-rate vote | the launcher window's | `ANativeWindow_setFrameRate` (API 30) on its surface | `ASurfaceTransaction_setFrameRate` (30) |

Sources: source.android.com "TextureView" (recommends SurfaceView from API 24; TextureView has "better
alpha and rotation handling"); SurfaceView reference (synchronous position from N, arbitrary alpha from
UPSIDE_DOWN_CAKE); AOSP `SurfaceView.java` (`syncNextTransaction` on relayout, `setCornerRadius`
@hide, `Flags.clipSurfaceviews`). `SurfaceControlViewHost` embeds another process's views and does not
help here. AVF's own Linux terminal shows its VM display in a `SurfaceView`
(`DisplayProvider.kt:37-52`). For this launcher, TextureView is what makes glass-through
transparency, outline clipping and wall motion work (`linux-windows-wayland-2026-11-24.md`
"Windows"); a SurfaceControl layer is worth it only where those do not apply: the one window that
fills the screen with nothing drawn over it, the policy DroidDeck uses.

## 3. Frame pacing

- **Today:** a free-running timer at a period read once. It is not phase-locked to vsync, so a
  post can land just after the launcher's frame started and wait a whole extra frame, and the
  beat between timer and vsync shows as an occasional doubled or skipped frame **[inference]**. After
  Android switches 120 to 60 Hz (or the reverse) the tick is wrong until the host restarts.
- **AChoreographer.** `AChoreographer_getInstance` needs an ALooper thread (API 24);
  `postFrameCallback64` API 29; `postVsyncCallback` with frame timelines (deadline, expected present)
  API 33; `registerRefreshRateCallback` API 30, consistent with DisplayManager from 31
  (choreographer reference). termux-x11's X server, a process with no window, drives its redraw
  from `AChoreographer_postFrameCallback` (`InitOutput.c:789-795`), so it works outside an
  activity. The host's calloop thread would need a looper bridge (an ALooper on its own thread
  writing to an eventfd calloop watches) **[inference]**.
- **Desired present time and timelines** (`setDesiredPresentTime` API 29, `setFrameTimeline` API 33)
  apply only to SurfaceControl presentation, not to a TextureView's queue. DroidDeck sets a desired
  present time half a period early (`sc_layer.c:267-286`) and plans `getLatchTime` for real
  presentation feedback.
- **Others.** Weston repaints a `repaint-window` (default 7 ms) before vblank (`weston.ini.man`);
  sway's `max_render_time` does the same per output and needs presentation timestamps
  (`sway-output.5.scd`); gamescope's vblank manager wakes draw-time + red-zone before the predicted
  vblank (`vblankmanager.cpp:1, 110-124`); Waydroid phase-locks Android's fake vsync to the host
  compositor's `wp_presentation` feedback (`hwcomposer.cpp:221-299`); sommelier applies no back
  pressure and relies on clients' frame callbacks (README "Back Pressure"). Common idea: commit at a
  known offset before the deadline, from a clock tied to the real vblank.
- **90 vs 120 Hz.** `ANativeWindow_setFrameRate` (API 30) is a vote ("the system may choose a rate
  other than what the app requested"); a TextureView's producer is not a SF layer, so a vote on it
  most likely does nothing **[inference]**; the launcher window's own vote governs.

## 4. Xwayland's own hop

- **Without glamor** (Termux's build): window-sized pixmaps are memfd `wl_shm` buffers, others plain
  fb pixmaps (`xwayland-shm.c:256-260`); rendering is pixman on the CPU. Each toplevel rotates
  buffers and copies its accumulated damage into the next one before attaching it
  (`xwayland-window-buffers.c:396-426`), then sends the damage rects. Our host then copies the whole
  window again, which is why X11 apps gain most from 1a **[inference]**.
- **Present:** without a flip, Present completes by copy on a 17 ms timer ("~60fps"), with a 1 s
  timer only while waiting on a frame callback (`xwayland-present.c:52-58, 184-195`), so X11
  Present clients pace at 60 on a 120 Hz phone **[inference]**.
- **No DRI3:** Xwayland registers DRI3 only from the glamor-GBM path (`xwayland-glamor-gbm.c:1763`).
  Mesa's X11 Vulkan WSI reports no presentation support for a hardware device without DRI3
  (`wsi_common_x11.c:442-451, 676-679`). So Turnip/Zink X11 apps under Wayland Display either fail
  or fall back to software **[inference; to check]**, while under X11 Display termux-x11 offers DRI3
  that takes linear fds or AHBs over a socket (`InitOutput.c:1108-1150`; the sender is the Vulkan
  wrapper's X11 WSI, `wsi_common_x11.c:1930-1932` in leegao/bionic-vulkan-wrapper). That is a
  regression for GPU X11 apps.
- **Glamor here** needs Xwayland rebuilt with glamor, a GBM device on a DRM render node, and
  `linux-dmabuf` feedback naming it; KGSL has no render node, so it would take a GBM shim like
  phiresky's `minigbm`/`gbm_proxy` **[not worth it]**.
- **Options:** `-glamor off` equals `-shm` (no change here); `-hidpi`, `-decorate`, `-geometry` are
  rootful-only; `-force-xrandr-emulation` only adds modes when there is no viewporter (we have one);
  `-noTouchPointerEmulation` is input (`Xwayland.man`). None changes cost.
- **Toolkits.** Firefox picks Wayland when `GDK_BACKEND` starts with `wayland`
  (`nsAppRunner.cpp:455-484`), so ours is native. **Chromium and Electron do not:** with both
  `WAYLAND_DISPLAY` and `DISPLAY` set, the tie goes to `XDG_SESSION_TYPE`, and unset means X11
  (`display_server_utils.cc:61-90`, main as of today); Chrome 140's `auto` hint is the same rule.
  So every Chromium/Electron app launched while Xwayland runs goes through it. GTK 4 refuses its GL
  renderer when `GL_RENDERER` is llvmpipe (`gskrenderer.c:601`), and `GSK_RENDERER=cairo` forces the
  CPU renderer; what GTK 3 costs on X11 vs Wayland was not measured anywhere I found **[unverified]**.

## 5. Comparable systems

- **termux-x11 (Lorie).** X server renders into a CPU-written AHB root; renderer samples it by
  EGLImage into a SurfaceView, damaged-row `glTexSubImage2D` fallback; DRI3 takes linear fds and AHBs
  from the Vulkan wrapper; redraw on AChoreographer. Measurements: only an FPS counter in the log
  (`InitOutput.c:602-606`).
- **Winlator** (fork source; upstream app source is no longer public). Java X server, each window a
  `GPUImage` AHB sampled by EGLImage in a GLSurfaceView; Vulkan wrapper sends AHBs over a socket. No
  published measurement found.
- **Android Linux Terminal (AVF).** crosvm's Android display backend locks a SurfaceView's
  `ANativeWindow` with no dirty rect, the guest scanout lands in it, `unlockAndPost`
  (`crosvm_android_display_client.cpp:140-185`). The same CPU path as ours, in a SurfaceView.
- **Waydroid** (reverse). Each Android layer becomes a wl_surface/subsurface with dmabuf or shm;
  vsync is synthesised and phase-locked to host `wp_presentation` feedback.
- **Crostini.** sommelier copies damaged shm rects into virtwl buffers (or virtwl-dmabuf, letting the
  host skip texture uploads and use overlays); exo composites in Chrome. No public numbers found.
- **Samsung Linux on DeX.** Discontinued in 2019 **[secondary]**; no source.
- **Lindroid.** A vendor composer service receives `HardwareBuffer`s and rebuilds them with
  `AHardwareBuffer_createFromHandle` (`ComposerImpl.cpp:180-219`): system privileges, custom ROM.
- **smithay/wlroots on Android.** localdesktop (one full-screen window, Xwayland); phiresky (above);
  Xtr126 (labwc, gralloc buffers, setBuffer per window; Intel only); DroidDeck (Vulkan swapchain blit,
  SurfaceControl layer for full-screen games).

## Ranked shortlist (worth a measurement)

1. **Damage-limited copy.** Pass the union of the toplevel's (and popups') buffer damage as the dirty
   rect to `ANativeWindow_lock`. Experiment: split the trace into `lock`, `copy`, `unlockAndPost`
   (only `Wl.copy` exists), then compare per-frame host time for xterm's cursor blink, gtk3-demo
   typing and a full-screen scroll, with and without. Kill if `lock`+`post` stay at 2.9 ms whatever the
   rect.
2. **Vsync-driven tick.** Choreographer frame callback on a looper thread in the host, plus the
   refresh-rate callback (API 30). Experiment: perfetto on pong with a 120 fps client (glmark2 or
   vkcube): count frames whose `Wl.post` misses the launcher's next RenderThread frame, timer vs
   Choreographer, and force 60 Hz (battery saver) mid-run.
3. **Chromium and Electron on Wayland.** Set `XDG_SESSION_TYPE=wayland` for Wayland Display launches
   (or `--ozone-platform=wayland`). Experiment: launch one Electron app with Xwayland running, check
   `WAYLAND_DEBUG` or its window class, and compare the host's and Xwayland's CPU over a 30 s scroll.
4. **Unadvertised dmabuf import on the stock driver.** Experiment: a probe in the host process:
   `vkGetMemoryFdPropertiesKHR` and `vkAllocateMemory` with `DMA_BUF_BIT_EXT` on a Turnip-made dmabuf,
   blit to a LINEAR image, read back. If it passes on the 730, GPU clients get a GPU blit into the
   TextureView's own Surface (a Vulkan swapchain on its `ANativeWindow`) with no bundled driver,
   which is route 1's 26 % without its 50 MB.
5. **GPU X11 apps under Xwayland.** Experiment: `glxinfo -B` and `vkcube` with `DISPLAY` from Wayland
   Display, then from X11 Display. If the first says llvmpipe or fails, route GPU X11 apps to X11
   Display or a native backend until Xwayland has DRI3.
6. **The launcher's cost of a TextureView frame, then a full-screen SurfaceControl lane.**
   Experiment: launcher RenderThread and SurfaceFlinger time per Linux frame (perfetto,
   `dumpsys SurfaceFlinger` composition type) with a full-screen window animating, pane glass on and
   off. Only if that is large: a SurfaceView above the window for the one full-screen Linux window,
   corners baked into the copy.

## Not worth pursuing now

- **NEON conversion:** the copy already runs near memory bandwidth; damage removes more.
- **Glamor in Xwayland:** needs a render node KGSL does not give; a GBM shim is a fork of two projects.
- **Xwayland command-line options:** none affects rendering cost.
- **Turning a client dmabuf into an AHardwareBuffer:** no public API; vendor handle ABI.
- **A SurfaceView or SurfaceControl per Linux window:** breaks glass-through, outline clipping and
  views above; overflows the DPU's planes with several windows.
- **Client-renders-into-compositor-AHB beyond route 2's plan:** phiresky measured 140 µs saved
  against a GPU blit; worth it only for full-screen GPU apps (DroidDeck's 20 %), after 4.
- **`setFrameTimeline` and desired present time:** API 33 and SurfaceControl-only; nothing for the
  TextureView path.

## Links

Repository (this tree): `wayland-host/src/android/window.rs`, `host.rs`, `wayland-host/src/paced.rs`,
`app/src/main/java/com/termux/app/wayland/WaylandAppRunner.java`, `LinuxWindowsEnv.java`,
`project-docs/active/linux-windows-wayland-2026-11-24.md`.

Android (AOSP main, 2026-11-30):
- Surface::lock / unlockAndPost: https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/libs/gui/Surface.cpp
- native_window.h: https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/libs/nativewindow/include/android/native_window.h
- surface_control.h: https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/include/android/surface_control.h
- surface_control_jni.h: https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/include/android/surface_control_jni.h
- SurfaceView.java: https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/SurfaceView.java
- TextureView architecture: https://source.android.com/docs/core/graphics/arch-tv
- SurfaceView reference: https://developer.android.com/reference/android/view/SurfaceView
- Choreographer NDK reference: https://developer.android.com/ndk/reference/group/choreographer
- hwui `clip_surfaceviews` change: https://gerrit.omnirom.org/plugins/gitiles/android_frameworks_base/+/1b152e712159c0b82831a7567ce2f3c49cdc11bf%5E%21
- AVF display client: https://android.googlesource.com/platform/packages/modules/Virtualization/+/HEAD/libs/android_display_backend/crosvm_android_display_client.cpp
- AVF DisplayProvider: https://android.googlesource.com/platform/packages/modules/Virtualization/+/HEAD/android/TerminalApp/java/com/android/virtualization/terminal/DisplayProvider.kt

termux-x11 @ 24ce2076:
- https://github.com/termux/termux-x11/blob/24ce2076fe68eff1599da286c5c162f7693c0501/lorie/src/main/cpp/lorie/buffer.c
- https://github.com/termux/termux-x11/blob/24ce2076fe68eff1599da286c5c162f7693c0501/lorie/src/main/cpp/lorie/renderer.cpp
- https://github.com/termux/termux-x11/blob/24ce2076fe68eff1599da286c5c162f7693c0501/lorie/src/main/cpp/lorie/InitOutput.c

Termux packages @ f6e373cd: https://github.com/termux/termux-packages/blob/f6e373cd3fb59e1f7fb6a5c17e8b0c6188f699c1/x11-packages/xwayland/build.sh

Vulkan wrapper X11 WSI @ 3abf4870: https://github.com/leegao/bionic-vulkan-wrapper/blob/3abf48704a4d9303967a0811c0dc8ff8567d613b/src/vulkan/wsi/wsi_common_x11.c

phiresky/android-wayland-apps @ 41dbb932:
- https://github.com/phiresky/android-wayland-apps/blob/41dbb9329292100f81229c228f741a45c1d49646/DESIGN.md
- https://github.com/phiresky/android-wayland-apps/blob/41dbb9329292100f81229c228f741a45c1d49646/GPU_RENDERING.md
- https://github.com/phiresky/android-wayland-apps/blob/41dbb9329292100f81229c228f741a45c1d49646/src/android/backend/vulkan_renderer/dmabuf_import.rs

DroidDeck @ 54ca5185:
- https://github.com/Droid-Deck/DroidDeck/blob/54ca5185535cb18bf8ceb3be463db7cd67c413e8/app/src/main/cpp/waylandcomp/ZERO_COPY_SPIKE.md
- https://github.com/Droid-Deck/DroidDeck/blob/54ca5185535cb18bf8ceb3be463db7cd67c413e8/app/src/main/cpp/waylandcomp/src/sc_layer.c

Other Android Linux display projects:
- Xtr126/wlroots-android-bridge: https://github.com/Xtr126/wlroots-android-bridge
- localdesktop: https://github.com/localdesktop/localdesktop
- Winlator fork (gpu_image.c) @ 49bfb90f: https://github.com/coffincolors/winlator/blob/49bfb90fce932107cf6a7c1af62f910e7a1a2bfd/app/src/main/cpp/winlator/gpu_image.c
- Waydroid hwcomposer @ a575cfcc: https://github.com/waydroid/android_hardware_waydroid/blob/a575cfcc12ab79a122844218f2c6df5bd208cca0/hwcomposer/hwcomposer.cpp
- Lindroid composer @ eadbb70f: https://github.com/Linux-on-droid/vendor_lindroid/blob/eadbb70f13209133d96a5355464388db8c6578de/app/app/src/main/cpp/ComposerImpl.cpp

Xwayland 24.1.15 (the version Termux ships), `hw/xwayland/`: https://xorg.freedesktop.org/releases/individual/xserver/xwayland-24.1.15.tar.xz
(`xwayland-present.c`, `xwayland-window.c`, `xwayland-window-buffers.c`, `xwayland-shm.c`,
`xwayland-glamor-gbm.c`, `man/Xwayland.man`)

Mesa main: https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/vulkan/wsi/wsi_common_x11.c ,
https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/vulkan/wsi/wsi_common_drm.c

ChromeOS sommelier: https://chromium.googlesource.com/chromiumos/platform2/+/HEAD/vm_tools/sommelier/README.md ,
https://chromium.googlesource.com/chromiumos/platform2/+/HEAD/vm_tools/sommelier/compositor/sommelier-compositor.cc

Schedulers: Weston https://gitlab.freedesktop.org/wayland/weston/-/blob/main/man/weston.ini.man ;
sway https://github.com/swaywm/sway/blob/master/sway/sway-output.5.scd ;
gamescope @ 7ed5e25f https://github.com/ValveSoftware/gamescope/blob/7ed5e25f565f49d8be35fbf3cf1747020ec17e97/src/vblankmanager.cpp

Toolkits: Chromium https://chromium.googlesource.com/chromium/src/+/main/ui/linux/display_server_utils.cc ;
Chrome 140 `auto` hint [secondary] https://www.omgubuntu.co.uk/2025/08/chrome-140-wayland-auto-detection-linux ;
Firefox https://github.com/mozilla-firefox/firefox/blob/main/toolkit/xre/nsAppRunner.cpp ;
GTK https://gitlab.gnome.org/GNOME/gtk/-/blob/main/gsk/gskrenderer.c , https://docs.gtk.org/gtk4/running.html
