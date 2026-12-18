# Zero-copy buffers for GPU-drawn Linux apps: feasibility

Research note, 2026-12-17. Read-only: no code changed, nothing run on a device. Tags: **[S]** sourced
(file and line, or doc page, named), **[P]** from this repo's own measurements or probes, **[I]**
inferred, not verified. Upstream trees read: Mesa `138e67a` (2026-11-30), virglrenderer `b8fcefb`
(2026-12-14), termux-x11 `7075679` (2026-12-15), Winlator `21fb449` (2026-12-10).

## Bottom line

- The per-frame CPU read cannot be removed by wrapping the buffers clients hand us. SurfaceFlinger
  (SF) takes only gralloc-registered buffers, and no public NDK call imports a foreign dmabuf into
  an `AHardwareBuffer` (AHB). **[S]** NDK AHB page lists no import; **[P]** stock Adreno 730 has no
  dmabuf import in Vulkan or EGL, only AHB import.
- It can be removed by reversing ownership: the host allocates the AHBs (it already does, four per
  layer), the client's GPU driver renders into them, and the host shows them with
  `ASurfaceTransaction_setBuffer` plus the client's fence. Every API on that path is public NDK
  (API 26 to 29). Turnip can render into such buffers **[P]** (`exp/wayland-ahb` probe) and already
  produces completion fences **[S]**.
- That route needs a Mesa WSI patch and a small protocol. tlstore already ships a patched Mesa
  (`0002` acquire fence), so the patch has a home.
- The virgl path is the poor candidate: its frames are copied GPU to CPU memory by design **[S]**.
  Zero copy there means patching both Mesa's vtest winsys and virglrenderer's vtest server.
- Open contradiction: upstream sources say a virpipe client hands over memfd memory, not a dmabuf
  (section 1). One `fdinfo` look on pong settles what `kind=dmabuf` actually is. Do that first.

## 1. Where do today's dmabufs come from (Q1)

| Fact | Source |
|---|---|
| vtest resources are `memfd_create` memory, mapped by the virgl server | **[S]** `virglrenderer/vtest/vtest_shm.c:36-57`, `vtest_renderer.c:1254-1274` |
| A resource read-back is a GL transfer into that memory (`VCMD_TRANSFER_GET2` goes through `glGetTexImage`/`glReadPixels`) | **[S]** `vtest_renderer.c:1765-1776`, `src/vrend/vrend_renderer.c:9685` |
| Mesa's vtest winsys has no dmabuf path; `grep dma_heap\|udmabuf` over Mesa finds only Turnip/KGSL | **[S]** `src/gallium/winsys/virgl/vtest`, whole-tree grep |
| Mesa's Wayland swrast path presents with `wl_shm`; its dmabuf path is `dri2_wl` image buffers (`platform_wayland.c:1731`) that want a DRM device | **[S]** |
| virglrenderer can export a texture fd (`virgl_renderer_get_fd_for_texture`), but through the winsys EGL's dma-buf export, not Android EGL | **[S]** `src/virglrenderer.c:1157-1175`; **[I]** Android EGL lacks `EGL_MESA_image_dma_buf_export` |
| Termux packages Mesa with `virgl` gallium and `freedreno` Vulkan (`msm,kgsl` kmds); patch 0019 forces `memfd_create` | **[S]** termux-packages `packages/mesa/build.sh:37,200-201`, `0019-*.patch` |
| Turnip over KGSL allocates exportable memory from `/dev/dma_heap/system`, else ION, and exports a dmabuf fd | **[S]** `src/freedreno/vulkan/tu_knl_kgsl.cc:84-105, 295-316, 504-508, 2117-2137` |
| Turnip advertises `EXT_external_memory_dma_buf`; `ANDROID_native_buffer` and the AHB extension only when Mesa's u_gralloc is found | **[S]** `tu_device.cc:350, 213, 425-426` |

