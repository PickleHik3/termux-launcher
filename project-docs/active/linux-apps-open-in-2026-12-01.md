# How Linux apps open: decisions of 2026-12-01

Decided by the developer after the Linux windows measurement round
([results](../../docs/research/linux-window-optimisation-2026-12-01.md)). The welcome flow for the
Terl desktop pre-release is a separate design that picks these up; it has to serve people who use
the app as a terminal only, as a terminal with a display, and as a full desktop home.

## The choice and its wording

- Settings › Linux apps: **Linux apps open in**, with **Windows** (Wayland Display beneath) and
  **Single screen** (X11 Display beneath). The per-app row is **Opens in**: Default, Windows,
  Single screen. Built 2026-12-01.
- "Tiling" is not used: without the Terl desktop a Linux window is an ordinary Workspace window.
- Single screen stays the stored default. Windows becomes the pre-selected choice in the welcome
  flow only when all four gates hold:
  1. No clipped windows: a frame larger than the limit is shown whole (today the compositor shows
     its top-left part, so an oversized GTK window and a desktop session lose their right edge).
  2. Every graphics profile (Adreno driver, Phone's OpenGL, Phone's Vulkan, Software) opens a GL
     program and a browser in a window, natively and through Xwayland.
  3. The same run passes on a second phone that is not pong and not Adreno, on a release build.
  4. The per-app fallback below has shipped.

## Run through X11 (not built)

Inside Windows a program runs natively or through Xwayland, and picks by itself. Xwayland costs
about a quarter of a core more, and some programs only work through it (Chromium loses its
connection natively).

- A per-app row **Run through X11**: Automatic, On, Off. Automatic follows the program and a small
  built-in list of programs known to need Xwayland (Chromium and Electron apps to start). On and
  Off are the user's word and always win over the list.
- It reaches programs the launcher starts, not ones started from a shell.

## Performance decisions of the same day

- Turnip clients present through shared memory (`MESA_VK_WSI_DEBUG=sw`), for the Adreno driver
  profile only. This replaces the dmabuf presentation choice in
  [the Wayland Display plan](linux-windows-wayland-2026-11-24.md) for that profile; the other
  profiles are unchanged until they are measured.
- A Linux window that fills a rounded glass tile stays on its `TextureView`; only a window that
  clears the tile's corners may be promoted to its own layer (behind the debug switch
  `debug_linux_window_surface_view`, off).
- A promoted tile stays promoted under a Terl float.
- Dropped for no measured gain: the compositor thread's priority and the frame-rate request.

## Owed

The clipped right edge; the run over the other graphics profiles; a look at promotion by hand
(swipes, Overview, keyboard, tile moves) and at tearing; Chromium's native connection drop; input
latency.
