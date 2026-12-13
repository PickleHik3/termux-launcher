# Zero-copy Linux window frames with a completion fence (Turnip on KGSL)

Research note, 2026-12-13, on `v2-redesign`. Written before anything was built; the probes in
section 5.1 ran headless on pong afterwards. Stage 1 is now built: the Wayland display takes the
fence over `zwp_linux_explicit_synchronization_v1` (`wayland-host/src/android/acquire_fence.rs`,
`in_flight.rs`), and tlstore's `mesa-wayland-egl` carries a Turnip that sends it. Primary sources only: Mesa (gitlab.freedesktop.org), the Qualcomm/Android KGSL
driver source and uapi, wayland-protocols, AOSP headers, Khronos registry text, and the actual
code of termux-x11, DroidDeck, phiresky/android-wayland-apps, bionic-vulkan-wrapper and Winlator.
Labels: **[measured on pong]** = I ran it over `ssh termux` today; **[unverified]** = no primary
source or no test; **[inference]** = reasoned from the sources cited. Mesa line numbers are
from `main` at `cad5ef55` (2026-12-13); pong ships Mesa 26.3.1 and Termux's master recipe is
26.3.2, so lines may be a few off in those tags, but I confirmed the facts that matter against
the `mesa-26.3.1` tag where noted. Earlier work this builds on:
`docs/research/linux-window-presentation-2026-11-30.md` and
`linux-window-surface-layer-2026-12-01.md`, and `/home/amalvajdan/reports/wayland-perf-2026-12-13/notes.md`.

## Short answer

**A fenced, zero-copy path is possible on pong, but not with any stock piece of the stack, and
it needs one patch to Mesa's Wayland WSI that ships through tlstore.** The fence itself exists:
Turnip on KGSL can turn a submission into a real `sync_file`. What is missing is every way of
getting that fence to the host.

- Turnip/KGSL exports a `SYNC_FD` semaphore and fence (`IOCTL_KGSL_TIMESTAMP_EVENT` with
  `KGSL_TIMESTAMP_EVENT_FENCE`, which returns a `sync_file` the kernel signals when the GPU
  timestamp retires).
- Pong's kernel (5.10.252, android12-5.10) has no `DMA_BUF_IOCTL_EXPORT_SYNC_FILE` or
  `IMPORT_SYNC_FILE` (both ioctls return `ENOTTY` **[measured on pong]**; they arrived in Linux
  6.0 and exist in Android's android14-6.1 and newer, not in android12-5.10 or android13-5.15). So
  Mesa's implicit-sync fallback, which parks the fence in the dmabuf, cannot run here. KGSL
  itself never attaches a fence to a dmabuf's reservation object either (no `dma_resv` anywhere in
  its source).
- `wp_linux_drm_syncobj_v1` (the explicit sync Mesa implements) needs an exportable timeline
  `OPAQUE_FD` semaphore backed by a DRM syncobj, and the compositor needs a DRM device to import
  it. Turnip/KGSL has neither. Mesa has no client for the older
  `zwp_linux_explicit_synchronization_v1`, which is the protocol that actually carries a
  sync_file.

**Most promising route: a small Mesa WSI patch that, per present, takes the `SYNC_FD` from the
swapchain's semaphore and sends it to the host, plus host-side use of it.** Do it in two
stages, each shippable alone:

1. *Fence instead of heuristic.* Patch Mesa to send the fd (private protocol or the
   `zwp_linux_explicit_synchronization_v1` shape). The host waits on it (a `poll` source in
   calloop) and copies when it signals. This deletes the content hash and the settle window,
   and lets `MESA_VK_WSI_DEBUG=sw` go, so clients stop copying and stalling. The host still
   copies once out of the dmabuf, so this is a fix to correctness and to the client's frame
   time, not yet to the host's cost.