Reading: a dmabuf of "about 1 ms per MB uncached, no fence" fits a Turnip (KGSL, dma-heap) frame, not
a virpipe frame. The brief says es2gears under the virgl profile arrives as `kind=dmabuf`; upstream
code has no way to make that so. Either tlstore's Mesa patches virgl to present through
`linux-dmabuf`, or es2gears was on Turnip/Zink. **[I]** Not resolvable from sources.

Free first check (pong, ask before touching): with es2gears running, list the compositor's fds
under `/proc/<pid>/fd` and read `/proc/<pid>/fdinfo/<fd>` for the dmabuf: `exp_name` names the
exporter (`udmabuf`, `system`, `qcom,system`, `kgsl`...). That says which driver family the "virgl"
frame really is.

Can a foreign dmabuf be wrapped for SF? No, on public API:
- NDK AHB has `allocate`, `acquire/release`, `lock`, `send/recvHandleToUnixSocket`, parcel and JNI
  conversion, `getId` (API 31); nothing builds an AHB from a dmabuf fd **[S]** developer.android.com
  `ndk/reference/group/a-hardware-buffer`.
- `AHardwareBuffer_createFromHandle` and `_getNativeHandle` are in the vendor/LL-NDK header, not the
  public NDK **[I]**, from memory; also needs gralloc-specific handle ints, which a bare dma-heap fd
  lacks.
- `ASurfaceTransaction_setBuffer(txn, sc, AHardwareBuffer*, acquire_fence_fd)` is API 29 and takes
  only an AHB **[S]** NDK surface_control reference.

## 2. The reverse direction: host owns the buffers (Q2)

Public pieces **[S]** unless marked:

| Need | API |
|---|---|
| Host allocates | `AHardwareBuffer_allocate` (26); usage `GPU_COLOR_OUTPUT` + `GPU_SAMPLED_IMAGE` + `COMPOSER_OVERLAY` (the last is required when the buffer goes straight to `ASurfaceTransaction_setBuffer`, per the NDK flag text) |
| Send to a process | `AHardwareBuffer_sendHandleToUnixSocket` / `recvHandleFromUnixSocket` (26) over an AF_UNIX socket. Termux:X11 uses exactly this: `lorie/buffer.c:355-410` |
| GL consumer or producer | `eglGetNativeClientBufferANDROID` + `eglCreateImageKHR(EGL_NATIVE_BUFFER_ANDROID)` + `glEGLImageTargetTexture2DOES`. Termux:X11 `renderer.cpp:702-709`, `buffer.c:433-441` |
| Vulkan producer | `VK_ANDROID_external_memory_android_hardware_buffer` (stock driver) |
| Present | `ASurfaceTransaction_setBuffer` (29), `..._setOnComplete` (29) gives the release fence; `setOnBufferRelease` preferred from API 36 |

Turnip cannot use the AHB extension in Termux's build unless u_gralloc is present (`tu_device.cc:213`;
Termux builds with Android detection disabled, patch `0000`) **[I]**. It does not need to: the
project's own probe took a linear dmabuf fd out of an AHB with `sendHandleToUnixSocket` (stride 4352
B at 1080 px), imported it in Termux Turnip as a LINEAR image, rendered, and the read-back matched
**[P]** `project-docs/active/linux-windows-wayland-2026-11-24.md`, "Route 2 probe". The fd is a
gralloc-allocated dma-heap/ION buffer, and Turnip imports it through
`kgsl_bo_init_dmabuf` (`tu_knl_kgsl.cc:434-446`) **[S]**.

Protocol: Wayland clients allocate, so server-provided buffers need an extension. Two shapes:
(a) a private `tl_buffer_pool` protocol: client asks for N buffers of WxH, host replies with a
dmabuf fd + stride per buffer; (b) reuse `linux-dmabuf` with a magic modifier and a socket fd, which
is what Termux:X11 does in X11 DRI3 (modifiers 1255-1257 and `loriePixmapFromFds`,
`xserver/InitOutput.c:1348-1395`) **[S]**; only the receiving end is in that repo, the Mesa sender
was not found **[I]**. Shape (a) is cleaner for Wayland and keeps the existing
`zwp_linux_explicit_synchronization_v1` for fences.

## 3. Native GPU drivers instead of virgl (Q3)

