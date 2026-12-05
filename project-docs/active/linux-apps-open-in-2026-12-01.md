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

## Run through X11 (built, feat/linux-run-through-x11)

Inside Windows a program runs natively or through Xwayland, and picks by itself. Xwayland costs
about a quarter of a core more, and some programs only work through it (Chromium lost its
connection natively before the smithay patch).

- A per-app row **Run through X11**: Automatic, On, Off, directly under Opens in. Automatic is
  today's environment, except for a program on a small built-in list, which gets On's. On and
  Off are the user's word and always win over the list.
- It reaches programs the launcher starts, not ones started from a shell.
- The row is on an ordinary app's page (not a desktop, not a Wayland desktop) and shows only
  while the app's effective Opens in is Windows; its value is kept while it is hidden. Apps in a
  proot-distro container carry the same lines through the login's `-e` list.
- Code: `LinuxAppX11Route` (values, list, lines), stored by `X11AppSettingsStore.viaX11`, applied
  in `X11LinuxAppRunner.launchOnWayland` and `LinuxWindowsProot.env`.
- The lines per route (the GPU lines stay last):
  - Automatic: `LinuxWindowsEnv.forClient`, unchanged (`GDK_BACKEND=wayland,x11`,
    `QT_QPA_PLATFORM=wayland;xcb`).
  - On: `DISPLAY=:n`, then `X11AppLaunchEnv.X11_DISPLAY_ONLY` (empty `WAYLAND_DISPLAY`,
    `GDK_BACKEND=x11`, `QT_QPA_PLATFORM=xcb`, `SDL_VIDEODRIVER=x11`, `MOZ_ENABLE_WAYLAND=0`), and
    `ELECTRON_OZONE_PLATFORM_HINT=x11`. With no Xwayland display it falls back to Automatic's
    lines and logs one line.
  - Off: `WAYLAND_DISPLAY=<socket>`, `DISPLAY=:n` (helpers still need it), `GDK_BACKEND=wayland`,
    `QT_QPA_PLATFORM=wayland`, `MOZ_ENABLE_WAYLAND=1`, `ELECTRON_OZONE_PLATFORM_HINT=wayland`.
    `SDL_VIDEODRIVER` stays unset: older SDL reads it as one name, so a list fails.
- Carried by the command too: for an Electron program (the list below) or a Chromium-family browser
  (chromium, chromium-browser, google-chrome, google-chrome-stable, brave, brave-browser, vivaldi,
  vivaldi-stable, microsoft-edge), On and Off put `--ozone-platform=x11` or `=wayland` right after
  the program word and drop any `--ozone-platform=` or `--ozone-platform-hint=` the Exec holds
  (newer Electron ignores the environment hint and an explicit flag beats it). Automatic, and an
  On that fell back for lack of Xwayland, leave the command as it is. So Chromium with Off opens
  natively, and with On or Automatic through X11.
- The built-in list (by executable name, basename, case-insensitive, after any `env` wrapper, absolute or not, and its options): electron, code, code-oss,
  codium, vscodium, discord, obsidian, signal-desktop, element-desktop, slack, and the Chromium
  family named above. Chromium opens natively since the smithay patch, but the developer put it on
  the list on 2026-12-04 for speed: on pong, in the same tile, two rounds of 20 s each, it showed
  52 frames a second at 2.6 cores through Xwayland against 37 at 3.0 natively.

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