2. *Real zero copy.* Buffers become `AHardwareBuffer`s. The host presents them by a GPU blit
   into the TextureView's surface (EGL image plus `eglWaitSyncKHR` on a native fence made from
   the client's sync_file) or by `ASurfaceTransaction_setBuffer` with the fd as acquire fence,
   and hands the release fence back (`ASurfaceTransaction_setBufferWithRelease`, API 36, which
   pong's Android 16 has). Which side allocates the AHB is the big open design question (below).

If a device has a 6.x GKI kernel (Android 14+ launch devices), stage 1 needs no Mesa patch at
all: stock Mesa already puts the fence in the dmabuf and the host can export it. Pong is not
such a device.

## 1. What KGSL and Turnip can give

### 1.1 A sync_file per submission: yes

- `src/freedreno/vulkan/tu_knl_kgsl.cc` (main) `timestamp_to_fd()`, lines 831-846: builds a
  `struct kgsl_timestamp_event { .type = KGSL_TIMESTAMP_EVENT_FENCE, .timestamp, .context_id,
  .priv = &fd }` and calls `IOCTL_KGSL_TIMESTAMP_EVENT`. `kgsl_syncobj_export()` (1168-1200)
  calls it for a submission-timestamp sync and hands the fd out through `vk_sync`'s
  `export_sync_file` (`vk_kgsl_sync_type`, ~1413-1430, which declares `.import_sync_file` and
  `.export_sync_file`). `kgsl_syncobj_import()` (1202) and the submit path (`KGSL_CMD_SYNCPOINT_TYPE_FENCE`,
  1703) take a sync_file in. `sync_types` is set at 2190-2194.
- `src/vulkan/runtime/vk_semaphore.c:40-80`: a sync type advertises `SYNC_FD` for a binary
  semaphore when it has `export_sync_file`, and `OPAQUE_FD` only when it has `export_opaque_fd`.
  The KGSL type has the first and not the second. So on Turnip/KGSL: binary semaphore and fence
  with `SYNC_FD` yes, any timeline or `OPAQUE_FD` export no. Extensions on pong **[measured on
  pong, vulkaninfo, Mesa 26.3.1]**: `VK_KHR_external_semaphore_fd`, `VK_KHR_external_fence_fd`,
  `VK_KHR_external_memory_fd`, `VK_EXT_external_memory_dma_buf`, `VK_EXT_image_drm_format_modifier`,
  `VK_KHR_timeline_semaphore`, `VK_KHR_present_wait(2)`; no `VK_EXT_external_memory_host`, no
  `VK_ANDROID_external_memory_android_hardware_buffer`.
- Kernel side: `include/uapi/linux/msm_kgsl.h` (Mesa's copy, `src/freedreno/vulkan/msm_kgsl.h`
  at 847-887): `IOCTL_KGSL_TIMESTAMP_EVENT` is `_IOWR` "to support fences which need to return
  a fd"; `KGSL_TIMESTAMP_EVENT_FENCE = 2`. The driver implementation
  (`drivers/gpu/msm/kgsl.c` `kgsl_ioctl_timestamp_event`, ~4478; `kgsl_sync.c`
  `kgsl_add_fence_event` 161-235, `sync_file_create` at line 49) creates a `dma_fence` on the
  context's timeline and a `sync_file` for it. Source read:
  https://github.com/LineageOS/android_kernel_qcom_sm8450/tree/lineage-20/drivers/gpu/msm
  (kernel 5.10.276, the nearest public Qualcomm 5.10 tree to pong's board `taro`; pong's own
  vendor kernel source is not public that I found, so the identity is **[inference]**; the
  fact it works at all on pong is shown by Turnip rendering there).
- Also in the uapi, unused by Mesa: `IOCTL_KGSL_SYNCSOURCE_*` (userspace-signalled fences,
  `msm_kgsl.h:1259-1330`) and `IOCTL_KGSL_TIMELINE_*` (1911-1977, `kgsl_timeline.c`). Turnip
  does not use KGSL timelines; it emulates timeline semaphores with `vk_sync_timeline` on top
  of the binary type (`tu_knl_kgsl.cc:2193`). Irrelevant for this problem: a binary sync_file
  is all a per-frame fence needs.
- Generations: the fence ioctl is the long-standing KGSL submission model, not an Adreno
  generation feature, so it is not tied to a GPU. I did not find a per-generation matrix in
  any source; **[unverified]** for Adreno 6xx vs 7xx vs 8xx beyond "Turnip's KGSL backend is one
  code path".

### 1.2 Implicit sync through a dmabuf: no, on KGSL, and not at all on 5.10

- **KGSL does not use reservation objects.** `grep -n resv` over `kgsl.c`, `kgsl_sharedmem.c`,
  `kgsl_sync.c`, `kgsl_timeline.c` (5.10 tree above) finds nothing. A dmabuf Turnip hands out
  is not KGSL-allocated at all: `bo_init_new_dmaheap()` (`tu_knl_kgsl.cc:81-110`) allocates it
  from `/dev/dma_heap/system` (or ION) and imports it into KGSL with
  `KGSL_USER_MEM_TYPE_DMABUF` (`kgsl_bo_init_dmabuf`, 434-485); export is a `dup` of that fd
  (`kgsl_bo_export_dmabuf`, 504-508). Its `dma_resv` belongs to the heap and nobody fills it.
  Turnip's `TU_BO_ALLOC_IMPLICIT_SYNC` flag (set in `tu_device.cc:3842`) is not read anywhere in
  `tu_knl_kgsl.cc`. On a DRM driver that flag asks the kernel for implicit fences; here it does
  nothing.
- **The only way a fence gets into the dmabuf is Mesa's userspace.**
  `wsi_common_drm.c:368-395` `wsi_drm_init_swapchain_implicit_sync()` creates a `SYNC_FD`
  semaphore when `wsi_drm_check_dma_buf_sync_file_import_export()` (95-179) passes, and
  `wsi_signal_dma_buf_from_semaphore()` (190-210) exports that semaphore's sync_file and
  `DMA_BUF_IOCTL_IMPORT_SYNC_FILE`s it into the dmabuf. The check allocates a 4 KiB dmabuf and
  tries `EXPORT_SYNC_FILE` then `IMPORT_SYNC_FILE`; its own comment says "This should return
  success on linux 6.0+" (`wsi_common_drm.c` ~line 91). The host would then call
  `DMA_BUF_IOCTL_EXPORT_SYNC_FILE` (generic dma-buf core code, works on a heap dmabuf).
- **Pong has neither ioctl [measured on pong].** I opened `/dev/dma_heap/system` (`O_RDONLY`, as
  Turnip does), allocated a 4096-byte dmabuf, and issued the ioctls: `EXPORT_SYNC_FILE`
  returned `ENOTTY`, `IMPORT_SYNC_FILE` returned `ENOTTY`, while `DMA_BUF_IOCTL_SYNC` returned
  success. Source for versions: `include/uapi/linux/dma-buf.h` has `EXPORT_SYNC_FILE` in
  torvalds/linux `v6.0` and not `v5.19`; in Android's `kernel/common` it is absent on
  `android12-5.10`, `android13-5.15`, present on `android14-6.1`, `android15-6.6`,
  `android16-6.12` (read with
  `https://android.googlesource.com/kernel/common/+/refs/heads/<branch>/include/uapi/linux/dma-buf.h`).
  Net: on pong the WSI check fails with `VK_ERROR_FEATURE_NOT_PRESENT`, no `dma_buf_semaphore`
  is created, and a dmabuf frame carries no fence of any kind. This is exactly the "no fence on
  this driver" the settle window was written for.
- On a 6.1+ Android kernel the stock path works end to end, and DroidDeck's host probes
  `EXPORT_SYNC_FILE` on the client's dmabuf and uses it as the acquire fence for
  `ASurfaceTransaction_setBuffer` (its spike doc §3 "Acquire fence", and §7 "proven by the
  probe" on an Adreno 750; the doc is in the DroidDeck repo, see links). **[Secondary: their
  claim, not re-run by me.]**

## 2. What Mesa's Wayland WSI can send

Source: `src/vulkan/wsi/wsi_common_wayland.c`, `wsi_common.c`, `wsi_common_drm.c`.

| Mechanism | In Mesa WSI? | Needs | Works on KGSL/pong? |
|---|---|---|---|
| `wp_linux_drm_syncobj_v1` | Yes, binds the manager at 1569-1571, sets acquire/release points at 3456-3467, imports DRM syncobj timelines at 3753-3758 | `wsi_device_supports_explicit_sync()` (`wsi_common.c:3706-3711`): not `sw`, timeline semaphores, and timeline semaphore export of **`OPAQUE_FD`**. Then `device->sync->fd_to_handle` on the exported fd (`wsi_common_drm.c:330`): a real DRM syncobj. Server side needs a DRM fd to import the timeline (smithay: `DrmSyncobjState::new(display, import_device: DrmDeviceFd)`, `smithay-0.7.0/src/wayland/drm_syncobj/mod.rs:132`) | **No.** KGSL's sync type has no `export_opaque_fd`, so the condition is false and Mesa never creates the surface object. The host has no DRM device to import with either. |
| `zwp_linux_explicit_synchronization_v1` (sync_file `set_acquire_fence`, `get_release`) | **No.** The string appears nowhere in `wsi_common_wayland.c` on `main` or on `mesa-26.3.1`/`26.3.2` | (a protocol that takes a sync_file fd: `unstable/linux-explicit-synchronization/linux-explicit-synchronization-unstable-v1.xml`, v2, "superseded by linux-drm-syncobj"; the fd is "a dma_fence" i.e. a sync_file) | Would fit KGSL exactly, but there is no client code. smithay 0.7 does not implement it server-side either (its module list has `drm_syncobj` only). |
| Implicit sync (fence parked in the dmabuf) | Yes, as above | dma-buf import/export ioctls (Linux 6.0+) | **No on 5.10.** Yes on 6.1+. |

What the WSI requires of the driver, in short: a `SYNC_FD`-exportable binary semaphore (Turnip
has it), `vkGetMemoryFdKHR` for dmabuf export (Turnip has it, if it can open a DMA heap), and
for explicit sync an exportable timeline `OPAQUE_FD` (Turnip/KGSL cannot). The WSI never
touches DRM devices on the implicit path except `wsi_common_drm_devices_equal` in Turnip's
`can_present_on_device` (`tu_wsi.cc` in 26.x).

Other facts that bear on the host:

- `MESA_VK_WSI_DEBUG=sw` sets `wsi->sw` (`wsi_common.c:57, 90`). With `sw` the swapchain is a
  CPU image (`WSI_IMAGE_TYPE_CPU`, `wsi_common_wayland.c:3998-4010`). If the driver has
  `VK_EXT_external_memory_host` the GPU would write straight into the wl_shm pool
  (`WSI_WL_BUFFER_GPU_SHM`); Turnip does not advertise it (absent from `tu_device.cc`; confirmed
  on pong's vulkaninfo), so the buffer type is `WSI_WL_BUFFER_SHM_MEMCPY`: the GPU renders to
  an image, the present path waits for the GPU and does `memcpy(image->shm_ptr, image->base.cpu_map,
  row_pitch * height)` (3435-3439). That is the CPU stall plus a full-frame copy the project
  measured.
- The host advertises `zwp_linux_dmabuf_v1` version 3 (`host.rs:810`), no dmabuf-feedback.
  That matters: in Mesa, `display->same_gpu` defaults true (1721) and only a v4 feedback
  naming a different DRM device sets it false (1751). KGSL exposes no render node, so under v4
  the WSI would take a prime-blit path with an extra copy. Stay on v3. (DroidDeck's spike §1(c)
  reaches the same conclusion.)
- **Zink** needs no separate answer. Zink's EGL Wayland platform uses `kopper`
  (`src/egl/drivers/dri2/platform_wayland.c`: `kopperSwapBuffers`, `kopperSetSurfaceCreateInfo`),
  and `zink_kopper.c` creates the swapchain with `vkCreateSwapchainKHR` on the driver's own
  Vulkan, so it goes through the same `wsi_common_wayland.c`. Any WSI patch covers GL clients
  and Vulkan clients alike. Termux builds with `-Dgallium-drivers=llvmpipe,softpipe,virgl,zink`
  and `-Dplatforms=x11,wayland` (termux-packages `packages/mesa/build.sh`).
- Termux's Mesa has Android detection compiled out
  (`packages/mesa/0000-disable-android-detection.patch`: `#if 0` for `DETECT_OS_ANDROID`).
  That is why `VK_ANDROID_external_memory_android_hardware_buffer` is absent: in `tu_device.cc:425`
  it is gated on `vk_android_get_ugralloc() != NULL`, which exists only in Android builds.
  Zero copy through AHBs therefore needs either the same patch DroidDeck made (their WSI
  allocates the AHB itself through `libnativewindow.so`, spike §7) or a different import route.

## 3. What the host can do with a fence

Facts first, then what they allow.

- **`ASurfaceTransaction_setBuffer(txn, sc, AHardwareBuffer*, int acquire_fence_fd)`**, API 29
  (`frameworks/native/include/android/surface_control.h:366-389`): "acquire_fence_fd should be a
  file descriptor that is signaled when all pending work for the buffer is complete and the
  buffer can be safely read. The frameworks takes ownership of the acquire_fence_fd." The buffer
  "must be allocated with `AHARDWAREBUFFER_USAGE_GPU_SAMPLED_IMAGE`". So a client's sync_file can
  go in unchanged, and nothing waits on the CPU. Release: `ASurfaceTransaction_setBufferWithRelease`
  (API 36, lines 391-412) calls back with a `release_fence_fd` (or -1 if already released); on API
  29-35 the release fence comes from `ASurfaceTransactionStats_getPreviousReleaseFenceFd` in
  `setOnComplete` (lines ~223-300). Pong is Android 16 (API 36).
  The parent of a SurfaceControl must be a layer: the existing notes (`linux-window-surface-layer-2026-12-01.md`
  D, `linux-window-presentation-2026-11-30.md` 1c) already list what that costs: a TextureView
  window cannot be the parent, SurfaceView children cannot sit under launcher views or take
  rounded glass, and the display has few overlay planes.
- **The TextureView-compatible alternative: draw the buffer into the TextureView's own
  Surface with GL, with a GPU-side wait.** `EGL_ANDROID_get_native_client_buffer`
  (`eglGetNativeClientBufferANDROID(const AHardwareBuffer*)`) and `EGL_ANDROID_image_native_buffer`
  (`EGL_NATIVE_BUFFER_ANDROID`) make the AHB an `EGLImage`, hence a GL texture.
  `EGL_ANDROID_native_fence_sync` (Khronos `EGL_ANDROID_native_fence_sync.txt`) lets
  `eglCreateSyncKHR(EGL_SYNC_NATIVE_FENCE_ANDROID, {EGL_SYNC_NATIVE_FENCE_FD_ANDROID, fd})`
  wrap an incoming sync_file ("the EGL implementation assumes ownership of the file
  descriptor"), and `eglWaitSyncKHR` makes the GPU, not the CPU, wait for it.
  `eglDupNativeFenceFDANDROID` on a sync created after drawing gives the fence for "host is done
  reading", to hand back to the client. All of that is public NDK/EGL, no CPU wait, and keeps the
  TextureView (so glass, outline clip, alpha, motion stay as they are). It costs one GPU draw per
  frame: phiresky measured 280 us per frame for a 304x286 dmabuf import + GPU blit to an AHB +
  `setBuffer` on an Adreno 830 (`GPU_RENDERING.md` of android-wayland-apps, quoted in
  `linux-window-presentation-2026-11-30.md` 1c); no full-screen number exists for pong
  **[unverified]**.
- **Can a Linux client's dmabuf become an AHardwareBuffer?** Not through the NDK.
  `AHardwareBuffer_createFromHandle` is in `vndk/hardware_buffer.h` only (`include/vndk/`, not
  `include/android/`); `AHardwareBuffer_getNativeHandle` likewise. Both are exported by
  `libnativewindow.so` (its `libnativewindow.map.txt` lists them under `global:` with the tag
  `# llndk systemapi`), so `dlsym` can find them, which is what Mesa's own Android code and
  DroidDeck do, but `createFromHandle` needs a vendor gralloc `native_handle_t` that the vendor
  mapper validates (on QTI a `private_handle_t` with a magic and a metadata dmabuf). A bare
  heap dmabuf is not one. DroidDeck's spike §1(b) reaches the same verdict. Whether `dlsym` of the
  vndk functions is still allowed from an app process on Android 16 **[unverified on pong]**.
- **So the buffers must start as AHardwareBuffers.** `AHardwareBuffer_allocate`,
  `_sendHandleToUnixSocket`, `_recvHandleFromUnixSocket` are public (API 26,
  `include/android/hardware_buffer.h:422, 536, 547`). The dmabuf fd of an AHB is
  `native_handle->data[0]` via `getNativeHandle`; Turnip imports gralloc dmabufs this way on Android
  (DroidDeck spike §1 cites `vk_android.c`), with the layout from the gralloc handle (UBWC or
  linear; a CPU-usage bit on the allocation asks for linear). Two ways to arrange this, both need a
  Mesa WSI change because today's WSI always allocates its own dmabufs
  (`wsi_create_native_image_mem`, `wsi_common_drm.c`):
  (a) *Client allocates*: the WSI allocates an AHB (dlopen `libnativewindow`), imports its dmabuf
  fd into Turnip with explicit modifier and pitch, sends the AHB to the host over a socketpair with
  `AHardwareBuffer_sendHandleToUnixSocket` once per swapchain image, and the dmabuf is still
  exposed through `zwp_linux_dmabuf_v1` as the fallback. This is DroidDeck's option (a') and the
  mechanism termux-x11 already uses for X11 DRI3 (below). Only bionic clients can do it.
  (b) *Host allocates*: the host allocates an AHB pool and gives the client the dmabuf fd, size,
  modifier and pitch (a private protocol, since `zwp_linux_dmabuf_v1` cannot express
  "compositor-allocated"); the WSI imports instead of exports. More protocol, same Mesa patch size
  or larger (DroidDeck estimate: 3-4 days against 2-3 for (a)), but works for any client that
  can import a dmabuf, and the host decides linear vs UBWC.
- Proot glibc containers get no GPU variables and the prefix's libraries are bionic
  (`docs/agents/linux-apps.md`, "Containers get no GPU variables"), so they render in software and
  send shm: they are not clients of any of this.

### What the host does today (checked in the tree)

`wayland-host/src/android/source.rs`: dmabufs are advertised with the `Linear` modifier only
(`advertised_formats`, line 61), mapped read-only whole (`Mapping::new`), `DMA_BUF_IOCTL_SYNC`
bracketed (`sync`, line 140), and read with a CPU conversion into the TextureView's
`ANativeWindow` (`ANativeWindow_lock`/`unlockAndPost`, `android/window.rs`). `pixels.rs`'s
`content_hash` and `paced.rs`'s settle window decide when the read is final. No EGL, no
`AHardwareBuffer`, no `ASurfaceControl` in the host crate today. That is consistent with the
2026-11-30 note's conclusion that the stock Adreno driver gives no dmabuf import into GL.

## 4. Prior art

- **termux-x11** (`lorie`, commit `1a7f6db7`). The X server's root and DRI3 pixmaps are
  `AHardwareBuffer`s (`buffer.c:190-257`, CPU read/write plus GPU sampled usage, with a
  start-up check that a CPU write is visible to a GPU read). The renderer turns them into EGLImages
  into a SurfaceView surface. **No fence from the client**: the renderer does its own
  `eglCreateSyncKHR(EGL_SYNC_FENCE_KHR)` and a CPU `eglClientWaitSyncKHR` with a 100 ms timeout
  before handing the buffer back to the X server (`renderer.cpp:40-45, 958-977`). DRI3 itself has
  no per-frame fence in this path. For GPU clients the AHB is sent from the client over a
  socketpair: `loriePixmapFromFds` (`xserver/InitOutput.c:1101-1140`) uses the DRI3 *modifier
  field* as a side channel, modifier `1255` = "AHARDWAREBUFFER_SOCKET_FD", and receives the AHB with
  `AHardwareBuffer_recvHandleFromUnixSocket` (`buffer.c:402`). The sender is the Vulkan wrapper
  below.
- **bionic-vulkan-wrapper** (leegao; the "Vulkan wrapper" Termux's non-Adreno GPU route uses,
  commit `3abf4870`). It wraps the vendor driver, whose swapchain images are gralloc AHBs. Its
  X11 WSI (`src/vulkan/wsi/wsi_common_x11.c:1925-1933`, under `__TERMUX__`) makes a socketpair,
  sends the AHB with `AHardwareBuffer_sendHandleToUnixSocket`, and passes the socket as the pixmap
  fd with `drm_modifier = 1255`. Before presenting it **waits for the GPU on the CPU**
  (`x11_needs_wait_for_fences` then `WaitForFences(... UINT64_MAX)`, 1755-1765). So: AHB first,
  no fence passed, CPU wait on the client side.
- **Winlator** (fork `coffincolors/winlator@49bfb90f`, `app/src/main/cpp/winlator/gpu_image.c`).
  Per-window `GPUImage` = AHB mapped by EGLImage (`eglCreateImageKHR(EGL_NATIVE_BUFFER_ANDROID)`,
  line 44); no fence or sync call in the file. **[Fork source; upstream app source is not
  public, so this is a fork, not Winlator itself.]**
- **DroidDeck** (`Droid-Deck/DroidDeck@54ca5185`, `waylandcomp/ZERO_COPY_SPIKE.md`, the closest
  prior art: a smithay-free C Wayland compositor for Adreno phones with Turnip on KGSL). It
  concluded a raw dmabuf can never become an AHB (§1b), that the buffer must be gralloc first (a'),
  that the game's WSI must be patched (about 300 lines plus a small private protocol), and that
  "KGSL has no BO implicit sync, so the sync_file path is mandatory" (§4 Fences). Its host half is
  an `ASurfaceControl` layer with `setBuffer` and the release fence from `setOnComplete`;
  fences are implicit-through-dmabuf on a 6.x kernel (probed). Their step 5 is implemented: the WSI
  allocates the AHB and imports `native_handle->data[0]` as a dmabuf with an explicit modifier
  and pitch, in a Wayland Turnip built with Android detection off, like Termux's.
- **phiresky/android-wayland-apps** (`41dbb932`; smithay, one Activity per toplevel). Imports the
  client dmabuf into the *proprietary* Adreno Vulkan driver with the dmabuf external-memory bit even
  though the extension is not advertised (`DESIGN.md:87-93`, `dmabuf_import.rs:67-109`), blits to a
  LINEAR image, then into an AHB with `setBuffer`; also built a client-renders-into-compositor-AHB
  patch (140 us per frame vs 280 us) judged not worth 2,500 lines. Whether pong's 730 driver
  does the same **[unverified]**; the 2026-11-30 note lists it as experiment 4.
- **Waydroid / Lindroid / Exagear.** Waydroid goes the other way (Android layers into a Linux
  compositor, dmabuf or shm; vsync phase-locked to `wp_presentation`); Lindroid receives
  `HardwareBuffer`s in a privileged composer service and rebuilds them with
  `AHardwareBuffer_createFromHandle` (system privileges, custom ROM): neither helps an app-level
  launcher. Exagear is closed source; I found no primary source and did not look further
  **[unverified]**.

Pattern across all of them: where frames come from a GPU on Android they are AHB-first and
handed over a unix socket; none of the open ones passes a *client* fence to Android across the
process boundary except DroidDeck's implicit-through-dmabuf probe, and the ones that can
(termux-x11, the wrapper) wait on the CPU instead.

## 5. Facts read from pong (read-only, over `ssh termux`)

- `uname -a`: Linux 5.10.252-android12-9-00029-g6315c5776365 aarch64 (GKI android12-5.10).
- `ro.board.platform=taro`, model A065, Android 16 (SDK 36). The shell runs as
  `u0_a330` in `runas_app`; `/dev/kgsl-3d0` opens, `/dev/dma_heap/system` opens `O_RDONLY`,
  `/dev/dma_heap/qcom,system` is denied, `/dev/ion` absent, `/dev/dri` unreadable (no GPU render
  node exists regardless).
- Packages: mesa 26.3.1-0, mesa-vulkan-icd-freedreno 26.3.1-0, libdrm 2.4.134, libwayland
  1.26.0, libwayland-protocols 1.49, vulkan-loader 1.4.369, xwayland 24.1.15. Device reported by
  Turnip: "Turnip Adreno (TM) 725", driver Mesa 26.3.1 (the notes call the chip Adreno 730; I did
  not resolve the name difference).
- Vulkan device extensions listed in section 1.1.
- Shell environment had `MESA_VK_WSI_DEBUG=sw` exported (the launcher's setting); I unset it for
  the vulkaninfo runs.
- DMA-buf ioctls: `DMA_BUF_IOCTL_SYNC` ok; `EXPORT_SYNC_FILE` and `IMPORT_SYNC_FILE` `ENOTTY`.
- Not tested: a real `vkGetSemaphoreFdKHR(SYNC_FD)` on Turnip, `eglGetNativeClientBufferANDROID`
  and `EGL_ANDROID_native_fence_sync` presence in the vendor EGL, `dlsym` of
  `AHardwareBuffer_getNativeHandle` from the app process, unadvertised Vulkan dmabuf import in the
  vendor driver. Each is a small probe (section 7).

### 5.1 Probe: Turnip's sync_file is real (measured on pong, 2026-12-13)

A small Vulkan program (kept on pong at `~/tmp/vkfence/fenceprobe.c`) submitted a block of
transfer clears on a 2048x2048 image with an exportable binary semaphore and fence, exported both
as `SYNC_FD`, polled each fd, and compared the time it signalled with an empty fenced submit queued
behind the work (`vkWaitForFences`). Run with `VK_ICD_FILENAMES` naming the freedreno ICD and
`TU_DEBUG=noconform`, outside any display.

- Device: Turnip Adreno (TM) 725, Mesa 26.3.1. `SYNC_FD` is exportable and importable for both
  semaphores and fences.
- The fd is a real `sync_file`: `SYNC_IOC_FILE_INFO` names one fence, driver `kgsl-timeline`,
  status 0 (pending) right after export.
- 300 clears, 10 rounds (about 45 ms of GPU work each): pending at export 10/10, signalled at
  most 0.18 ms (semaphore) and 0.10 ms (fence) before the queued Vulkan fence saw the work done.
- 10 clears, 30 rounds (about 5.7 ms, a frame's worth): pending at export 30/30, signalled at
  most 0.31 ms before. Export costs about 0.06-0.08 ms.

- Qualcomm's own driver, same program relinked to Android's loader (`patchelf --replace-needed
  libvulkan.so.1 /system/lib64/libvulkan.so --remove-rpath`): "Adreno (TM) 730", driver
  512.615.98. `SYNC_FD` exportable and importable for both; the fd is the same kind of
  `kgsl-timeline` sync_file. 10 clears x 30: pending 30/30, signalled at most 0.13 ms before,
  mean 3.9 ms; 300 clears x 10: pending 10/10, at most 0.04 ms before, mean 42 ms. Export took
  about 1.6 ms on the first round. Turnip names the same chip "Adreno (TM) 725".

So the fence the Mesa patch would send exists, is pending until the GPU retires the work, and
signals when it does. Open question 3's first half is settled; the host-side read cost is not.

## 6. Candidate designs, ranked by what they take

### A. Fenced copy (stage 1). Smallest; fixes correctness and removes `sw`.

- *Mesa (tlstore patch):* in `wsi_common_wayland.c`, drop the `explicit_sync` and dma-buf-ioctl
  gating for KGSL: always create the `SYNC_FD` swapchain semaphore, and in the present path
  export its sync_file (`vkGetSemaphoreFdKHR`) and send it to the compositor. Carrier options:
  (i) implement the client half of `zwp_linux_explicit_synchronization_v1` (about 100 lines of
  glue; standard XML; the release fence comes back as `fenced_release`/`immediate_release` and
  could be imported with `vk_sync_import_sync_file`, which Turnip/KGSL implements) or (ii) a
  private `tl_...` protocol with the same two messages. (i) has the advantage that other
  compositors know it; (ii) avoids implementing a deprecated protocol in smithay.
- *Host (Rust):* implement the server side (smithay 0.7.0 has no module for it, so a
  hand-written `Dispatch` for the interface, or the private protocol), register each commit's
  fd as a calloop `Generic` source, and copy when it signals. Remove the hash and the settle
  window for clients that send a fence; keep them as the fallback for clients that do not.
  Keep the dmabuf global at version 3 (see section 2).
- *Android/Java:* nothing.
- *Gains:* a frame is posted exactly when finished, no tearing, no 60-90 ms hold-backs (the
  Herdr dmabuf case at 5 posts in 12 s becomes every frame); clients stop stalling on the CPU
  copy, so the full-screen GL case should move from the `sw` 92 fps toward the dmabuf 169 fps for
  the client (the host's copy cost remains) **[inference; not measured]**; `MESA_VK_WSI_DEBUG=sw`
  is no longer needed; the same code works on 6.x kernels with no Mesa change if the host
  prefers `EXPORT_SYNC_FILE` there.
- *Loses:* the host still reads uncached dmabuf memory (about 1 ms per megabyte, note 4 and
  `pixels.rs`), now on its own thread, which is also its input thread (finding 7 in the study);
  a patched Mesa to keep in step with Termux's (26.3.2 now), though the change is small and local
  to the WSI.

### B. AHB pool, GPU blit into the TextureView (stage 2, keeps the window contract).

- *Mesa:* A's patch plus option (a) or (b) of section 3 to put the swapchain in AHBs (about 300
  lines per DroidDeck, plus the protocol).
- *Host:* an EGL context on the TextureView's Surface in `:linuxwindows`; per frame
  `eglGetNativeClientBufferANDROID` -> `EGLImage` -> texture, `eglCreateSyncKHR` from the
  client's fd and `eglWaitSyncKHR`, draw one quad (corner mask, premultiplied alpha), swap; then
  `eglDupNativeFenceFDANDROID` as the release fence. Per-buffer EGLImages are cached per AHB.
- *Java:* a TextureView used with an EGL surface instead of `ANativeWindow_lock` (the host
  already receives the Surface). Memory: the AHB pool is a new retained pixel store, so it needs
  the explicit budget AGENTS.md asks of anything holding pixels (a few buffers per window, at
  window size; three 1080x2400 RGBA buffers is about 31 MB).
- *Gains:* no CPU copy anywhere; no CPU stall; the TextureView keeps glass, clipping, alpha,
  motion; the GPU wait is on the GPU. *Loses:* one GPU draw per frame (small, but it is the
  continuous-draw class of cost AGENTS.md warns about, so it must stop when nothing commits);
  all bionic clients need the patched Mesa; vendor-layout quirks of CPU- and GPU-shared AHBs
  (termux-x11 probes for them); proprietary-EGL behaviour on pong is untested.

### C. Present as SurfaceControl layers with `setBuffer` (most zero, narrowest fit).

- *Mesa and protocol:* as B.
- *Host:* `ASurfaceControl` per window, `ASurfaceTransaction_setBufferWithRelease` with the
  client's fd as acquire fence, release fence back to the client. Needs a SurfaceView-based window
  host (API 29; `ASurfaceControl_fromJava` is 34).
- *Gains:* SurfaceFlinger composites the buffer directly, possibly as an overlay; no app-side GPU
  pass; real present timestamps from the transaction stats. *Loses:* everything the 2026-11-30
  and 2026-12-01 notes already count against SurfaceView/SurfaceControl windows (no glass behind
  translucent pixels, no outline clip beyond hidden API, views cannot draw over it, a few DPU
  planes), so it fits at most the one full-screen window. Do not build it before B proves out.

### D. Host-side import of the client dmabuf (no AHB, no allocator change), only if a probe passes.

- *Prerequisite probe:* the proprietary Adreno Vulkan driver in the host process imports the
  Turnip dmabuf with the dmabuf external-memory bit although it is not advertised (phiresky's
  finding on an 830, `DESIGN.md:87-93`). On pong **[unverified]**; if it works, the host blits
  to its own AHB or TextureView swapchain on the vendor GPU stack, with no change to how clients
  allocate. Optimal-tiling import reads linear as UBWC, so a staging LINEAR image is needed.
- *Still needs A's fence patch*, because ordering between two GPU drivers on one KGSL needs a
  fence (a vendor driver reading a buffer Turnip is still writing is the tearing case).
- *Gains:* no allocator change in Mesa, works for any client that sends a dmabuf; *loses:* relies
  on behaviour the driver does not advertise, so it can break on any driver update; mixing GLES and
  Vulkan in one process corrupted frames in phiresky's tests (`GPU_RENDERING.md:205-227`).

Ranking by what it takes: A (Mesa patch about 100 lines + host protocol and fence source) <
D (A plus a probe and a host Vulkan blit) < B (A plus a WSI allocation change, a protocol and an
EGL presenter) < C (B plus a window-host change). By value to the user: A removes `sw`, the hash
and the freeze; B removes the copy and the stall; C only matters for the full-screen case.
Recommendation: build A, measure, then prototype B's probes.

### After the Qualcomm driver probe (section 5.1)

Qualcomm's own Vulkan driver loads from a Termux process through `/system/lib64/libvulkan.so`,
imports `SYNC_FD` semaphores, and makes the same `kgsl-timeline` sync_file as Turnip. That
settles D's fence half on the source side: the vendor driver can be told to wait, on the GPU, for
a fence of the kind Turnip sends **[inference: import of a Turnip-made fd not yet run]**. And
phiresky's GLES-plus-Vulkan corruption does not apply to this host, which has no GLES today
(CPU copy into the `ANativeWindow`); D's Vulkan would be the host's only GPU stack, presenting to
the TextureView's window through `VK_KHR_android_surface`, which the vendor driver has. So D moves
ahead of B as the second stage: it needs no change to how clients allocate, and the stage 1
copy stays as its fallback when the unadvertised dmabuf import fails. Stage 1 is unchanged; its
carrier leans to the standard `zwp_linux_explicit_synchronization_v1`, so a later patch to the
Vulkan wrapper (a Mesa fork) can send the same thing. Next probe after stage 1: two processes,
Turnip exports a dmabuf image and a sync_file, Qualcomm's driver imports both, waits on the GPU,
copies to a LINEAR image, reads back.

### Probe: Qualcomm's driver reads Turnip's buffer behind Turnip's fence (measured on pong, 2026-12-13)

Two processes on one GPU (`~/tmp/vkfence/twoproc.c` on pong). The producer, on Turnip (Termux's
loader, freedreno ICD), allocates an 8 MiB buffer exported as a dma-buf, fills it 300 times
(about 90 ms of GPU work) ending in a known value, and sends a `SYNC_FD` semaphore's fd per round
over a unix socket (the dma-buf once). The consumer, on Qualcomm's driver (Android's loader;
"Adreno (TM) 730", 512.615.98), imports the dma-buf, imports the fd as a temporary semaphore,
copies the buffer on its own queue and checks 2104 sampled words. Even rounds wait on the
semaphore, odd rounds do not.

- Qualcomm's driver does not advertise `VK_EXT_external_memory_dma_buf`, but
  `vkGetMemoryFdPropertiesKHR(DMA_BUF)` answers (memory types 0x12) and the import with the
  `DMA_BUF` handle type succeeds; it does advertise `VK_KHR_external_memory_fd`,
  `VK_KHR_external_semaphore_fd` and `VK_ANDROID_external_memory_android_hardware_buffer`.
- At default priority both drivers' work went through the GPU in submission order, so the copy
  ran after the fill even without the wait (control 0/6): the run proves the import and the
  fence import, not the wait.
- With the consumer's queue at `VK_QUEUE_GLOBAL_PRIORITY_HIGH` (`VK_EXT_global_priority`) and
  the producer's at LOW (`VK_KHR_global_priority`), unwaited copies finished about 1 ms after the
  fd arrived and caught the fill mid-way (6/6, e.g. `0x11010000`), while waited copies finished
  with the producer (about 90 ms) and read the final value in every sample (6/6).

So design D's two unknowns hold on pong for a buffer: the vendor driver imports Turnip's dma-buf
and waits on Turnip's sync_file on the GPU. Not covered: an image with Turnip's tiling (UBWC), which
D plans to avoid with a LINEAR staging image, and presenting to the TextureView's window.

## 7. Open questions a prototype must settle first

1. **Does `vkGetSemaphoreFdKHR(SYNC_FD)` after a real submit on pong return a usable sync_file,
   and how late does it signal?** Probe: a 30-line Vulkan program or a patched vkcube that
   exports the swapchain semaphore's fd after `vkQueuePresentKHR`, then `poll`s it and logs
   time-to-signal against the frame's GPU time. Source says yes (`tu_knl_kgsl.cc:831-846`); not run.
2. **Does the vendor EGL/GLES in the host process support `EGL_ANDROID_native_fence_sync`,
   `EGL_ANDROID_get_native_client_buffer` and sampling an AHB that Turnip wrote (linear and UBWC),
   and does a sync_file from Turnip's KGSL context wait correctly in the vendor driver's GPU
   queue?** Both drivers use KGSL, so cross-driver fences should work; neither source says it
   explicitly. Probe: in the host or a small test app, import an AHB filled by a Turnip client,
   `eglWaitSyncKHR` on its fd, draw, read back. This also decides whether D's import is needed.
3. **Which side allocates (a vs b), and can the vndk symbols be used from the app process on
   Android 16?** `dlsym("AHardwareBuffer_getNativeHandle")` in the `:linuxwindows` process, and in
   a Termux client process, reading `data[0]`. If blocked, (a) via the client's own
   `libnativewindow` is the only route, and host-side AHB-to-dmabuf (b) is closed.
4. What happens to the existing measurements: with A, how much does the host's uncached dmabuf
   read cost per frame on its input thread, and does reading from a CPU-cached heap (the
   `/dev/dma_heap/system` flags Turnip passes) change it? The study's 1 ms per MB figure is the
   only data.
5. Release path: a client that never waits on `fenced_release` (older Mesa, other clients).
   The host must still be safe when it holds a buffer longer than the client expects; the
   current `wl_buffer.release` timing is what to keep as the floor.
6. Whether a kernel upgrade changes the picture: pong's android12-5.10 stays 5.10 for the life of
   the phone (GKI branches do not move), so a kernel-6.x fast path helps other phones, not pong.

## Sources

Mesa (main at `cad5ef55`, 2026-12-13; tag `mesa-26.3.1` for the pong build):
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/freedreno/vulkan/tu_knl_kgsl.cc
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/freedreno/vulkan/msm_kgsl.h
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/freedreno/vulkan/tu_device.cc
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/vulkan/wsi/wsi_common_wayland.c
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/vulkan/wsi/wsi_common.c
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/vulkan/wsi/wsi_common_drm.c
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/vulkan/runtime/vk_semaphore.c
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/vulkan/runtime/vk_android.c
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/gallium/drivers/zink/zink_kopper.c
- https://gitlab.freedesktop.org/mesa/mesa/-/blob/main/src/egl/drivers/dri2/platform_wayland.c

Termux packaging: https://github.com/termux/termux-packages/tree/master/packages/mesa
(`build.sh`, `0000-disable-android-detection.patch`).

Kernel:
- KGSL source (Qualcomm msm 5.10 as shipped by LineageOS):
  https://github.com/LineageOS/android_kernel_qcom_sm8450/tree/lineage-20/drivers/gpu/msm
  (`kgsl.c`, `kgsl_sync.c`, `kgsl_sharedmem.c`, `kgsl_timeline.c`)
- dma-buf uapi: https://raw.githubusercontent.com/torvalds/linux/v6.0/include/uapi/linux/dma-buf.h
  (and `v5.19` without); Android branches via
  https://android.googlesource.com/kernel/common/+/refs/heads/android12-5.10/include/uapi/linux/dma-buf.h
  and the same path on `android13-5.15`, `android14-6.1`, `android15-6.6`, `android16-6.12`.

Wayland protocols:
- https://gitlab.freedesktop.org/wayland/wayland-protocols/-/blob/main/staging/linux-drm-syncobj/linux-drm-syncobj-v1.xml
- https://gitlab.freedesktop.org/wayland/wayland-protocols/-/blob/main/unstable/linux-explicit-synchronization/linux-explicit-synchronization-unstable-v1.xml
- smithay 0.7.0 (vendored here): `wayland-host/target/patched/smithay-0.7.0/src/wayland/drm_syncobj/mod.rs`

Android:
- https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/include/android/surface_control.h
- https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/libs/nativewindow/include/android/hardware_buffer.h
- https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/libs/nativewindow/include/vndk/hardware_buffer.h
- https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/libs/nativewindow/libnativewindow.map.txt
- Khronos EGL registry: https://github.com/KhronosGroup/EGL-Registry/tree/main/extensions/ANDROID
  (`EGL_ANDROID_native_fence_sync.txt`, `EGL_ANDROID_get_native_client_buffer.txt`,
  `EGL_ANDROID_image_native_buffer.txt`)

Prior art:
- termux-x11 @ `1a7f6db7`: https://github.com/termux/termux-x11/tree/1a7f6db789323674bcc80e989601d304bb490001/lorie/src/main/cpp/lorie
  (`buffer.c`, `renderer.cpp`, `xserver/InitOutput.c`)
- bionic-vulkan-wrapper @ `3abf4870`: https://github.com/leegao/bionic-vulkan-wrapper/blob/3abf48704a4d9303967a0811c0dc8ff8567d613b/src/vulkan/wsi/wsi_common_x11.c
- Winlator fork @ `49bfb90f`: https://github.com/coffincolors/winlator/blob/49bfb90fce932107cf6a7c1af62f910e7a1a2bfd/app/src/main/cpp/winlator/gpu_image.c
- DroidDeck @ `54ca5185`: https://github.com/Droid-Deck/DroidDeck/blob/54ca5185535cb18bf8ceb3be463db7cd67c413e8/app/src/main/cpp/waylandcomp/ZERO_COPY_SPIKE.md
- phiresky/android-wayland-apps @ `41dbb932`: https://github.com/phiresky/android-wayland-apps/blob/41dbb9329292100f81229c228f741a45c1d49646/GPU_RENDERING.md ,
  `DESIGN.md`, `src/android/backend/vulkan_renderer/dmabuf_import.rs`

Repository: `wayland-host/src/android/source.rs`, `android/window.rs`, `android/host.rs:810`,
`pixels.rs`, `paced.rs`; `docs/research/linux-window-presentation-2026-11-30.md`;
`docs/research/linux-window-surface-layer-2026-12-01.md`; `docs/agents/linux-apps.md`;
`/home/amalvajdan/reports/wayland-perf-2026-12-13/notes.md`.