| Question | Answer |
|---|---|
| Does Termux have Turnip on KGSL? | Yes: Mesa builds `freedreno` with `kgsl` **[S]**; the launcher ships a Mesa add-on with its Turnip **[S]** `MesaWaylandOverlay.java` |
| Allocation | KGSL-private memory for normal buffers; **exportable** buffers come from dma-heap or ION, not KGSL (`tu_knl_kgsl.cc:295-316`) **[S]**. Needs `/dev/dma_heap/system` or `/dev/ion` openable by the app; unverified on pong SELinux, but the Turnip + `wl_shm`/dmabuf rounds already ran **[P]** (301 vs 194 vs 119 in glmark2) |
| Exports a dmabuf a compositor can import | Yes, `kgsl_bo_export_dmabuf` returns a dup of the heap fd **[S]** |
| Can SF show it? | Not directly (section 1). Either blit it on the GPU (B1), or flip the direction (B2) |
| Adreno 730 | Termux/Turnip support for 7xx exists; patch `0016` adds unofficial 710/720/722 **[S]**; 730 ran in the project's rounds **[P]**. No Adreno 730 blockers found. One report of a Blender freeze on 730 in Termux:X11 is unrelated to Wayland WSI **[I]** (search result, not read in full) |
| GL on top | Zink over Turnip. Today Zink hands frames over `wl_shm` (`LIBGL_KOPPER_DRI2=1`, `Linux_Environment.md:142`), a GPU-to-shm copy on the client side **[S]**. Zink via `wsi_wl` dmabuf would be a gain too **[I]** |

Stock (vendor) Adreno driver: dmabuf import absent in Vulkan and EGL, AHB import present **[P]**. So
the Android driver (Vortek-style wrappers, ANGLE) can only consume AHB-shaped buffers, which again
points at "host allocates".

## 4. What existing projects do (Q4)

| Project | What it does | Source |
|---|---|---|
| Termux:X11 | X server pixmaps and root can be AHBs; DRI3 `pixmap_from_fds` accepts magic modifiers that mean "AHB arrives on this socket". The renderer wraps an AHB as an EGLImage, samples it in GL, and swaps to the SurfaceView: one GPU compose pass, no CPU read. Completion is a CPU `eglClientWaitSync` on a plain fence (`renderer.cpp:958-977`), not a native fence. `ASurfaceTransaction_setBuffer` is used only for the cursor layer (`renderer.cpp:311`, fence -1) | **[S]** `lorie/src/main/cpp/lorie/{buffer.c,renderer.cpp,xserver/InitOutput.c}` |
| Winlator | No `AHardwareBuffer`/dmabuf use in the repo snapshot (grep over the tree); GPU goes through its own Vulkan/GL wrappers (`vortek/`) | **[S]** negative grep, not read in depth |
| virglrenderer Android | vtest, memfd resources, GL read-back (section 1). Nothing zero-copy upstream | **[S]** |
| Collabora (Turnip on Android CI) | Turnip handles `ANDROID_native_buffer` and AHB import at `vkBindImageMemory2`/`vkAllocateMemory` on gralloc platforms, i.e. the AOSP-integrated build; not the Termux build | **[S]** collabora.com blog "Mesa on Android..." |
| localdesktop, trierarch, anland-termux | Read by an earlier round, not re-read: smithay in an Android process; Turnip-in-process dmabuf presenter; Android-allocated buffers | **[P]** same project doc, References |

No project found that presents client buffers through `ASurfaceControl` with a Mesa client on KGSL;
this would be new work, not a port **[I]**.

## 5. Fences (Q5)

