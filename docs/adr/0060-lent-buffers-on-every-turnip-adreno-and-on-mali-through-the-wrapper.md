---
status: accepted (the developer, 2026-12-17)
date: 2026-12-17
---

# 0060. Lent buffers on every Turnip Adreno, and on Mali through the wrapper

Builds on ADR 0059; measurements in
`docs/research/gpu-buffers-zero-copy-2026-12-17.md` (section "M2 on pong").

## Context

ADR 0059 lets a Linux app draw into buffers the `:linuxwindows` host lends, so a window on its own
layer shows them with no copy. It works through tlstore's `mesa-wayland-egl` add-on (Turnip with
`0003-mesa-vulkan-wsi-wayland-host-buffers.patch`), and was checked on one phone, an Adreno 730
(pong): Vulkan apps and OpenGL on Zink both lent; in the spike's runs the host took about 27 % of
a core for vkcube and 26 % for es2gears where the copy path took 32 %, and the app is paced by the
display instead of drawing frames nobody sees.

Two things limit who gets it:

- **Adreno.** The patch is in Mesa's common Wayland WSI, not in Turnip's code for one GPU, so it
  applies to every Adreno Turnip drives (6xx, 7xx, 8xx). What differs per phone is the hardware
  buffer gralloc gives the host and whether Turnip writes it correctly. The host asks for
  `GPU_COLOR_OUTPUT | GPU_SAMPLED_IMAGE | COMPOSER_OVERLAY | CPU_READ_RARELY`; the CPU usage is
  what normally keeps Qualcomm's gralloc from compressing it (UBWC), which Turnip's linear blit
  would garble **[I]**, unverified outside pong.
- **Mali and other non-Adreno GPUs.** On these phones the page ranks **Phone's OpenGL,
  compatible** (`virgl-angle`) first and offers **Phone's Vulkan** (`vulkan-wrapper`) second where
  the phone has a Vulkan driver. Lending can only come through the second:
  `vulkan-wrapper-android` 25.0.0-3, a Mesa fork that wraps the phone's own
  Vulkan driver, downloaded from termux-desktop's releases by `x11-gpu-setup.sh
  --install-wrapper`. Because it is Mesa, its WSI is the one the patch changes. But the vendor
  driver underneath cannot import a dma-buf (stock drivers take an `AHardwareBuffer` through
  `VK_ANDROID_external_memory_android_hardware_buffer`; checked on pong's stock Adreno driver,
  assumed for Mali), and the host lends a dma-buf fd. Today a Mali frame is presented with
  `MESA_VK_WSI_DEBUG=blit`, so it is likely read back by the CPU in the app and again in the host
  **[I]**, unmeasured: we have no Mali phone. Mali phones outnumber flagships like pong among the
  launcher's users, so the saving matters more there.

## Decision

- **Adreno: on for every Turnip Adreno, proven per phone.** No model list. The GPU benchmark's
  windowed pass checks, on the phone itself, that the **Adreno driver** profile's frames reach the
  screen with no copy (frames the host posts with `Wl.postLent`, counted per window and read
  through the launcher; not the log, whose `kind=lent` line is written once per window, by its
  first lent frame, which is copied while the window waits to be promoted) and look right, and
  only then does the Graphics acceleration page recommend it as the battery choice. A phone that fails keeps the copy path, as every refusal in ADR 0059 already
  does; nothing needs turning off.
- **Mali: tlstore builds the wrapper.** tlstore builds `vulkan-wrapper-android` from source on
  the same Mesa as the add-on (26.3.1) with the WSI patch, and the wrapper imports a lent buffer
  into the phone's driver as an `AHardwareBuffer`. For that the host also hands over the hardware
  buffer itself (`AHardwareBuffer_sendHandleToUnixSocket`, public since API 26), next to the
  dma-buf it lends today: a second version of `tl_buffer_pool_v1`. The launcher installs
  tlstore's wrapper instead of termux-desktop's, and gives **Phone's Vulkan** apps what it gives
  **Adreno driver** apps today: the add-on overlay (`X11LinuxAppRunner.waylandAppEnv` applies it
  only for `turnip-zink`) and `LIBGL_KOPPER_DRI2=1` (`LinuxWindowsEnv.gpuEnv`, the same), so
  OpenGL apps on the wrapper present through its WSI. It is recommended only after a tester's Mali phone
  has run the same per-phone check; we have no Mali device of our own.
- **The settings page recommends the two lent paths.** On a phone where the benchmark proved one,
  the Graphics acceleration page marks it as the choice that is better for battery life, with one
  short line saying so. Where neither is proven, the page is as today.
- **Docs.** The user page (`docs/en/X11_Display.md`, GPU acceleration) says which choice is better
  for battery and on which phones; the agent docs (`docs/agents/linux-apps.md`, this ADR, the
  research note) are kept exact as each step lands.

## Consequences

- The benchmark gains a check: frames shown with no copy and a correct picture, both read
  through the launcher, since the script cannot read the host's log. It must not judge the lent
  run by score: the windowed pass fails a profile under twice software's windowed score
  (`window_fails`), and a lent window is held to the refresh rate while software is not, so on a
  60 Hz phone the pass meant to prove the lent path could fail it.
- The Adreno battery path needs four things on the phone: Android 12 or later (own layers need
  API 31, `LinuxLayerPolicy.MIN_SDK`; below it a lent buffer is read and copied like any other),
  the Wayland Display (**Windows**), the **Adreno driver** profile and the `mesa-wayland-egl`
  add-on at 26.3.1+tl.4 or later. The page says which one is missing.
- We own a wrapper build: its Mesa follows the add-on's, and a Mesa upgrade rebuilds both.
- Mali lending waits on a tester for every round; until then Mali phones keep the copy path and
  the page recommends nothing new to them.
- Apps opened from the drawer under the Adreno driver get `MESA_VK_WSI_DEBUG=sw`; the add-on is
  meant to ignore it under the Wayland Display, but a drawer-launched app on the lent path is
  not yet checked on a phone (all lent runs so far unset it).
