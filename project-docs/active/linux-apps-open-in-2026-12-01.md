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

## Found on 2026-12-01, after these decisions

- Chromium's native connection drop was the compositor's doing: smithay dropped a client that
  destroyed its window icon and then the icon's buffer in one flush, which the protocol allows
  (patch `smithay-0.7.0-toplevel-icon-destroy.patch`). With the patch Chromium opens natively on
  pong and draws. So the built-in list for **Run through X11** no longer needs Chromium for that
  reason; whether it stays on the list is a speed question (one round on pong: 23 posts a second
  natively in a full tile against 52 through Xwayland in a 1040x780 window, not the same size).
- Graphics profiles on pong, one round each: under Phone's OpenGL (virgl) and under Software, an
  X11 GL program, a native GL program, a GTK app on both routes, Chromium through Xwayland and
  Firefox natively all opened and drew. Not run per profile: Chromium natively, Firefox through
  Xwayland. Phone's Vulkan is not installed on pong and the app marks pong's driver too old for
  it, so it waits for the second phone. The Software and second virgl runs had a stray Chromium
  window open, so their rates are not clean.
- The "over the limit" warning for a native GTK window is its first frame, drawn before it
  answered the tile's size; a screenshot shows the window whole afterwards. The limit did compare
  an integer-scale buffer with the unscaled screen, which is fixed with a test, but pong (scale
  2) does not reach that case, so the fix is unseen on a phone.

## Owed

A look at promotion by hand (swipes, Overview, keyboard, tile moves) and at tearing; input
latency; whether a desktop session's first frame is the only one cut; Phone's Vulkan and a
second phone.