| Direction | Mechanism | Status |
|---|---|---|
| Turnip frame done (acquire) | `kgsl_syncobj_export` makes a sync_file from the KGSL timestamp (`IOCTL_KGSL_TIMESTAMP_EVENT`, `tu_knl_kgsl.cc:842, 1168-1195`) | **[S]**; tlstore Mesa sends it over `zwp_linux_explicit_synchronization_v1`; the host waits in `InFlight` (`acquire_fence.rs`) **[P]** |
| Plain KGSL dmabuf | No fence in the buffer; kernels before 6.1 lack `DMA_BUF_IOCTL_EXPORT_SYNC_FILE` | **[P]** `acquire_fence.rs` header |
| GLES producer (virgl server) | `EGL_ANDROID_native_fence_sync` (`eglCreateSyncKHR(EGL_SYNC_NATIVE_FENCE_ANDROID)` + `eglDupNativeFenceFDANDROID`) gives a sync_file the host can pass as `setBuffer`'s fence | **[I]** extension, widely used by Android's own stack; unconfirmed on pong |
| Release (host to client) | Transaction completion fence (`own_layer.rs` already hands it to the next write); needs forwarding to the client as the release object | **[P]** for the host half; protocol half **[I]** |

With an acquire fence per commit, the settle read (hash compare, second read) has nothing left to
do: `acquire_fence.rs` says a fenced commit "needs no settle reads" **[P]**.

## 6. Routes

| Route | Removes | Needs | Risk | Smallest spike |
|---|---|---|---|---|
| **B2. Host-owned AHB swapchain for Turnip/Zink** (client renders into host AHBs; host `setBuffer` + fence) | CPU read, settle read, copy into layer, and the Zink `wl_shm` copy | Mesa `wsi_wl` (and EGL wayland for Zink) patch in tlstore; `tl_buffer_pool` protocol; host: keep per-client AHB pool, hand fds out, show with fences; API 31 for the layer path; public NDK only | Medium. Gralloc stride/UBWC for the chosen usage (use CPU-capable usage to force linear); Turnip LINEAR import via KGSL already proven **[P]**; release-fence plumbing; resize and many buffers' memory | Extend `exp/wayland-ahb`: a hand-written Vulkan client (vkcube-like) gets 4 AHB fds from the host, renders, sends a sync_file; host does `setBuffer`. Measure host CPU (target near 0), frames/s at 120 Hz, damage latency, memory |
| B1. In-process Turnip blit (bundled Turnip, libadrenotools, import client dmabufs, GPU blit to a swapchain) | CPU read and settle read; keeps a GPU copy | 13.9 MB driver, `useLegacyPackaging`, no client change | Medium, already prototyped **[P]**: 118 frames/s direct, 26 % of a core against 57 % for the copy | Done on `exp/wayland-turnip`; only needs revisiting if B2's Mesa patch is refused |
| A. virgl to host AHB (virgl server renders into AHB-backed EGLImages; handle plus native fence sent to the compositor) | CPU read, settle, layer copy | Patch Mesa vtest winsys (present sends an AHB handle instead of shm), virglrenderer vtest server (GPU blit of the resource into an AHB, `eglDupNativeFenceFD`), a socket from the vtest client to the compositor or tunneling through the Wayland socket | High: two upstream-divergent trees, Android-EGL behaviours, still a GPU blit per frame | Server-only: in `virgl_test_server_android`, blit one frame into an AHB EGLImage, send handle + fence, and have a test host show it. If that works, the Mesa half is a day-scale extension **[I]** |
| C. Wrap client dmabufs as AHBs | everything | `AHardwareBuffer_createFromHandle` (LL-NDK) or gralloc private ABI | Not viable: not public NDK, vendor handle format, stock driver cannot import dmabufs **[S][P]** | none |
| D. Keep CPU copy, shrink it | part of the read | Dirty-rect reads, hash sampling already done | Low, lower ceiling | none; already partly shipped (`content_hash` step) |

### Does one path cover all app families? (**[I]** throughout)

| App | Likely buffer path | Covered by B2? |
|---|---|---|
| es2gears, GTK GL, Firefox (WebRender via Mesa GL or Vulkan) | Mesa EGL/Zink on Turnip | Yes, if the EGL Wayland platform is patched as well as `wsi_wl` |
| GPUI / herdr-app (wgpu Vulkan) | Turnip through `wsi_wl` | Yes: the Mesa WSI patch is the only change |
| Chromium / Electron (Ozone Wayland) | Allocates its own dmabufs through GBM and needs a render node; Termux has none, hence software (`--disable-gpu` already used under virgl, `X11LinuxAppRunner.java:1771`) | No. Needs a GBM shim that returns host-pool buffers, or stays on software. Separate decision |
| X11 apps | Xwayland, `wl_shm`/glamor | Not unless Xwayland's glamor is given the same buffers |

