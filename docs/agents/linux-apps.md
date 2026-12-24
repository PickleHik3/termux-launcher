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

Most desktops and browsers in Termux's repositories pull `pulseaudio` in (`xfce4` through
`libcanberra`). The launcher starts its server when that install lands (`ServerArrival`), because
the terminal it was typed in has no `PULSE_SERVER` and any client there would autospawn Termux's own.

Termux's `module-aaudio-sink` deadlocks when the sink suspends after a pause (5 s idle), and the
server stops answering until the launcher next restarts it. tlstore's `pulse-aaudio-sink` item
holds the fixed module (`recipes/cross/build-pulse-aaudio-sink.sh` there); `SoundOverlay` uses it
while its `PULSEAUDIO_VERSION` names the installed release, through the server's module search
path (PulseAudio finds a module's entry points by its file name, so it cannot be loaded by path).
A fixed module that will not load falls back to Termux's, then to OpenSL ES. Linux-app setup
installs the item, and `SoundAddOn` installs it for any other server that runs without it (Termux
edition, when the store's copy fits; a server with nothing streaming restarts to use it).
`$PREFIX/var/lib/termux-launcher/sound/had-pulse-aaudio-sink` marks that it was here once, so one
the user removes stays removed; delete the marker to test the install again.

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
- The primary selection (select, middle-click to paste) crosses between Wayland and X11 clients
  only, never to Android's clipboard.
- A window of several surfaces (subsurfaces, an open menu) is composed, and a frame draws only what
  changed since the last one (`wayland-host/src/tree_damage.rs`); one that changes nothing is not
  posted. `tlwayland-testclient --tree` opens such a window with everything moving, `--tree caret`
  or `--tree menu` with one small change at a time, `--tree alone` the same window with nothing over
  it; a pixel left stale on it is a host bug.
- Both displays keep changes that lie apart as separate rectangles, up to eight (Wayland Display
  `wayland-host/src/region.rs`, X11 Display `damage.h` in `ci/x11-patch/0006-*`), so a panel clock
  and a caret cost their own pixels. X11 Display needs the driver's buffer ages for that: the
  emulators' own driver gives none and draws whole frames, ANGLE does
  (`settings put global angle_gl_driver_selection_pkgs com.termux` and `..._values angle`; on
  `omen`, as `emu` has no Vulkan and the app then dies at start). A stale pixel after a pointer
  moved or a window closed is that code's bug.
- An emulator cannot show what a Wayland frame costs. Its graphics driver copies the whole buffer from
  the machine it runs on at each lock: on `emu` (2026-12-23) one counter changing in a corner of XFCE
  kept the compositor process at 90 % of a core, 97 % of it in the driver's pipe `read`, the same
  before and after the separate rectangles. Time the copy alone on a build machine, and whole frames
  on a phone.
- `AHardwareBuffer_lock` and `_unlock` walk the CPU's caches over the whole buffer, once per device
  that has it mapped: 3 to 3.7 ms a frame for 1080x2218 on pong, whatever changed. A program that
  times them on a buffer no GPU has imported sees 0.2 ms. Both displays keep the buffer locked and clean
  the written lines themselves (`wayland-host/src/flush.rs`, `LorieBuffer_flush` in
  `ci/x11-patch/0007-*`): 0.02 ms for a clock. That needs 64-bit ARM and a dma-buf mapping; elsewhere
  the whole buffer is locked for each frame (`logcat -s TLWayland`: `layer: flushes only the lines it
  writes` or `layer: locks a whole buffer for each frame`). Pixels that show old content until
  something else moves are this code's bug.
- What a full-screen window costs the launcher, on pong with one line changing 25 times a second
  (2026-12-23, `simpleperf stat -e instructions` and `/proc/PID/stat` over 15 s): on its view 421
  million instructions and 479 ms of processor time a second, on its layer 1.7 million and 8 ms, which is the
  launcher at rest; 470 mA against 366 mA. What is left is Android's: SurfaceFlinger takes about 200 ms a
  second for 25 frames, the same with every layer composed by the display hardware and the
  screen effect off. Processor time for the same work differs by several times with the clock the core runs
  at: compare instructions.
- XFCE's window manager joins what changed into one rectangle before it repaints: two counters in
  opposite corners redraw 901x1863 pixels on either display, 15 times the work of two beside each
  other. The server is told of one repaint, so neither display can split it.
- A GPU app on X11 Display is copied by the processor. Turnip hands the server dma-bufs, and only
  Android's own buffers take the GPU copy (`logcat -s LorieNative`: `0/449 present copies offloaded to
  GPU`). es2gears over the whole screen on pong at 90 frames a second (2026-12-23): 996 million
  instructions a second in the server under XFCE's compositor, 374 with it off, and 113 with the frame
  shown as it is, which is the floor. Dead ends: the phone's driver has no dma-buf import and refuses a
  foreign one as an opaque fd (`GL_EXT_memory_object_fd` 0x501, Vulkan `INVALID_EXTERNAL_HANDLE`);
  letting `loriePresentFlip` through for such a buffer moves the copy into the launcher (51 to 1174
  million). What is left is what Wayland Display does (ADR 0059): the server lends buffers through DRI3 and
  Mesa's X11 swapchain draws into them, a change in tlstore's Mesa add-on too.
- A shm buffer goes back to its app as soon as it is copied, on the same tick and before the frame
  callback (`Paced::give_back`); the host still reads it for a repaint, and copies the next commit
  whole after one. Held until the next commit instead, GTK 3 makes a new buffer and copies the old
  picture into it for every frame: a blinking caret cost six times the processor time on pong. A
  window with a popup or subsurface keeps its buffer, since each of their frames reads it again.
- A window on its view is locked whole and drawn where the buffer it got back is behind
  (`wayland-host/src/buffer_age.rs`): the platform's partial lock copies the rest of the frame every
  time (5.4 ms for a caret in a 1038x1798 window on pong, 0.33 ms this way). A phone whose buffers
  have no row padding draws every such frame whole.
- Pointer looks: a client's `wp_cursor_shape_v1` name becomes Android's pointer icon on the
  window's view (`wayland-host/src/cursor.rs`); a cursor picture of the app's own (Xwayland, old
  toolkits) shows the arrow, and the Trackpad mode's drawn pointer ignores both. Check without an
  app: `wayland-host/target/<triple>/release/tlwayland-testclient --cursor text` (or `--globals`
  to list what the host offers), a mouse click over it (`input mouse tap X Y`: a button-less
  injected move never reaches the view), then `logcat -s TLWayland` shows
  `pointer: window N shows icon 1008`.

## An app wider than its tile

An app tells the host the least size it can draw itself at (`xdg_toplevel.set_min_size`, X11's
`WM_NORMAL_HINTS`), and the launcher hears it before the window is announced (`onWindowLeastSize`).
Placement keeps such an app out of a half it does not fit (`Windows.Metrics.withLeast`). In a tile that
is smaller all the same, a Wayland app draws at a finer scale, down to 1 (`LinuxWindowRow.fitScale`);
what is still missing, and all of it for an X11 app, is made up by a view laid out bigger than the
tile and shown smaller, the same on both axes (`fitFrame`). That view stays within the longest frame the
host puts in a window (`MAX_FRAME_SIDE`), so in a very thin tile the app stands in the middle and does not
fill it; `frame WxH is over the limit` in the log means it was cut all the same. The limit is met sooner
when another window draws at 2 or 3, since GTK 3 follows the output's scale and that is the last window's
told one. A dialog is cut to its parent's tile but not under its least size
(`geometry::kept_size`). An app that looks squeezed on one axis drew
itself bigger than it was told without saying it needs to.

## Own layers (ADR 0058)

A Linux window at rest, an app's or a whole desktop's, stands on its own layer; in motion it is on
its `TextureView`, where the launcher draws it again for every frame. Read the
log with `logcat -s TLWayland`: `layer: own layers on, budget N MiB` at start-up, then per window
`not promoted: <reason>` (the first "no" of `LinuxLayerPolicy.firstNo`, logged when it changes),
`may promote; waiting out the dwell`, `promoted`, and from the host `layer: frame WxH fills WxH`
and `layer: released after N frames`. SurfaceFlinger lists the layer as `TL linux window#N` under
the window's `SurfaceView` (`dumpsys SurfaceFlinger --list`). A perfetto trace shows
`Wl.promoted:<id>` (launcher) and the host's `Wl.copy` per frame; at rest the launcher's
`Texture upload` slices stop. A debuggable build keeps every window on its view with
`debug_linux_window_view_only` true in the default preferences (edit and force-stop in one adb
command, `pong.md` memory).

On pong (2026-12-17 spike): about 120 presents/s with no skipped frame, four buffers per layer
(three ran dry at 120 Hz), the layer followed a keyboard resize, and no blank frame across a
Workspace switch. A host-created child of a launcher `SurfaceView`'s surface works across
processes (`ASurfaceControl_createFromWindow`).

## The keyboard's colours over a window

The launcher's keyboard takes its colours from the Linux window it types into (the developer,
2026-12-23), and on Wayland Display only. The launcher cannot read the window itself: on its own
layer its `TextureView` holds an old picture. So the host draws the window small (64 px on its
longer side) and hands the pixels over (`ILinuxWindows.followPicture`): one picture as a window
takes the focus, then, while the keyboard is up, one after a change, once the window drew nothing
more for 0.4 s (XFCE shows a black frame as it resizes), at most one a second and only when it
differs. With the keyboard down or the window still, nothing is read.

## Which graphics driver Linux apps get (ADR 0072)

Software until a driver has passed the graphics test on that phone. The guide's Install step shows
Wayland Display (recommended; shown as chosen until a choice is stored, stored when a card is tapped or
Install runs, `GuiAppsSetupGuide.chosenDisplay`/`chooseDisplay`) and X11 Display, and
`LinuxAppsNeeds.setupJob` installs only `mesa` for graphics. `termux-x11-gpu-setup` installs what each
way needs (the add-on too, under Wayland Display), tries it and keeps the winner's packages.

- `GraphicsEvidence` is the rule: results of this phone, what it used before the launcher asked for a
  test (carried over once, by `GraphicsGuard.atHome`), and what froze it. The script's `pick_winner` is the same
  rule in awk: change both, `X11GpuBenchmarkContractTest` runs them on the same files.
- `GraphicsGuard` writes the driver at work to disk (`x11-gpu-in-use` for apps; the script writes
  `~/.config/termux-launcher/x11-gpu-trying`). A note from an earlier start of the phone with no
  shutdown in between means it froze: that driver is blocked, the pick goes back to Automatic, a
  notice and a card on the Graphics page say so. Results from before a freeze only say what was in
  use: Automatic keeps that driver, or software if it is the one that froze, and moves to no other. The drawer, Automatic, a per-app pick and the test
  all pass over a blocked driver until the user says "use anyway".
- Not covered: a driver a user exports by hand in a shell, a program started in a pane, and what a sway
  or labwc desktop draws with (it gets no graphics lines, only a blocked Vulkan driver kept away).
- The test is offered (`GraphicsTestLeft`) in the guide's Graphics step, on a switch to Wayland
  Display that lacks no pieces, and in Settings' Finish setting up row.
- The benchmark's test windows draw on the home screen: covered, they are not measured and that part
  does not count. Without it no driver passes under Wayland Display, and none fails either.

A display change on the Linux apps page (or Trmx's Workspace group) asks, through
`GuiAppsSetupRow.offerOnSwitch`, to open the guide at the Install step when the new display lacks a
piece only it uses (`DisplaySwitchPolicy`: Xwayland, and the graphics add-on where the driver in use draws through it; openbox under X11); the
row says the same until nothing is missing. Phones that never ran set-up or chose a display get neither.

What a phone that never ran set-up lacks is offered when a Linux app opens (`LinuxAppPiecesOffer`):
one notice for the packages this open would use and a desktop's own missing pieces, each told once
(`launcher_install_pieces_told`), its tap installing all of them. A missing Xwayland or graphics
add-on has a notice of its own (`X11LinuxAppRunner`), once per launcher process, and this one is quiet then.
What was told and never installed, or a finished set-up lacks, is Settings' **Finish setting up** row
(`LinuxAppPartsLeft`, `FinishSettingUpRow`) until it is installed or hidden.

## Buffers the host lends (ADR 0059)

The add-on is an overlay over the installed `mesa` (`MesaWaylandOverlay`): `libEGL_mesa.so.0`, Turnip
and, from 26.3.3, the `libgallium` they load, LLVM linked in. From then on it works beside any
`mesa`, and only that package's presence is checked; an older one needs the same Mesa release.

A Vulkan app (and GL on Zink) under the tlstore `mesa-wayland-egl` add-on (26.3.1+tl.4) asks the
host for its swapchain buffers over `tl_buffer_pool_v1` and draws into them; a window on its
layer shows them without a copy. How to tell, in `logcat -s TLWayland`:

- `host buffers: lent WxH stride S (N lent)`: one line per swapchain image;
  `toplevel <id>: kind=lent ...`: the window's frames are lent buffers, logged once per window by
  its first lent frame. That frame is copied (a window starts on its view and is promoted after
  its dwell), so the line never says whether frames are shown with no copy: in a trace, lent
  frames on the layer are `Wl.postLent`, copied ones `Wl.copy`. (The `(no copy)` form of the line
  is written only when a window's first lent frame is already on its layer.)
- `host buffers: no WxH buffer (<why>)`: the host refused and the client keeps its own buffers
  (`kind=dmabuf` or `shm`). The reasons: `format`, `size`, `unsupported`, `no dmabuf` (the
  emulators' gralloc), `stride`, `budget`.
- `host buffers: not offered on this system`: no global (API below 29).
- Perfetto: a lent frame has `Wl.postLent`, no `Wl.copy`.
- `TL_NO_HOST_BUFFERS=1` in the client's environment turns lending off for that app (the stock
  swapchain, the dma-buf copy path). `MESA_VK_WSI_DEBUG=sw` (the launcher's `SHM_PRESENT`) did not
  change Wayland presents on pong; do not rely on it either way.
- The test client: `TL_LENT=1 tlwayland-testclient` draws a red left half, a blue right half and
  a white bar into lent buffers, and falls back to shm with one line when the host lends none.

An app on lent buffers is paced by the display: glmark2 reads 124 fps at 120 Hz, 90 at 90 Hz,
where unpaced it reported about 270 and the compositor dropped most. A buffer goes back only
after the display releases it. Check a leak by counting the host's dma-bufs before and after
closing an app, and after resizing a window (each resize reallocates the swapchain): as the app
user (`ssh termux`), the `/proc/$(pidof com.termux:linuxwindows)/fd` links named `dmabuf`, with
each one's `size:` in `fdinfo`. `dumpsys meminfo` Graphics does not count these buffers (0 on pong
with 18 lent). With no Linux window open the count is 0.

## Which phones get lent buffers (ADR 0060)

- **Adreno:** every GPU Turnip drives, on Android 12 or later (own layers), through the
  `mesa-wayland-egl` add-on (26.3.1+tl.4 or later), the **Adreno driver** profile and the Wayland
  Display. Checked on pong (Adreno 730, which Turnip names 725): with `tl-gl-check` promoted, 2143
  lent frames in 25 s, picture exact on the layer. Each phone proves it in the GPU benchmark (`lent_pass` in `x11-gpu-setup.sh`, below) or, after Set up Linux apps, in the home-screen check (`--lent-only`); only a proven phone gets the **Less battery, same smoothness**
  mark on the page.
- **Virgl (ADR 0061):** the two virgl profiles are lent too, through the same add-on: its
  Mesa EGL Wayland software path asks `tl_buffer_pool_v1` v2 `allocate_cpu` for CPU-writable
  buffers and writes frames into them (`MesaWaylandOverlay` applies to `virgl` and `virgl-angle`
  as well as `turnip-zink`: `X11LinuxAppRunner.usesMesaOverlay`, library directory only, never
  the overlay's Turnip). The host asks gralloc for `CPU_WRITE_OFTEN | CPU_READ_RARELY |
  COMPOSER_OVERLAY | GPU_SAMPLED_IMAGE` (`lent::usage_for`), public R8G8B8A8 only, same budget.
  Before it, pong's virgl window was promoted but copied (`kind=shm`, 2.26 ms of host work per
  frame, 28 % of a core at 89 fps for 519x275). What stays copied is virgl's own read-back of
  the render server's frame into the app. On pong: `posts=1083 lent=953 pattern=ok`, host 1.47 ms
  per frame lent; whole-pipeline CPU 69.8 % lent vs 71.3 % copied (ADR 0061).
- **Mali and other non-Adreno GPUs:** the first choice there is `virgl-angle`, so a Mali tester
  proves lending by running the benchmark (it checks the virgl profiles, below). The vulkan-wrapper
  plan below is kept, behind that. The **Phone's Vulkan** profile is a Mesa wrapper
  (`vulkan-wrapper-android`, today termux-desktop's 25.0.0-3 build); the plan is a tlstore build
  on the add-on's Mesa that takes lent buffers as `AHardwareBuffer`s, which needs the host to send
  the hardware buffer itself. Checked only by a tester's phone: there is no Mali device here.
- **Firefox on virgl draws in software:** `X11VirglBrokenApps` (beside the per-app "Draw in software"
  decision in `X11LinuxAppRunner.appGraphics`) sends `firefox`, `firefox-esr` and `org.mozilla.firefox`
  to the software profile whenever their resolved profile is `virgl` or `virgl-angle`, on both
  displays; WebRender draws black and white tiles on virgl (pong, Adreno 730, stock Mesa too). The
  user's stored list is untouched, so dropping the entry is the whole fix. `launcherctl x11 gpu
  --wayland-env` is unaffected.
- **Never lent:** software (llvmpipe), X11 apps through Xwayland, and any
  app with `TL_NO_HOST_BUFFERS=1`.
- **Lent but still copied** (read through the lock: `Wl.copy` in a trace, not `Wl.postLent`): a
  window off its layer or moving, one with popups, frames over the window's size limit, a tree
  whose top surface is not a lent buffer filling the window, and every window below Android 12.
  A shadowed buffer (GTK's margins) or a lent surface that fills the window inside a larger tree
  is shown with a crop and no copy. Opacity is asked of the shown rectangle, corners allowed
  ([ADR 0062](../adr/0062-windows-with-shadows-rounded-corners-or-a-content-subsurface-stand-on-their-own-layers.md)):
  a window whose region leaves only its rounded corners clear stands on its layer where the
  corner mask paints them over; one that leaves more (or no region on an alpha buffer) is never
  promoted (`layer: window N not promoted: opaque` or `clearCorners`), so its lent frames are
  still copied; `tl-gl-check` sets an opaque region for that reason. Firefox 162
  (`MOZ_ENABLE_WAYLAND=1`, Adreno driver env, test add-on) gets lent buffers (1038x550) in a
  subsurface over a shm frame; its WebRender surface now covers the window, so it is shown as it
  is (`posts_lent` rises) when promoted and no popup is open. Owed on a phone.
- **The per-phone check** (benchmark, Windows route only; needs `tl-gl-check`, in the add-on build after +tl.4, found by the file being there):
  `lent_pass` runs `lent_check` for each of `turnip-zink`, `virgl`, `virgl-angle` that is
  available and ran ok in its windows (starting the virgl render server as `windowed_pass`
  does); for each it runs `$PREFIX/opt/tl-mesa-wayland/bin/tl-gl-check --seconds 14` with exactly the env
  `launcherctl x11 gpu --wayland-env <profile>` gives (overlay included), waits for the window to
  be promoted, then asks the host (`launcherctl x11 gpu --lent-check`) up to three times, 6, 9 and
  12 s in. Pass: `lent >= 60`, `lent * 2 >= posts` and `pattern=ok`. It does not use the score rule
  of `window_fails`. A pass writes `battery<TAB><profile><TAB>proven` to the results file, one line per proven profile; the
  page reads it (`Results.provenForBattery`) and marks the row. It is skipped, not failed, below
  Android 12, with the debug view-only switch on, or without the add-on's test program
  (`launcherctl x11 gpu --lent-ready` says which). By hand, with a window showing:
  `eval "$(launcherctl x11 gpu --wayland-env turnip-zink)"; $PREFIX/opt/tl-mesa-wayland/bin/tl-gl-check --seconds 20 &`
  then `launcherctl x11 gpu --lent-check` prints `posts=N lent=M pattern=ok|bad:WHY`
  (`window=none` with no such window, `unavailable` with no host). The host counts `posts_lent`
  where `post_lent` succeeds and reads the frame on show through the lock like the debug dump; its
  answer comes through a file, since the host's binder is one-way (`ILinuxWindowsDebug.lentCheck`).
  Mali: the same mark is read per profile id, so a later proof for `vulkan-wrapper` writes its own
  `battery` line.
- The Mali plan also needs the launcher to give **Phone's Vulkan** apps the add-on overlay and
  `LIBGL_KOPPER_DRI2=1`, which today only `turnip-zink` gets (`waylandAppEnv`, `gpuEnv`).
- Owed on a phone: the home-screen check after a Graphics page benchmark (the page benchmark under Wayland Display runs on the home screen as one run: `GraphicsBenchmarkOnHome` goes home, starts the job with `--on-home` and keeps `tl-bench-home-front` / `tl-bench-home-left` in `$TMPDIR`; the script waits for the first before the window test, and a run that finds the second drops its window and less-battery results, keeps the earlier ones (`CARRY`: window columns, proofs of ways that worked in a window, no way that failed there is chosen) and says so; `--lent-only` skips a way whose last window run failed) end to end (a window shown during it, the mark on
  the page); an app opened from the drawer (which gets `MESA_VK_WSI_DEBUG=sw`) arriving
  lent; Firefox (WebRender on Zink) on the lent path.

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
