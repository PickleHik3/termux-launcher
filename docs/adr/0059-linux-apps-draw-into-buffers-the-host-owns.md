---
status: accepted (the developer, plan approved 2026-12-17)
date: 2026-12-17
---

# 0059. Linux apps draw into buffers the host owns

Builds on ADR 0058;
research: `docs/research/gpu-buffers-zero-copy-2026-12-17.md`.

## Context

ADR 0058 removed the launcher's per-frame uploads, but a GPU-drawn Linux app still cost the
`:linuxwindows` host a CPU read of every frame (about 1 ms per MB uncached, plus settle reads
when no fence came) and a copy into the layer's buffer. Firefox showed the price: 5.8 ms a frame,
about half a core. The host cannot wrap an app's own dma-bufs for SurfaceFlinger on public APIs,
and only Turnip's Vulkan swapchain hands us dma-bufs at all.

## Decision

- **The host owns the buffers.** A private Wayland protocol, `tl_buffer_pool_v1`
  (`wayland-host/protocols/tl-buffer-pool-v1.xml`), lets a client ask for a buffer of a size and a
  DRM format. The host allocates an `AHardwareBuffer`, takes its dma-buf out of the native handle
  and answers `ready(fd, stride, offset, size)`; it picks the row length (Adreno pads a 512 px row
  to 768) and the client follows it. The client wraps the fd in a `wl_buffer` through
  `zwp_linux_dmabuf_v1`; attach, damage, commit and the acquire fence are the standard protocol.
  The host knows its own buffer again by the dma-buf's inode.
- **A window on its layer shows the buffer as it is.** `ASurfaceTransaction_setBuffer` with the
  client's hardware buffer: no copy, no `FramePool` write, the window's own buffers are freed.
  A lent buffer goes back to the client only after the display's previous-release fence for it
  fires (`LentHolds`), so the client never draws into pixels still on screen.
- **Off the layer, a read.** The view, a picture or a window in motion read the hardware buffer
  with `AHardwareBuffer_lock` (CPU read), the cost a dma-buf read had.
- **Only public RGBA is lent.** `lent::lent_format` returns R8G8B8A8 for XBGR8888/ABGR8888 and
  nothing else, and only formats the NDK documents. A non-public format (BGRA is gralloc's
  format 5) on a SurfaceControl crashed SurfaceFlinger, and with it the whole phone UI, the
  first time it composed the layer on its GPU path (a screenshot). A BGRA client converts in
  its own GPU copy.
- **A budget.** Lent bytes and the windows' own layer buffers share the layer budget (RAM / 64,
  32 to 128 MiB; the host computes the same number as `LinuxLayerBudget`). A layer's bytes sent
  with `onLayerBytes` include the lent buffers it holds. Over budget the host answers `failed`.
- **Every refusal is a fallback.** No such global (API below 29, a host that is older), `failed`
  (no dma-buf behind the hardware buffer, as on the emulators; an unsupported format; the budget;
  a size out of range) or `TL_NO_HOST_BUFFERS=1` in the client's environment leaves the app on
  its own buffers and today's path. Nothing else changes.
- **Lifetime.** A buffer lives as long as the client's `tl_pool_buffer_v1`; destroying it, or the
  client going away, gives it back. The display and any reader keep their own references.
- **The Mesa side.** tlstore's `0003-mesa-vulkan-wsi-wayland-host-buffers.patch` (item
  `mesa-wayland-egl`, 26.3.1+tl.3): the Vulkan WSI forces its prime buffer-blit into the lent
  dma-buf (Turnip renders tiled, one GPU blit writes the linear buffer). GL apps on Zink present
  through the same WSI. The launcher's `MesaWaylandOverlay` compares `MESA_VERSION` and needs no
  change. (Since 26.3.3 the item carries its own `libgallium`, LLVM linked in, and works beside any
  installed Mesa.)

## Consequences

- A GPU-drawn Linux app on its layer costs the host no pixel copy and almost no CPU.
- An app is paced by the display: a buffer goes back only after the display releases it, so a
  benchmark reads about the refresh rate (glmark2: 124 fps at 120 Hz) where an unpaced swapchain
  reported far more, most of it dropped by the compositor.
- A lent commit is read as complete at commit (no settle reads, no content hash). That holds for
  a commit that carries the GPU's fence, which the Mesa add-on sends with every frame; a client
  that draws into a lent buffer without one could show a frame early.
- A swapchain can be part lent and part the app's own (the budget ran out midway). The layer
  keeps its own buffers until eight lent frames come in a row, so such a window does not
  reallocate them every other frame.
- A window with subsurfaces or popups, a viewport or a crop is composed from the lent buffer
  through the lock read, not shown directly.
- A buffer is freed only when its client and the display are done with it, so each window
  holds its swapchain's images (typically three) in `:linuxwindows`.