So the common choke point is Mesa's WSI layer for the Vulkan/GL-on-Turnip families; Chromium-family
apps are the exception to plan separately.

## Ranking

1. **Spike now (cheap): identify the dmabuf exporter on pong.** Settles what "virgl `kind=dmabuf`"
   is and therefore which route the per-app fixes would land on.
2. **Pursue B2 (spike first, then build).** Only route that removes all three costs with public
   APIs, fits the phone that is actually Adreno, and fixes Vulkan apps (GPUI) and Zink GL with one
   Mesa patch instead of per-app flags. The spike is small because the AHB-to-Turnip import and the
   fence path are already proven separately.
3. **Spike A only if virgl must stay first-class** (Mali phones, apps that must use virgl). Do the
   server-side-only spike before committing; do not start the Mesa half until it passes.
4. **Keep B1 as the fallback** if the Mesa WSI patch is unwelcome or gralloc layouts misbehave.
5. **Not viable: C** (wrap foreign dmabufs).

## Open questions only the phone can answer

1. What exports the dmabufs of es2gears under virgl (`fdinfo exp_name`)? Is it memfd/udmabuf?
2. Is `/dev/dma_heap/system` (or `/dev/ion`) openable from a proot client on pong's SELinux policy
   under Android 14/15? (Turnip's exportable allocations depend on it.)
3. Does the gralloc buffer for `GPU_COLOR_OUTPUT | COMPOSER_OVERLAY` stay linear on Adreno 730, and
   does the Turnip LINEAR import accept its stride at all sizes (including the 4352 B at 1080 px
   case and odd widths)?
4. Can SF direct-scan or compose a host-AHB layer at 120 Hz with no GPU copy by the client,
   with four buffers enough (three ran dry in the layer spike **[P]**)?
5. Does the KGSL timestamp sync_file signal at GPU completion (not submit), so a fenced commit is
   truly safe to show? (Today's explicit-sync rounds suggest yes; no stress run.)
6. Does `EGL_ANDROID_native_fence_sync` work in `virgl_test_server_android`'s Android EGL context
   (needed for route A only)?
7. Memory: four full-size AHBs per Linux window, per client, never freed while the app runs;
   how does that fit `FrameBudget`-style bounds for a full-screen window at 120 Hz?

## Device check, pong, 2026-12-17 (measured)

The compositor's `toplevel N: kind=` log line and the exporter (`exp_name` in
`/proc/<:linuxwindows pid>/fdinfo`) of every dmabuf it held, per client and driver setup. Pong's
shells set `MESA_VK_WSI_DEBUG=sw` (`etc/termux-launcher/environment`).

| Client and setup | Buffers the compositor receives | Exporter |
|---|---|---|
| es2gears, virgl (`GALLIUM_DRIVER=virpipe`) | `shm` | none |
| es2gears, Zink on the add-on's Turnip, `sw` set | `shm` | none |
| es2gears, Zink on the add-on's Turnip, `sw` unset | `shm` | none |
| vkcube, the add-on's Turnip, `sw` set | `dmabuf`, linear (modifier 0) | `system` (dma-heap), 4 buffers |
| vkcube, the add-on's Turnip, `sw` unset | `dmabuf`, linear | `system` (dma-heap), 4 buffers |

The 14 `qcom,system` buffers in every row are the compositor's own layer pools (gralloc).

What this settles:

- **Open question 1 (what exports the dmabufs):** under virgl the frames are not dmabufs at all;
  they arrive as `wl_shm`. The earlier `kind=dmabuf` for es2gears was not virgl. Only Turnip's own
  Vulkan swapchain hands dmabufs, allocated from the standard `system` dma-heap, which Termux can
  open (proot not checked).
- **Zink GL presents through `wl_shm`** (corrected in "M2 on pong" below: only without
  `LIBGL_KOPPER_DRI2=1`) even with `sw` unset, so GL apps on Zink pay a CPU copy on
  the client side before the compositor's; the host-owned swapchain would remove both.
- Turnip reports the GPU as "Adreno (TM) 725" (driver 26.3.1) on this Adreno 730 phone.

## M2 on pong, 2026-12-17 (measured)

Launcher `feat/host-buffers` ab80aba2b (debug), the `mesa-wayland-egl` add-on at 26.3.1+tl.3 in a
test directory, clients started over `ssh termux` with `MESA_VK_WSI_DEBUG` unset and, for GL,
`LIBGL_KOPPER_DRI2=1 MESA_LOADER_DRIVER_OVERRIDE=zink`.

| Check | Result |
|---|---|
| Sizes | vkcube 500x500, 255x275 (odd width), 255x431 after a resize; glmark2 800x600 and 2400x2400; the test client 255x275: all `kind=lent` |
| Picture | Test client red left, blue right, white bar; vkcube's texture and glmark2's scene as on the copy path |
| Copies | 534 `Wl.postLent` in 6 s (90 Hz), no `Wl.copy`; no `query` slices in the host (window-size cache) |
| Screenshots | About 15 with a lent window on its layer; `surfaceflinger` pid unchanged |
| Motion | Keyboard down and up, Overview open and closed: no blank or stale frame in the recordings |
| Pacing | glmark2 122 fps lent at 120 Hz, 273 fps with `TL_NO_HOST_BUFFERS=1` |
| Leaks | 10 open and close cycles, resizes and two budget runs: the host back to 0 dma-buf fds and 131 fds |
| Budget | Two 2400x2400 windows: `no 2400x2400 buffer (budget)`, the second part lent, drawn, one promotion |

Host CPU from the spike's round 3 and M3 runs on the same phone, the same day (`/proc/<pid>/stat`
over 6 s, phone clocks low): vkcube lent 27 % of a core against 32 % on the copy path, host work
per frame 1.98 ms against 2.56 ms; es2gears on Zink lent 26 % against 32 %.

