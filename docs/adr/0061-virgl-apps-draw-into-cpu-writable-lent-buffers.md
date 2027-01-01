---
status: accepted (the developer, 2026-12-17)
date: 2026-12-17
---

# 0061. Virgl apps draw into CPU-writable lent buffers

Builds on ADR 0059 and 0060.

## Context

ADR 0060 left virgl copied: its OpenGL frames arrive as plain shared-memory buffers. Measured on
pong (Adreno 730, Android 16), `launcherctl x11 gpu --wayland-env virgl` (virpipe, DRI3 and
kopper off): `kind=shm` XR24 buffers; the window is promoted to its own layer but every frame is
still copied by the host: per frame `Wl.tick` 2.26 ms, `Wl.lock` 0.93, `Wl.post` 0.79, `Wl.copy`
0.32, about 28 % of a core at 89 fps for a 519x275 window. On Mali phones, **Phone's OpenGL,
compatible** (`virgl-angle`) is the first choice, and ADR 0060 gave them lending only through a
Vulkan wrapper that does not exist yet.

## Decision

- **Virgl draws into buffers the host lends.** The add-on's patched Mesa EGL Wayland software
  path (the one virgl uses to put its frame on the window) asks the host for a CPU-writable
  buffer, `tl_buffer_pool_v1` version 2 `allocate_cpu`, and writes the frame into it bracketed
  by `DMA_BUF_IOCTL_SYNC`. Everything after allocation is the lent path of ADR 0059.
- **The host.** `allocate_cpu` allocates the same public R8G8B8A8 hardware buffer under the
  same budget and refusals, with `CPU_WRITE_OFTEN` added and `GPU_COLOR_OUTPUT` left out
  (`lent::usage_for`); failure to allocate or export the dma-buf answers `failed` and the client
  keeps its own buffers.
- **The launcher.** `virgl` and `virgl-angle` get the add-on's library directory
  (`LD_LIBRARY_PATH`, never its Turnip) under Wayland windows when the add-on is current; X11
  paths are unchanged.
- **The benchmark proves each way.** `lent_pass` checks the Adreno driver and both virgl ways
  that ran in their windows, with the same verdict, and records one `battery` line per proven
  profile; the page reads it per profile. A Mali tester can therefore prove `virgl-angle`.

## What stays copied

virgl's own render server still reads each finished frame back and passes it to the app, in
memory, before the app writes it into the lent buffer. That copy is the app's, paid whether or
not the window is lent; only the host's copy goes.

## The Mali wrapper

The plan in ADR 0060 (a tlstore build of `vulkan-wrapper-android` importing lent buffers as
`AHardwareBuffer`s) is kept, but behind this: Mali's first choice is already virgl-angle.

## Consequences

Measured on pong (Adreno 730, 2026-12-17): tl-gl-check under virgl got `cpu` lent buffers, was
promoted, and the launcher's check read `posts=1083 lent=953 pattern=ok`; the host's work per frame
fell from 2.26 ms (copied) to 1.47 ms, most of it the display transaction. The first Mesa build
read each previous frame back from the lent buffer before overwriting it, which cost the app
more than the host saved (es2gears, % of a core: app 21.7 / host 25.2 lent, 13.4 / 29.5 copied);
the fixed build skips that read and swaps red and blue with NEON. Measured again (es2gears, % of
a core, two runs each): lent app 17.8 / render server 29.8 / host 22.2 = 69.8, copied 13.6 / 28.1 /
29.6 = 71.3. The host does a quarter less work; the app gives most of it back writing the frame
into the lent buffer in the display's byte order, so the net saving on pong is small (about 1.5
points of a core). A phone whose host copy is dearer (Mali) may gain more; unmeasured.
