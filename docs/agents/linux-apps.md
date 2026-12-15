# Linux apps: what the code does not tell you

Read this before proposing or briefing work on Linux GUI apps, either display, sound for Linux
programs, or proot-distro containers. It holds only what was measured or decided and cannot be
found by reading one file. The design is in
[`project-docs/active/linux-windows-wayland-2026-11-24.md`](../../project-docs/active/linux-windows-wayland-2026-11-24.md).

## Where each part lives

| Part | Code |
|---|---|
| The catalogue of Linux apps, set-up, launching, X11 Display | `app/src/main/java/com/termux/app/x11/` (`LinuxAppCatalog`, `GuiAppsSetup`, `ProotDistro`, `X11LinuxAppRunner`) |
| Wayland Display: the screen, the runner, the socket, scale, clients' environment | `app/src/main/java/com/termux/app/wayland/` |
| The compositor | `wayland-host/` (Rust; local patches in `wayland-host/UPSTREAM.md`) |
| Sound for Linux programs | `app/src/main/java/com/termux/app/sound/` |
| Per-app settings (opens in, run through X11, graphics, scale, hide) | `X11AppSettingsStore`, `X11AppPreferencesFragment`; Run through X11 is `wayland/LinuxAppX11Route` |

## Sound is already findable without variables

The launcher runs its own PulseAudio and writes a client drop-in
(`$PREFIX/etc/pulse/client.conf.d/termux-launcher.conf`) at every server start, so any shell
reaches it. Each distro gets a matching drop-in pointing at `127.0.0.1:4713` with a copy of the
cookie, which also works in an isolated login. Read `SoundFiles` before proposing sound work.
Termux's PulseAudio has no `module-x11-publish`; PipeWire is not used.

Termux's `module-aaudio-sink` deadlocks when the sink suspends after a pause (5 s idle), and the
server stops answering until the launcher next restarts it. tlstore's `pulse-aaudio-sink` item
holds the fixed module (`recipes/cross/build-pulse-aaudio-sink.sh` there); `SoundOverlay` uses it
while its `PULSEAUDIO_VERSION` names the installed release, through the server's module search
path (PulseAudio finds a module's entry points by its file name, so it cannot be loaded by path).
A fixed module that will not load falls back to Termux's, then to OpenSL ES. Linux-app setup
installs the item; an existing install needs `tlstore install pulse-aaudio-sink` once.

## proot-distro behaves differently from its help text

Measured on 5.10.3. Check the tool, not `--help`:

- A default login binds the whole Termux prefix at its own path, so a socket or file under
  `$PREFIX` has the same path inside a container.
- `/tmp` and `/tmp/.X11-unix` are the host's only with `--shared-tmp` or `--shared-x11`.
- A login starts from a clean environment: variables do not survive it. What a hand-opened shell
  needs comes from files the launcher writes into the container (`/etc/profile.d`, the pulse
  drop-in). fish does not read `profile.d`.
- Containers get no GPU variables and no prefix library path: the prefix's libraries are bionic.

## Package state: apt and pacman

Pong's Termux is pacman-based: there is no `$PREFIX/var/lib/dpkg/status`, and the same package
carries a different revision than under apt (`mesa 26.3.1-0` against `26.3.1-1`). Decide
"installed" from a binary or data path where possible; where a version is needed, read both
databases and compare the upstream release only (`MesaWaylandOverlay`).

## The display's address

- The socket is `$PREFIX/tmp/wayland-0`, owned by the launcher from process start while Wayland
  Display is chosen; the compositor starts on the first connection and its process exits after
  30 s with no window.
- `XDG_RUNTIME_DIR` defaults to the prefix's tmp folder in every shell (ADR 0036). Every shell's
  variables live in one file, `etc/termux-launcher/environment` (`ShellEnvironment`, written by
  `ShellEnvironmentFiles`), read through `etc/profile.d/termux-launcher-env.sh` (bash, zsh, sh) and
  `etc/fish/conf.d/termux-launcher-env.fish`, then the user's `~/.config/environment.d/*.conf`; the
  scripts the launcher starts itself begin with `RuntimeFolderProfile.prefixLaunchBlock`. A line of
  the launcher's fills in only when empty; a value the user exports stays. Do not
  give any group of shells another value: that split Herdr (a second, empty core). A container's
  login shell gets a private folder of its own from the same-named file in its `etc/profile.d`,
  and a container desktop is started with that folder.
- `DISPLAY` exists only while an X server runs. The shared Xwayland takes the lowest free number.
- Every variable, user-facing, is in `docs/en/Linux_Environment.md`; a new one goes there (and the
  Environment page) in the same change.
- Frame fences: the host offers `zwp_linux_explicit_synchronization_v1`
  (`wayland-host/src/android/acquire_fence.rs`, `wayland-host/src/in_flight.rs`); only the Mesa add-on's Turnip sends
  one (tlstore patch `0002`, ICD at `opt/tl-mesa-wayland/share/vulkan/icd.d`), and only drawer
  launches use it (`LinuxWindowsEnv.withMesaOverlay`). Check a client with `WAYLAND_DEBUG=client`:
  `set_acquire_fence` per commit. Zink GL never sends one (EGL's shm path).

## Things that start late

After the launcher restarts in the background, the sound server and the files written into
distros come up when the home screen is next shown. A check run over ssh before that sees
"connection refused" and missing files; show the home screen first.

## Checking on a device

Open a Linux app for a check with `launcherctl`, not through the drawer (see "The app drawer's
search" in [device-map.md](device-map.md)): `ssh termux launcherctl linux-apps` lists
`id<TAB>name<TAB>source[<TAB>desktop]`, and `ssh termux launcherctl linux-app open <id>` opens
one as a drawer tap does (display choice, second tap raising the window). It needs the home screen
shown since the launcher started. Install with `scripts/pong-install.sh`.