Notes:

- `dumpsys meminfo` reports 0 Graphics for `:linuxwindows` even with 18 buffers lent: count its
  `dmabuf` fds and their `fdinfo` sizes instead.
- A part-lent swapchain logged a `kind=` line every frame (495 in 10 s); fixed to once per kind.
- Frames over the window's size limit (a 2900 px glmark2) never post lent: they are read through
  the lock and copied, about 12 ms a host tick, 1.9 ms of it gralloc's `CleanBuffer` per unlock.
- The `es2gears` rows of the table above presented through `wl_shm` because they ran without
  `LIBGL_KOPPER_DRI2=1`; with it (what the launcher gives an Adreno-driver app) Zink presents
  through Turnip's WSI and is lent.
- Not this change: a second Linux window opened on its own page shows only the wallpaper when on
  its layer, also with lending off for both windows.
- `tl-gl-check` (add-on build after +tl.4) on pong (Adreno 730): promoted to its own layer, 2143 lent
  frames in 25 s, the picture exact on the layer. It sets an opaque region because a window whose
  buffer has alpha and sets none is never promoted (`not promoted: opaque`) and so stays copied.
- Firefox 162 (`MOZ_ENABLE_WAYLAND=1`, Adreno driver env, test add-on) gets lent buffers
  (1038x554, stride 4352) and draws right, but stays copied: "view of 2 surfaces", not opaque. No
  battery gain from lending for Firefox today.
- Firefox over `ssh termux` fails with "Couldn't load XPCOM" because sshd runs in the `runas_app`
  SELinux domain, where termux-exec starts programs through `linker64` and Firefox cannot find
  its libraries; `TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable` fixes it. Not a package fault.
- Firefox, mousepad and gtk3-demo should no longer stay copied: ADR 0062 asks opacity of the shown
  rectangle with corners allowed and shows a covering lent surface with a crop (not yet seen on a phone).
