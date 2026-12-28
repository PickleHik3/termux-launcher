# Performance baselines

The floor every change holds. AGENTS.md ("Memory discipline", "It has to feel right") says why; this
file says how much, and how to tell. A **baseline** is a number measured on pong that a change must
not move the wrong way. A **budget** is a limit the code enforces and a test asserts.

**Pong** is the device of record (Nothing Phone (2) A065, Android 16). Its panel runs at up to
120 Hz, but the system appears to hold apps, this launcher included, at 90 Hz while they are
active and to drop them to 10 Hz at rest. The launcher's working frame budget is therefore
**11.1 ms**. Some older numbers were taken against a 120 Hz budget (8.3 ms), so check which budget a
number assumes before you compare against it. Read the live rate from the device when you measure
(`scripts/perf-baseline.sh` prints the display's active mode), and name it beside any frame
number you write.
Emulator numbers count for memory and start-up trends only. They do not count for
frame time or jank, because `gfxinfo` on ANGLE or lavapipe reports every frame as janky. Ask before
measuring on pong; AGENTS.md's rule on touching a real phone applies.

## The rules

1. **At rest, nothing draws.** A new animation ends. A new clock, sampler or poller slows down in
   lazy mode (`STATS_LAZY_MULTIPLIER`) and stops when nobody is watching. A place that is not on
   screen draws nothing (`707920f71`). The one thing that goes on moving is Now playing's title and
   its sound bars (`MediaTitleItem`), as the developer asked on 2026-12-27: 30 frames a second into a
   node of its own, none while the title rests, fits, is paused or out of sight, in Lazy mode, or
   with Android's animations off.
2. **Every pixel has a budget.** Anything that keeps bitmaps, frames or decoded images goes in a
   store with a byte budget. The budget is a constant beside the store's code, and a test asserts
   it, and the store takes it on the phone's **memory tier** from `MemoryBudget` (ADR 0065): a fixed
   figure times the tier's share (LOW ½, MID ¾, HIGH whole), a figure that already follows the phone
   times only the step-down after a low-memory kill. The stores that exist, with their tests as the
   pattern to copy:

   | Store | Budget | Test |
   |---|---|---|
   | `KittyImageStore` | 32 MB / 256 images stored; frames total RAM ÷ 48, between 64 and 256 MB | `KittyImageStoreTest` |
   | `LauncherIconStore` | heap ÷ 16, between 4 and 16 MB, artwork kept at 192 px; where the largest icon the device draws (drawer Icon size, Home size, times density) needs more, the cap rises to that, at most 288 px, and the budget grows with the pixel area, at most 24 MB (`IconArtworkPolicy`) | `LauncherIconStoreTest`, `IconArtworkPolicyTest` |
   | `DockIconCache` | heap ÷ 8, between 8 and 32 MB | `DockIconCacheTest` |
   | `DockButtonArt` (App buttons' icons on the Dock) | 48 icons (4 rows × 12 cells), each its own ARGB_8888 copy at 28 dp × density: about 1.35 MB at 3x; an icon over it draws as its label | `ControlBarAppIconsTest` |
   | `WallpaperBlurCache` (the shared frame) | 81 MB (72 MB grown by Trmx's reach below, an eighth), at most 8 radii (Blur's eight stops, `FrostStops` and `TrmxBlurStops`), about 1.1 MB per radius at quarter resolution | `WallpaperBlurCacheTest`, `TrmxBlurStopsTest` |
   | `WallpaperThumbs` (the wallpaper picker's photo thumbnails) | 8 MiB by `getAllocationByteCount`, least recently used out first; one over the whole budget is shown and not kept; released with the picker | `ByteBudgetLruTest` |
   | `GlassPagePool` (frozen pages of every glass surface, one pool) | 6 MiB at a quarter scale above 4 GiB RAM, 2 MiB at an eighth otherwise or on a low-RAM device | `GlassPagePoolTest`, `LiveBackdropBudgetTest` |
   | `LinuxLayerBudget` (Linux windows' own layers, held in `:linuxwindows`) | RAM ÷ 64, between 32 and 128 MiB; a layer holds 4 buffers of its window's size, as the host tells; past it a window stays on its view; a trim drops every layer | `LinuxLayerBudgetTest`, `LinuxLayerPolicyTest` |

   Work out the cost from the pixels a drawable actually holds (AGENTS.md has the
   `AdaptiveIconDrawable` trap). A store gives memory back on `clear`, when a pane closes and under
   pressure. Android 14+ sends no running-low warning to a foreground app, so `MemoryBudget` reads
   free memory at quiet moments and hands a **memory step** over as the running level of the same
   meaning; `TermuxActivity.applyMemorySignal`, `GlassResidency.trim` and `PanePictureStore.trim` show
   which step drops what.
3. **A frame does only the frame's work.** Keep allocation, I/O, decoding and layout requests out
   of `onDraw`, touch handlers and per-frame callbacks. A transition runs one geometry pass
   (`GeometryScheduler`, `KeyboardGeometryChoreographer`, and their tests). Glass samples the shared
   frame, which is blurred once per radius (ADR 0002, 0004). Blur through `RenderEffect` on the
   RenderThread is allowed, and so is re-recording a backdrop when the content beneath it changes
   (ADR 0021). A software capture in a pre-draw listener, and blurring per frame at rest, are what
   these rules exist to stop.
   **Live budget:** at most 8 live surfaces, each a blur layer (about 1.1 MiB at most), and one
   pages pool shared by all of them (6 MiB, or 2 MiB on 4 GiB or less; `GlassPagePool`), 15.5 MB
   in the worst case; released when off screen and at `TRIM_MEMORY_RUNNING_LOW` and above
   (`LiveBackdropBudgetTest`). Every Live glass also bends through a half-scale pass, a quarter of
   its pixels, counted with its effect layer in the residency's area budget
   (`LiveBackdrop.bendAreaPx`, `GlassResidency.BEND_SHARE`); its program is compiled once per
   surface (`KeptPrograms`), never per dress.
4. **Heavy work runs off the main thread.** That covers wallpaper decode, blur, file and network I/O
   and package queries. Native model work runs in the `:tai_runtime` process.
5. **Prefer many thin frames to a few fat ones.** On pong, capping the clock or throttling
   the live blur made the median frame worse and tripled jank (`e40f8bc7b`). To get a cost down,
   make each frame cheaper; lowering the frame rate is the wrong fix.
6. **Fail-safe gates.** A gate on drawing carries a backstop (AGENTS.md, "It is the home screen").
7. **The GPU is what runs out.** On pong most dropped frames of a slide are the GPU's, and its clock
   moves between 220 and 700 MHz, so milliseconds of GPU time compare two clocks, not two builds. Judge
   it by cycles per frame: time under "waiting for GPU completion" times `gpufreq`
   (the trace needs the `power/gpu_frequency` ftrace event). A pane that glass stands over is drawn once and kept as
   a picture (`UnderGlass`): glass that reads the pane again redraws the pane.
   A screen effect's shader runs for every pixel of its pane each time the pane draws, so typing and output
   pay for it. What is the same all over the pane is worked out on the CPU, once per effect made, and a pixel
   of empty glass returns before the reads round a glyph. Only a `return` with much work after it saves
   anything: on an Adreno 640 a texture read inside a short `if` ran whether or not the `if` held.
8. **Nothing starts at zero.** A settle or a move whose start is on screen already begins one frame in, and
   what the lift does not need (rendering places out of sight, badges) waits until the landed frame is on
   screen (`FirstDrawGate`) or for a quiet moment (`IdleSteps`).
9. **A finger's landing is cheap.** `dispatchTouchEvent` runs for every touch: find views through
   `TermuxActivity.hotView`, never by walking the tree. Get ready on the press only what cannot be seen and
   costs nothing to drop (Overview's cards, the drawer's list). The keyboard's move was tried and taken out
   (2026-12-24): its first frame folds panes and swaps the Dock's rows, and that swap cancels the very press.
10. **The first use after an update is a run of its own.** Android runs an updated app uncompiled until it
   optimises its apps, overnight on the charger. Android 14 and later compile a release build as it is
   installed, from the profile it carries (`app/src/main/baseline-prof.txt`, `EmbedArtProfile` in
   `app/build.gradle`): `dumpsys package <pkg> | grep status=` says `speed-profile`, or `verify` for
   nothing compiled. A staging or debug build is never compiled, not even by `cmd package compile`, so its
   times compare only with another such build's. Measure a release build as it was installed, and again
   after `cmd package compile -m speed -f <pkg>`.

## Baselines on pong

| What | Baseline | Where it was measured | How to measure |
|---|---|---|---|
| Idle PSS, live terminal | 203–213 MB, mean 207 MB; native heap about 91 MB (185–200 MB on 2026-09-05) | `scripts/perf-baseline.sh memory`, 1.1.0-pre.1, 2026-10-12 | `dumpsys meminfo <pkg>`, TOTAL PSS, three readings |
| Memory over repeated transitions | keyboard shown and hidden 10 times: native heap +0.7 MB; idle native heap about 108 MB | `c37c48778` | `dumpsys meminfo` before and after the loop |
| Typing in the terminal | frame p50 15 ms, p90 19 ms | `c37c48778` | `terminal.state` → `performance` |
| Heavy terminal output | median frame 5 ms, under 3% janky | `ac27b88a9`, `e40f8bc7b` | `terminal.state` → `performance` |
| Glyph-heavy render, slice 10a | window p95 22 ms; pane render median 2.4 ms; about 336 KB/s allocated, 0 GCs | `project-docs/reference/terminal/kitty-protocol-features.md` | `terminal.state` → `performance` |
| One full 48 x 40 screen recorded, row cache off | plain English 0.53 ms, Cyrillic 0.52, Chinese/Japanese 0.49, Korean 1.55, symbols 1.85, emoji 2.01, proportional font 3.52, Arabic 4.57 | dbadbc0ccb, 2026-12-22; `docs/research/font-drawing-2026-12-22.md` | `docs/research/font-drawing-2026-12-22/bench/` |
| At rest, launcher in front | 5 frames in 30 s (0.17 fps) | `scripts/perf-baseline.sh frames`, 1.1.0-pre.1, 2026-10-12 | `dumpsys gfxinfo <pkg>` over 30 s, untouched |
| At rest, lazy mode on | 1.2 fps, about 2% of a core | `ac27b88a9` | `dumpsys gfxinfo <pkg>` over a minute, plus `top` |
| At rest, lazy mode off | about 21 fps, from the seconds flip (an open item; any change should lower it) | `project-docs/active/perf-home-terminal-idle-handoff-2026-09-27.md` | as above |
| Scripted gestures (`pong.txt` x 3) | 2.4% janky; p50 16 ms, p90 22 ms, p99 44 ms; about 71 frames/s | `scripts/perf-frametime.sh`, 1.1.0-pre.1, 2026-10-12 | `scripts/perf-frametime.sh` |
| Terminal scroll (`pong-scroll.txt` x 3, drags and flings through a 4000-line transcript) | 0.1% janky; p50 8 ms, p90 11–12 ms, p95 13–14 ms, p99 17 ms; about 90 frames/s. Before the row-recording shift (adbf9dd4b): p50 9–11 ms, p90 13–16 ms, p95 14–17 ms, p99 17–19 ms | `scripts/perf-frametime.sh`, 1.1.0-pre.4+dev.c5e1ecccf, 2026-10-15, two runs each | `scripts/perf-frametime.sh scripts/perf-scenarios/pong-scroll.txt` |
| Split divider drag with pauses (`pong-divider-drag-{up,down}.txt`, 5 each, 90 Hz) | per drag: 142.0 frames, 5.3 janky; p50 13.3 ms, p90 20.7 ms, p99 29.0 ms; the lift 1.7 ms. Before ADR 0019 (39f0faf4d): 135.4 frames, 5.8 janky, p50 12.6, p90 23.7, p99 32.3 ms. Most flagged frames are Buffer Stuffing; compare App Deadline Missed in a trace | `scripts/perf-frametime.sh`, `ON_DEVICE=1 ROUNDS=1`, 2.0.0-pre.1+dev.471ae39d8 (abb3bdf73 + debug routes), 2026-11-01 | `project-docs/active/terminal-resize-on-pause-2026-11-01.md` |
| Glass panels, guard scenarios (`gfxbench-palette.steps`, `gfxbench-drawer.steps`, 3 cycles, keyboard up) | palette 10.3% janky before the Snapshot kind, 5.9% after; terminal sheet 8.3% to 5.4%; drawer 12.4% to 6.4% | `scripts/perf-scenarios/gfxbench.sh`, `+dev.05dbf9eac` and `+dev.3b931802d`, 2026-11-03; `project-docs/active/live-glass-2026-11-03.md` | `scripts/perf-scenarios/gfxbench.sh pong scripts/perf-scenarios/gfxbench-palette.steps 3`; a `trav` spike during motion is a capture |
| Sliding between places | median 15–16 ms; worst page-change frame 47 ms | `707920f71`, `c6223ec76` | perfetto, `Wall.*` trace sections |
| GPU work per frame, millions of cycles (90 Hz, release, mean of a gesture) | Overview opening 3.4–4.0 (11.9 before 2026-12-24), closing 4.7–5.2 (8.7); moving between Workspaces 2.5–2.7 (3.6); drawer opening 1.8–2.4 (2.8); keyboard up 2.7–3.3 (4.7) and down 3.3 (5.3) | release builds compiled `-m speed`, a warm run after a warm-up, 2026-12-24 | rule 7; compare runs of one session only |
| First use of everything after an update (moving, splitting, Overview, drawer, palette; release) | 128 dropped frames, none over 50 ms, the longest 44 ms (191, 10 and 139 ms before the app carried a profile) | installed the ordinary way, 90 Hz, 2026-12-24 | rule 10; perfetto, one gesture round straight after the install |
| Pre-roll and settle frames | 30–77 ms now. Target: none above 16.7 ms | `project-docs/active/fancier-glass/SPEC.md` | perfetto |
| Cold start | 1.33–1.54 s from force-stop to first frame, relaunched as home (about 2 s of main thread in an older trace) | `scripts/perf-baseline.sh start`, 1.1.0-pre.1, 2026-10-12 | logcat `Displayed` after `am force-stop`, three runs |
| Release APK, universal | about 100 MB | same | file size |
| On-device AI runtime | 330 MiB resident at rest; E4B on GPU: first token 1.11 s, decode about 11 tok/s | `TaiResidency.java`, `project-docs/reference/voice-ai/gallery-gpu-loading-comparison.md` | `tai benchmark --compare` |

`DEVICE=<serial> PKG=<package> scripts/perf-baseline.sh [memory|frames|start|all]` takes the
memory, frame and start-up rows and prints them as Markdown tables. Run it before and after the
change on the same build type. Start-up reads the logcat `Displayed` time; when the launcher is the
default home app, Android relaunches it cold the moment it is stopped, and that relaunch is what is
timed. Force-stopping ends the terminal sessions, so ask before running `start` on a daily phone.

`DEVICE=<serial> scripts/perf-frametime.sh [scenario]` measures frame times without anyone holding
the phone: it plays a gesture scenario (`scripts/perf-scenarios/pong.txt` by default: page to Home
and back, scroll the terminal) through `adb input` and reads `gfxinfo`. The jank figure is the
missed-deadline count; the percentiles overlap in the pipeline, so compare them between runs, not
against 11.1 ms. A scenario's coordinates match one layout: re-measure them from a screenshot when
the layout or device changes, and add a scenario file for any gesture a change touches. Put `lands`
after each slide in it: a swipe that moved nothing still gives numbers, and `lands` fails the run.

#### A glitch on some frames

`perfetto -o /data/misc/perfetto-traces/glitch.pftrace -t 6s gfx view sched -a <pkg>` in the device's
shell while it happens; pull the file and read it with the `perfetto` Python package: look for work that
runs only on the bad frames. Counting that work before and after a fix is a check that needs no eye.

#### Heavy mix round

`DEVICE=<serial> LABEL=<build/engine> scripts/perf-heavy-mix.sh out/ && scripts/perf-heavy-mix-report.py out/`
opens Claude Code, nvim and two `terminal-browser` windows (one behind the other, both on an
animated page in `~/perf-heavy-mix` on the phone; Claude is reopened each phase so it streams, model `CLAUDE_MODEL`, default haiku) and records a perfetto trace, `gfxinfo`, `meminfo` and the
terminal's performance counters for each of five phases (`scripts/perf-scenarios/heavy-mix.txt`:
idle, text, browser, browser-offscreen, browser-offscreen-gestures). `summary.md` splits the main
thread and RenderThread into `Terminal.append`, `Kitty.fileRead` (the t=f frame read inside append), `Terminal.mirror`, `Terminal.render`, `Kitty.draw`
and `Choreographer#doFrame`, records the terminal engine from the app preferences in `run.txt`, and adds the decode worker (`Kitty.decode`), the Wayland host's
`Wl.copy` and `Wl.commit`, per-session bytes parsed, queue depth and budget hits
(`Term.parsed:<id>`, `Term.queued:<id>`, `Term.budgetHit:<id>`), frames, memory, and each phase
against idle. It answers where frame time and memory go with many windows live.

It drives the phone (opens windows, sends swipes) and needs the developer's yes. Input is gated on
the launcher being in front and the run stops at the first miss. The gestures in the last phase are
placeholders: measure the control bar button and border-swipe coordinates from a screenshot first.
The report needs `pip install perfetto` (a venv will do).

The runner also sets terminal-browser's global `render.presenter` (`TB_PRESENTER`: auto, full,
patched, animation) and `render.tiles` (`TB_TILES`: auto, on, off) before the browsers open, and
restores the previous values on exit; both effective values go in `run.txt` and the summary header.
`PHASES=browser,browser-offscreen,browser-offscreen-gestures` skips the phases without a browser.
The summary says per phase whether `Kitty.storeBytes` or the image count (`Kitty.images`) kept
growing: overlaid patches could pile images up in the store.

Planned matrix, for each engine (Fast, Standard; the runner records which from the preferences): a
full round with defaults, then browser-only rounds (`PHASES=` as above) with
`TB_PRESENTER=patched TB_TILES=off` and with `TB_PRESENTER=patched TB_TILES=on`. On our terminal
`auto` falls to `full`, because terminal-browser's version check does not recognise it.

For terminal rendering, read `performance` from the `terminal.state` action. Pass `{"resetPerformance": true}` first so
that the window, allocation and pane counters all start from zero. The fields are explained in
`project-docs/reference/terminal/kitty-protocol-features.md`. Trace sections (`Trace.beginSection`)
already exist for chrome, frost, accessory geometry, terminal append and the wall slide. Add one for
any new hot path.

The 601 → 171 MB figure in older notes came from a degraded session: 115 apps and a 170-frame GIF.
The RAM work capped how far memory can grow and made it come back. It did not lower the idle floor.
Compare against the idle row above.

#### Linux windows round

`DEVICE=<serial> LABEL=<build> scripts/perf-linux-windows.sh out/ && scripts/perf-linux-windows-report.py out/`
measures Linux GUI clients on the Wayland Display, one phase at a time and not accumulating: each
phase closes what the last opened (clients by an environment tag only they carry, terminal windows
through `launcherctl`, a desktop session by stopping its own shell), waits for the compositor to
exit, opens its own clients and records perfetto, `gfxinfo`, `meminfo` of the launcher and the
compositor, the battery, thermal and battery-saver state and each client's output
(`scripts/perf-scenarios/linux-windows.txt`: idle, a static GTK window, glmark2, a scrolling
terminal and two browsers, each through Xwayland and natively, windowed and fullscreen; a mixed
terminal-and-GL case; four windows; software GL; an XFCE session; gestures on gtk3-demo).
`summary.md` has one row per phase (median over rounds, min-max in brackets) for posting, compositor
cost, CPU by process and launcher frames, then each x11 phase against its wl twin and each phase
against `idle-none`. The `Wl.*` trace points it reads are listed in the report's header; a build
without them gives n/a, not an error.

Clients get what the app gives a Linux app on the Wayland Display (the runner cites the source
lines): the gpu profile is not `launcherctl x11 gpu --env` alone, and a client whose renderer says
`llvmpipe` under the gpu profile is flagged in `run.txt` and the summary. `GL_X11=glmark2-es2`
switches the X11 GL client to EGL. Battery saver is read through adb and warned about, not refused.
It drives the phone and needs the developer's yes; input is gated on the launcher being in front.
The gesture coordinates of `input-x11` are placeholders to measure from a screenshot first.
The report needs `pip install perfetto`.

`scripts/perf-scenarios/desktop-vs-windows.txt` asks what the same X11 apps cost as plain Linux
windows, inside an Xfce session shown as one window, and inside the same session on Single screen.
Run it twice: pass 1 with Xfce "Opens in" = Windows (all phases), pass 2 with it on Single screen
(`PHASES=` the desktop phases and `idle-none`; the header lists them), unplugged and above 50 %,
`PHASE_SECONDS=60 ROUNDS=2`, then `scripts/perf-linux-windows-report.py out-windows out-screen`.
The runner detects which X server each session landed on. Every phase also records battery counters
(plus a sysfs sampler), PSS of every process of the app's uid, brightness at its start and end and each
client's window size. `comparison.md` holds a row per workload and a column per setup (the desktop
column from the detected backend) for total CPU cores, power above `idle-none`, total PSS, frames on
screen per second and client FPS. The two `-flip` phases change xfwm4's compositing key in the
developer's own session and put it back (a key that was never set goes back by a reset; if the
restore cannot be verified the run stops and prints the command to run by hand). A phase whose
client or session was dead, or whose glmark2 never printed a renderer, is `invalid`: the report shows
it so and keeps it out of every median and comparison. The Single screen X server (`termux-x11`) is
counted with Xwayland under "X servers". The run cannot stop it (no route a shell can reach), so a
server that survives a Single screen phase pollutes the phases after it; every phase that started
beside one is flagged in the summary. Restart the display before pass 2: its round 1 `idle-none` is
then the only clean floor, and an `idle-none` that ran beside a server is left out of the "above idle"
floor (no clean one: those columns read n/a).

## Done

You are done with a change that touches the rules above when your report covers each of these:

- **Rules.** Which rules applied, and what the change does about each.
- **Budget test.** Each new or resized store has its budget constant and a test that asserts it.
- **Baselines.** Each baseline the change could move has a before and an after, measured on the
  same build type in the same state. If you reasoned a number from the code, mark it as reasoned:
  it still owes a device check. A move bigger than the noise in the wrong direction makes the
  change **red**. Stop and report it. Do not tune it away.

Nothing runs these checks for you. There is no benchmark module, CI checks neither APK size nor
lint, and StrictMode is off. The script records numbers; comparing them is your job.
