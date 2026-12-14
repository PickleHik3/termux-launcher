# A new backend for terminals, kitty graphics and Linux windows

Research and design study, 2026-11-30, on `v2-redesign` at `5159276b8`. Read-only: nothing was
built, no device was touched. Every claim about this repository cites `path:line`; claims about
other projects cite their source or docs. A claim marked **[hypothesis]** is reasoned from code
and waits on the measurement plan in section 7; **[unverified]** means no primary source was
found.

## Results from pong (2026-11-30)

The measurement plan was run the same day: `scripts/perf-heavy-mix.sh` on the staging build at
`e3ecf539e` (trace sections from `perf/heavy-mix`), two rounds per setting, Fast (libghostty) and
Standard engines, terminal-browser v0.16.1 with its default whole frames, then `render.presenter
patched` with `render.tiles` off and on. The renderer was then profiled with simpleperf (one nvim
window scrolling a line every 50 ms, syntax on and off). Staging is debuggable, so Java costs are
inflated; comparisons between settings hold, absolute milliseconds are pessimistic. Raw traces and
summaries: `~/.cache/claude-work/heavy-mix/` on the build machine (not in the tree).

**Verdict: no new backend for performance.** The launcher's own cost is its text renderer; most of
the rest is the browser's.

| Finding | Numbers |
|---|---|
| Text is bound by drawing, not parsing | nvim scrolling: `Terminal.render` 17.7 ms (Fast) / 20.3 ms (Standard) per draw, every frame; `Terminal.append` about 0.1 ms per turn, 3 ms/s |
| Why drawing costs that much | simpleperf, main thread: re-recording every row 55–59% (`RowRenderCache` reuses a row's recording only when the viewport's top row moves, not when content scrolls inside the screen, `RowRenderCache.java:232`); `UrlUnderlines.prepare` → `UrlDetector.find` over the whole screen every frame 17–23%; `configureFont` Paint setters per run 12%; `Paint.getTextRunAdvances` about 10%. Syntax off only moves 19.2 → 16.7 ms: the row count, not the run count, dominates |
| The browser starves the phone | Electron uses about 4.2 cores for one browser, about 6 of 8 for two (the off-screen one included); the launcher then gets about 9 fps in every setting |
| Patches help only on Fast | One browser on screen, main thread busy: Fast 613 → 233 ms/s with overlaid patches (tiles 250); Standard 539 → 580 (tiles 784), RenderThread 292 → 414 ms/s. Fast's ghostty core composites patches; Standard draws each as its own placement |
| Standard reads frames on the main thread | Whole frames: about 180 MB/s of frame files read inside `Terminal.append`, 235–306 ms/s (`Kitty.fileRead`); the decode worker 640–940 ms/s, most frames dropped before decoding |
| Memory | App PSS 250–330 MB with the browsers on Fast, 430–490 MB on Standard whole frames; the Java kitty store stays flat (no pile-up of patches) |
| Wayland | One compositor for all apps (section 3); not exercised by this scenario |

**What follows** (replaces section 6's order where they differ):
1. Renderer: reuse row recordings across a content scroll; detect URLs only on changed rows; skip
   Paint setters that would not change anything. Expected: a scrolling frame from about 18 ms to a
   few ms on both engines (to be measured with the same profile).
2. terminal-browser (the developer's fork, `tl` branch): it now knows Termux Launcher by XTVERSION
   and sends patches only to the Fast engine (`c5b7182`, `3d0cee3`). Still owed there: a "pane
   hidden" signal so an off-screen browser stops rendering at full rate.
3. Standard engine: read `t=f` frame files off the main thread.
4. Longer term: a GPU cell renderer (a glyph atlas drawn with `Canvas.drawMesh`, API 34) inside the
   view tree; parsing on a worker thread with a snapshot hand-off. A session-server process
   (candidate B) stays parked: on Android it would only save shells from a UI crash.

### After the renderer fixes and the mesh spike (2026-11-30, evening)

Same profile (nvim scrolling `big.c` every 50 ms, Fast engine, staging, battery saver off; the
display ran at 60 Hz in every after-run, about 85–90 Hz in the baseline). The developer's
AstroNvim sets `relativenumber`, which rewrites every row's text on every step, so no row can be
reused there; `scroll-abs.vim` (`norelativenumber`) shows what reuse buys.

| `Terminal.render` mean (p50) | relative, syntax | relative, plain | absolute, syntax |
|---|---|---|---|
| Baseline (e3aa0246e) | 19.2 (19.6) | 16.7 (17.1) | — |
| Row reuse, changed-row URLs, Paint setters (403dcc28f) | 17.8 (18.2) | 16.7 (17.2) | 9.1 (8.9) |
| + URL regex only on rows with `://`, row search gives up (1a909c551) | 18.3 (19.1) | 14.9 (15.8) | 5.9 (5.8) |

- Paint setters: `configureFont` 12% → 1.3% of main-thread samples.
- With relative numbers the frame stays around 15–18 ms: what remains is our own Java around the
  text (the per-cell run loop, URL row reading, the Ghostty mirror copy, row bookkeeping and
  RenderNode recording), not glyph drawing.
- An earlier after-run taken with battery saver on (60 Hz, slower CPU) read 18.8 / 18.9 / 9.1 ms;
  it is left out of the table. Check `settings get global low_power` and the frame timeline's
  expected frame period before trusting milliseconds across sessions; profile shares within one
  run hold either way.

### The `Canvas.drawMesh` text spike (2026-11-30): no gain

What was built (branch `spike/mesh-text` off 403dcc28f, commits 42e0da2bd, 0e044b8d3, aada472e0;
the branch was deleted after this note, the record is here): behind a file switch
(`~/.termux/spike-mesh-text`, read when a pane's renderer is made), plain ASCII cells in all four
bold/italic faces were drawn from our own ARGB glyph atlas (640×312, 0.8 MB, 4 MiB cap) as one
`drawMesh` per row, recorded into the existing per-row RenderNodes. A `MeshSpecification` with
position, atlas UV and premultiplied colour per vertex; the fragment shader returns atlas
coordinates so the paint's `BitmapShader` is sampled there, blended with `MODULATE`. Everything
else (backgrounds, cursor, selection, underlines, symbols, wide or combining cells) stayed on
`drawTextRun`. The shader compiled on pong and the text looked right (colours, italics, gutter,
popup borders).

Same nvim profile, relative numbers, syntax on:

| | `Terminal.render` mean (p50) | RenderThread DrawFrame mean |
|---|---|---|
| `drawTextRun` (403dcc28f) | 17.8 (18.2) | 5.9 ms |
| Mesh, first build | 26.6 (27.8) | — |
| Mesh, vertices staged in an `int[]` | 18.0 (19.2) | 8.8 ms |
| Absolute numbers: `drawTextRun` → mesh | 9.1 → 8.3 | 7.0 → 10.2 ms |

- First build: writing vertices one `DirectByteBuffer.putFloat`/`put` at a time was 44% of the
  main thread, more than the text drawing it replaced.
- With vertices staged in an `int[]` and copied once per row: `drawTextRun` fell from ~30% of the
  main thread to 8% (the fallback runs) and `getTextRunAdvances` left the profile, but the mesh
  took 21% back. `Mesh.<init>` alone was 9%, because a `Mesh` is immutable and every recorded
  row needs a new one each frame. The RenderThread got about 50% slower, since each of those
  meshes is a new vertex buffer to upload.
- Why: HWUI already draws `drawTextRun` from Skia's GPU glyph atlas, so the glyph work was never
  the main-thread cost. What costs is our own Java around the text: the per-cell run loop, URL row
  reading, the GhosttyMirror row copy, row bookkeeping and RenderNode recording.
- So item 4's GPU renderer is dropped in this form. A real win would need GPU buffers that
  persist across frames, outside the view tree, which section 5.3 and the 2026-11-09 study found
  blocked. Renderer work stopped here on 2026-11-30. The next lever, if it is picked up again, is
  the per-cell loop and the GhosttyMirror copy. Release builds run this Java faster than the
  debuggable staging build every number here was taken on.

### terminal-browser 0.16.1+3d0cee3.1 on pong (tlstore release 2026.11.30)

The fork build that sends patches only to the Fast engine, installed through tlstore, with
`render.presenter`/`render.tiles` left at `auto`. Launcher 1a909c551 (with the renderer fixes), Fast,
one round of the text and browser phases (20 s each), against this morning's rounds on the
measurement build:

| Browser phase, Fast | main thread ms/s | RenderThread ms/s | frames | main ms per frame |
|---|---|---|---|---|
| Old fork, auto (whole frames) | 609 | 254 | 830 | 14.7 |
| Old fork, patched forced, tiles off | 235 | 198 | 811 | 5.8 |
| New fork, auto | 431 | 410 | 1434 | 6.0 |

The new fork picks patches by itself: the cost per frame matches the forced-patch round, and the
launcher drew about 1.7 times as many frames in the same 20 s. That is why total main-thread time
per second sits between the two older rounds. Caveats: one round, a different launcher build, and
Claude's output differs from run to run.

Raw traces and profiles (not durable): `~/.cache/claude-work/heavy-mix/render-profile*` on the
build host. Scripts: `scroll.vim`, `scroll-plain.vim`, `scroll-abs.vim` in `~/perf-heavy-mix` on
pong.

## 1. The question and a short answer

**The question.** Inspired by a session server that owns the PTYs and "tees raw PTY bytes to
every client", where "each client runs libghostty and parses independently", scrollback "streams
in behind", and two clients can scroll one session independently, can the launcher get a new
internal backend that suits all three kinds of content it shows: plain terminals (Claude Code,
nvim), terminals carrying kitty graphics (the terminal web browser), and Linux GUI apps (the
Wayland host and the X11 Display)? The heavy target: Claude Code + nvim + two terminal-browser
windows, one possibly off screen and animating, smooth on pong, with Overview showing every
window live.

The quoted design is Superlogical's **Rex** (Mitchell Hashimoto). No primary architecture text
was found; the quotes come from a review
([bitdoze.com/superlogical-rex](https://www.bitdoze.com/superlogical-rex/): the server "tees raw
PTY bytes to every client, like SSH", each client runs libghostty, history streams in newest
chunk first, each client owns its viewport). Superlogical's own pages confirm only the topology
(a self-hosted server on macOS, servers on Linux and Windows, clients for iOS, Linux, Windows:
[public-testing-beginning](https://www.superlogical.com/updates/public-testing-beginning);
Unix-socket server modes: [server-modes](https://www.superlogical.com/rex/docs/linux/server-modes)).

**Short answer.**

1. **Feasible, but the PTY-server half buys less on Android than on a desktop.** A second
   Android process (or a native daemon) can own the PTYs, but `am force-stop` and an app update
   kill every process of the package anyway (AGENTS.md, "It is the home screen"), so the server
   only saves shells from a crash of the UI process. Its other gift, a second attached viewer
   (remote attach, a desktop client), is real but is not what makes the heavy scenario smooth.
2. **The heavy scenario's likely costs are not where a session server would put its effort.**
   Text parsing already runs in 4 ms slices on the main thread
   (`terminal-emulator/src/main/java/com/termux/terminal/TerminalSession.java:731-738`); the bigger
   suspects are the terminal browser's frames, which on this launcher are **whole frames**
   (not patches), read **synchronously on the main thread** from a file in `/data`, copied about
   four times on our side, and **never paused off screen** (section 4). Those are fixed in
   process, mostly by small changes, some of them in the developer's own terminal-browser fork.
3. **Viewers with their own viewports already fit the in-process design.** The renderer takes the
   viewport as an argument (`terminal-view/src/main/java/com/termux/view/TerminalRenderer.java:1041`),
   so a live Overview card for a terminal is a second, scaled draw of the same emulator, no
   second parser. Linux windows need the host to fill a second, small Surface (or share a
   `HardwareBuffer`) for the card; the X11 Display needs a capture path of its own.
4. **Recommendation:** measure first (section 7). Then, in order: fix the kitty frame path, move
   parsing off the main thread behind a one-owner snapshot, build live Overview cards per content
   kind, and only then decide on a session-server process, judged by crash data and the value of
   remote attach. A compositor-like "scene process" that owns all content as GPU buffers is not
   recommended: it breaks glass over content and costs a full-resolution buffer chain per window.

The Wayland question, answered in section 3: **one shared compositor** (the Wayland host in the
`:linuxwindows` process) serves every Wayland app, and **one shared rootless Xwayland** serves every
X11 app under Wayland Display. Duplicates exist only for whole desktops (a rootful Xwayland per
running desktop, one at a time) and for the separate X11 Display server.

## 2. How it works today

### 2.1 Processes

```
 launcher package uid (all killed by force-stop and app update)
 ├── main process ── TermuxActivity (UI), TermuxService (every shell's PTY + emulator)
 │                   AndroidManifest.xml:410-413 (no android:process)
 ├── :linuxwindows ─ LinuxWindowsService → libtlwayland (smithay host), Xwayland child,
 │                   apps it runs itself (LinuxAppChildren ProcessBuilder)
 │                   AndroidManifest.xml:188-192; LinuxWindowsService.java:20-29;
 │                   LinuxAppChildren.java:67; ILinuxWindows.aidl:185
 ├── :tai_runtime ── on-device models; AndroidManifest.xml:440-444
 ├── termux-x11 <pkg> (app_process) ─ Xlorie X server for X11 Display, Binder to the activity
 │                   X11ServerProcesses.java:20-25; x11-server/UPSTREAM.md "Why the module exists"
 └── shells and their children (forked from the main process; Linux apps run "as a Termux task"
                     WaylandAppRunner.java:33-37), Electron for terminal-browser, Xwayland(s)
```

`minSdkVersion=26`, `targetSdkVersion=28`, `compileSdkVersion=36` (`gradle.properties:29-32`).
targetSdk only selects behaviour changes; it does not hide newer APIs from a device that has them
([uses-sdk](https://developer.android.com/guide/topics/manifest/uses-sdk-element)), so anything
above 26 needs an `SDK_INT` gate, not a targetSdk change (which AGENTS.md forbids).

### 2.2 Plain text terminals

```
 PTY master fd
   │  thread TermSessionInputReader[pid]: read ≤64 KB          TerminalSession.java:229-246
   ▼  copy 1: kernel → byte[64K] → ByteQueue (64 KB)          TerminalSession.java:68-74,239
 ByteQueue ── full queue blocks the reader (backpressure)
   │  at most one MSG_NEW_INPUT posted (AtomicBoolean)          TerminalSession.java:850-873
   ▼  MAIN THREAD, every session, on screen or not
 drainProcessOutputTurn: 16 KB slices until 4 ms spent         TerminalSession.java:731-738,810-828
   │  copy 2: ByteQueue → mReceiveBuffer (16 KB)               TerminalSession.java:755
   ├─ Standard (Java TerminalEmulator, default; docs/en/Terminal_Kitty_Protocols.md:377)
   │     "Terminal.append": parse into Java TerminalBuffer rows  TerminalSession.java:760
   └─ Fast (libghostty-vt 1.0, only in -Pghostty builds; terminal-emulator/build.gradle:88-103)
         "Terminal.append": JNI → ghostty parse (native rows)
         "Terminal.mirror": copy 3: changed screen rows → Java rows, once per turn
                            TerminalSession.java:776-784; GhosttyMirror.java:3-8
   ▼  notifyScreenUpdate → client.onTextChanged
 TermuxTerminalSessionActivityClient.java:300-320: no view, or a place off screen → deferred
   ▼  (only when seen) TerminalView.onDraw → "Terminal.render"   TerminalRenderer.java:1042
      rows recorded into three RenderNodes each                  TerminalRowNodes.java:9,32-34
      viewport = TerminalView.mTopRow (one view per session)     TerminalView.java:276;
                                                                 TerminalPaneController.java:2536
   ▼  RenderThread → GPU → SurfaceFlinger
```

Where a frame's cost lands: parsing on the main thread whenever bytes arrive, for every session;
recording and drawing only for panes on screen. A flooding session can take 4 ms of every main
thread turn, and N flooding sessions can take N × 4 ms because each posts its own turn
(`TerminalSession.java:850-873`) **[hypothesis: whether turns of several sessions land in one
frame interval is what the trace in section 7 shows]**.

### 2.3 Terminals with kitty graphics: the terminal browser

**Which package.** The browser on pong is **terminal-browser** from tlstore: zenbu-labs'
terminal-browser, built from the developer's fork `PickleHik3/terminal-browser` (branch `tl`)
by `tlstore/recipes/cross/build-terminal-browser.sh:1-33` (pin `TB_COMMIT=9ab31f8…`, v0.16.1,
`:50-55`). It is **not GPUI**: the page is drawn by Chromium through Electron's offscreen
rendering (Termux's `electron43`, `build-terminal-browser.sh:12-14`), and the browser chrome by
the **pixel** engine, a Rust crate on tiny-skia, taffy and fontdue
(`terminal-browser/pixel/engine/Cargo.toml`, workspace dependencies; `gpui` appears nowhere in its
`Cargo.lock`). The GPUI programs the launcher meets are Herdr and Zed
(`app/src/main/java/com/termux/app/wayland/WaylandDesktopServer.java:107-110`).

**How it emits frames** (pixel at the fork's checkout `c140fc1`):

| Question | Answer | Source |
|---|---|---|
| Protocol | kitty graphics, `f=32` RGBA, image id 1, cursor placement | `pixel-core/src/kitty.rs:103`; `terminal/present/full.rs:27-44` |
| Transport choice | probes shared memory, then file, else inline | `pixel-core/src/terminal.rs:635-667` |
| Transport on Android | **file** (`t=f`): no POSIX shm in the Android build, and the launcher answers `t=s` with ENOSYS | `build-terminal-browser.sh:15-17`; `KittyGraphicsProtocol.java:394-396`; `ghostty_jni.c:2094-2096` |
| Frame files | 8 slots, mmapped, in `std::env::temp_dir()` = `$TMPDIR` = `$PREFIX/tmp` on `/data` | `terminal.rs:713-738,1521`; `FrameFile` `terminal.rs:1618-1648` |
| Presenter | **Full** (whole frame) on this launcher: XTVERSION answers `termux-launcher(…)`, pixel reads the name as `termux` → `Identity::Unknown`, and Unknown does not take patches | `TerminalEmulator.java:825-836`; `present/mod.rs:152-168,47-57,72-95` |
| Bytes per frame | width × height × 4 of the pane's pixels: about 4.7 MB for a half-screen pane, 9.5 MB for a full-height one on a 1080-wide screen **[hypothesis: pane sizes]** | `present/full.rs:42` |
| Frame rate | the display's rate, else 60; 4 fps only when told it is hidden | `pixel/packages/pixel/src/web/frame-rate.ts:24-37`; `web/host.ts:380-382` |
| Hidden signal | arrives only from a hosting multiplexer (Herdr's hosted protocol), never from a plain terminal | `pixel-core/src/hosted.rs:159`; `engine/mod.rs:1038` |
| User override | Settings → Advanced: "Image transmission format" (auto/full/patched/animation), "Frame transport" | `terminal-browser/shared/src/config/settings.ts:99-141`; `config/render.ts:13-19` |

The kitty spec defines `t=d` direct, `t=f` file, `t=t` temporary file and `t=s` a "POSIX shared
memory object" the terminal must "unlink and close"
([kitty graphics protocol, the transmission medium](https://sw.kovidgoyal.net/kitty/graphics-protocol/#the-transmission-medium)).

**The launcher's side, Standard core:**

```
 Electron/Chromium paints (offscreen, CPU readback or shm)          copy A
   ▼ pixel composites chrome + page into its canvas (tiny-skia)     copy B
   ▼ straighten alpha, write into mmapped frame file in $PREFIX/tmp copy C (page cache, /data)
   ▼ APC "a=T,f=32,t=f,<path>" on the PTY (a few hundred bytes)
 MAIN THREAD, inside Terminal.append:
   readTransmissionFile: new byte[w*h*4], RandomAccessFile.readFully copy D
                         KittyGraphicsProtocol.java:405-461 (cap 16 MB, :29)
 ONE worker for ALL sessions (static single thread)              KittyGraphicsProtocol.java:34,72
   rawPixelsToArgb: new int[w*h]                                    copy E  :1896-1911
   Bitmap.createBitmap(int[])                                       copy F  :546-561
 RenderThread: drawBitmap of a new Bitmap → texture upload          copy G  KittyLayerPainter.java:150
```

**Fast core:** libghostty-vt reads the file itself during the parse (file medium on, shared memory
off: `ghostty_jni.c:2094-2131`), stores the image in its own storage (bounded by the same store
limit), and `GhosttyImages` turns placements on screen into Bitmaps on the main thread
(`GhosttyImages.java:8-27`). Copies D–G become: file → ghostty storage → Java Bitmap → texture
**[hypothesis: exact copy count inside libghostty-vt]**.

So each whole frame crosses about seven buffers of `w × h × 4` bytes between Chromium and the
GPU, three of them fresh Java allocations on our side, and the read (D) sits on the main thread.
At 60 fps a half-screen browser moves about 280 MB/s through each copy stage **[hypothesis]**.

### 2.4 Wayland and X11 windows

```
 client (wl_shm, or a linear dmabuf from Termux's Mesa)
   ▼ wl_surface.commit → host records it; one copy per tick, shown windows only
     paced.rs:1-11 (60 Hz default, the launcher's display period otherwise; :17-31)
     dmabufs re-read after commit (no fence on KGSL), content-hashed: paced.rs:51-63
   ▼ :linuxwindows compositor thread: copy to the window's Surface on the CPU
     ANativeWindow_lock → swizzle → unlockAndPost      wayland-host/src/android/window.rs:1,36-40,99
     pixels.rs:1-8 (formats); presentation.rs:1-8 ("a CPU copy … not a vsync, … no zero-copy flag")
   ▼ BufferQueue → launcher's TextureView (one consumer per window)
     ILinuxWindows.aidl:20-22,130; LinuxWindowsController.java:138,185
   ▼ launcher RenderThread composites the TextureView as a GPU texture into its window
   ▼ SurfaceFlinger
 X11 Display: Xlorie (app_process) renders into LorieView, a SurfaceView
     x11-server/src/main/java/com/termux/x11/LorieView.java:63 — composited by SurfaceFlinger
```

TextureView content "is composited into the view hierarchy with the GPU" and "every visible pixel
is composited twice"; SurfaceView gets "a separate composition layer" SurfaceFlinger may put on a
hardware overlay ([AOSP: TextureView](https://source.android.com/docs/core/graphics/arch-tv)).

### 2.5 Pictures and residency under Terl

Only the Workspace in front and its neighbours hold views; rings hot/warm/cold
(`project-docs/active/live-window-residency-2026-11-28.md:19-33,52-55`;
`app/src/main/java/com/termux/app/tiling/desktop/WindowResidency.java:5-18`). Overview and the
Switcher show still pictures: a terminal is drawn from its frame into a bitmap, a Linux window
read back with `TextureView.getBitmap`, one per frame at rest
(`WindowPictures.java:19-26,173,179`). The residency spec names "Live pictures in Overview" out of
its scope (`live-window-residency-2026-11-28.md:261`).

## 3. One compositor or many?

**One shared compositor for all Wayland apps.**

| Evidence | Where |
|---|---|
| The host is a process-wide singleton; a second start while one runs is refused | `wayland-host/src/android/mod.rs:34` (`static HOST: Mutex<Option<HostHandle>>`), `:113-122` ("already running") |
| It lives in one Android process, `:linuxwindows` | `AndroidManifest.xml:188-192`; `LinuxWindowsService.java:20-29` |
| One socket, `$PREFIX/tmp/wayland-0`, for every client | `WaylandAppRunner.java:47-53`; `LinuxWindowsEnv.java:22-26`; `docs/agents/linux-apps.md` "The display's address" |
| The launcher owns that socket from process start and hands it to the host on first connection | `WaylandSocketOwner.java:21-26` |
| A launch waits for the host, then gets the socket; one runner per process | `WaylandAppRunner.java:33-41` |
| Each window is one Surface handed to the same host | `ILinuxWindows.aidl:130` (`setSurface(long id, Surface)`) |
| X11 apps under Wayland Display share one rootless Xwayland spawned by the host | `wayland-host/src/android/xwayland.rs:1-12`; `linux-apps.md` ("The shared Xwayland takes the lowest free number") |

**Where a second server does exist, and what it costs:**

1. **A whole desktop under Wayland Display** (XFCE, LXQt, MATE, Plasma X11) runs its own
   **rootful Xwayland**, a client of the same host, on a display number from `:1` to `:32`
   (`WaylandDesktopServer.java:20-23,85-88,136`). Only one desktop runs at a time: opening a second
   asks to stop the first (`docs/en/Desktops.md:40-42`). Cost: one more X server process, the
   desktop's own window manager and compositor inside it, and one screen-sized window through the
   host's CPU copy like any app **[hypothesis: PSS of that Xwayland, to measure]**.
2. **X11 Display** is a separate display stack, the vendored Termux:X11 Xlorie server at `:0`
   (`WaylandDesktopServer.java:84-85`; `x11-server/UPSTREAM.md`), drawing into its own SurfaceView.
   It is a second display, not a second Wayland compositor; it costs its own server process and
   framebuffer when both displays are in use.
3. **A nested Wayland desktop** (sway, labwc, weston, niri) would be one more client of the same
   host, compositing its own apps first, often with pixman on the CPU
   (`docs/research/wayland-desktops-in-a-window-2026-11-26.md:31-48`). That is double composition by
   design; nothing ships it today.

So there is no per-app compositor to remove. The per-frame cost of Linux windows is the host's
CPU copy into each Surface plus the TextureView's second GPU composition, not duplicated servers.

## 4. Where the heavy scenario probably hurts (hypotheses)

Scenario: Claude Code (bursty full redraws), nvim (scrolling), browser 1 on screen animating,
browser 2 on another Workspace animating. Each item below is a hypothesis until section 7
measures it.

- **H1. Main-thread file reads of whole frames.** Each browser frame costs a `w×h×4` read on the
  main thread inside `Terminal.append` (Standard: `KittyGraphicsProtocol.java:405-461`; Fast:
  inside the native parse). Two browsers at 60 fps put about 120 such reads per second on the
  thread that also draws.
- **H2. The off-screen browser costs as much as the visible one.** It never learns it is hidden
  (2.3), every session parses whether seen or not (2.2), and so its frames are read and decoded
  though nobody draws them. Under the Standard core the Bitmap is even built
  (`KittyGraphicsProtocol.java:546-561`) for an image no view shows.
- **H3. Allocation churn and one shared decode thread.** Copies D, E, F are new Java arrays or
  Bitmaps per frame (tens of MB per frame pair, GBs per second across two browsers); the decode
  worker is one static thread for all sessions (`KittyGraphicsProtocol.java:34`). Expect GC
  activity on `HeapTaskDaemon` and a backlog on the worker.
- **H4. Whole frames where patches would do.** Pixel sends whole frames only because it does not
  recognise the launcher's XTVERSION name (2.3); with patches a mostly-static page would send a
  small fraction of the pixels (pixel tiles at 256 px, `present/tiles.rs:14`).
- **H5. Flash writes.** The frame files are a shared file mapping on `/data`; dirty pages are
  written back to storage periodically, so an animating page may write to flash continuously.
  Costs battery and wear, invisible in frame times.
- **H6. Parse turns stack up.** Claude Code bursts and nvim scroll output take their 4 ms turns
  beside the browsers' (2.2); frames that start late show as App Deadline Missed.
- **H7. Linux windows: CPU copy plus double composition.** Per visible window per tick, one CPU
  copy in `:linuxwindows` (2.4) and one GPU composition of the TextureView in the launcher's
  RenderThread. Matters for the scenario only if a Linux app is added.
- **H8. Memory.** Pixel itself allows 200 MB of terminal-side images per browser
  (`present/transmit_strategy.rs:20`); on our side the kitty stores are bounded
  (`KittyImageStore.java:33-45`; performance.md budget table), but transient per-frame arrays are
  not counted by any store.

## 5. Candidate backends

Common ground for all three: the launcher keeps its views, glass and residency rings; what
changes is who owns PTYs, who parses, and who holds pixels.

### 5.1 A — In-process, off the main thread, with viewers ("incremental")

**Shape.** Sessions stay in the main process. Each session (or a small pool) parses on a worker
thread; the main thread reads a snapshot. This is Ghostty's own model: a reader thread does "the
hot path in parsing VT sequences", the renderer reads terminal state under a mutex
([ghostty `src/termio/Thread.zig`](https://github.com/ghostty-org/ghostty/blob/main/src/termio/Thread.zig),
[`src/renderer/State.zig`](https://github.com/ghostty-org/ghostty/blob/main/src/renderer/State.zig)).
Here the one-owner handoff already exists for the Fast core: `GhosttyMirror` copies changed rows
into Java rows once per turn (`TerminalSession.java:776-784`); that copy becomes the swap point.
Kitty frames: read the file off the main thread, keep only the latest frame per image, skip
reading for panes no viewer shows (read at first show), one decode thread per session or a small
pool. Viewers: any view can render any session with its own `topRow`
(`TerminalRenderer.java:1041`), so two viewports of one session cost no second parser.

| For the user | |
|---|---|
| Gains | Typing and gestures no longer queue behind output parsing; an off-screen browser costs only its PTY bytes; independent scroll positions per view; terminal Overview cards live for free in parse terms. |
| Loses | A UI crash still ends every shell (unchanged); no remote attach. |
| Android | Nothing new: threads, `RenderNode` (API 29, already used: `TerminalRowNodes.java:3`). |
| Memory | Per session one back buffer of screen rows (cols × rows cells, tens to hundreds of KB) **[hypothesis]**; kitty churn falls because skipped frames allocate nothing. |
| Risk | The Java `TerminalEmulator` is single-threaded; parsing off-thread needs the Fast core's snapshot model or a lock on the Standard core. Every reader of emulator state (selection, find, links, accessibility, `launcherctl`) must go through the snapshot. |

**Live Overview with A.**
- *Terminals:* a card draws the same emulator through `TerminalRenderer.render` at its scale, or
  draws the view's row `RenderNode`s when the window is warm (API 29; a bitmap fallback below).
  Pixels: none retained beyond the card's own layer.
- *Kitty images:* the card draws the same Bitmaps already in the store at reduced scale.
- *Linux windows:* the host fills a **second, card-sized Surface** per window while Overview is
  open (a CPU scale-copy of 1/16 of the pixels at quarter size), or shares the window's latest
  frame as a `HardwareBuffer` the launcher wraps with `Bitmap.wrapHardwareBuffer` (API 29, already
  used in `PanelBackdrop.java:515-547`; `HardwareBuffer` is Parcelable over Binder from API 26:
  [NDK AHardwareBuffer](https://developer.android.com/ndk/reference/group/a-hardware-buffer)).
- *X11 Display:* one SurfaceView, one consumer; a card needs PixelCopy of the SurfaceView at a low
  rate, or a second output in Xlorie **[unverified: cost of PixelCopy on pong]**.
- *Far windows with no view:* terminals and kitty need only the emulator (always resident);
  Linux windows need the host to keep their last frame (it does: `ILinuxWindows.aidl:21-22`).

### 5.2 B — Session server process with viewers (the Rex shape)

**Shape.** A process of its own owns every PTY and an authoritative libghostty-vt state per
session (for restore, query answers while no viewer is attached, and scrollback). Viewers (the
launcher UI; later a desktop or ssh client) attach over a local socket or Binder. Two sub-shapes:

- **B-raw (Rex):** the server tees raw bytes; each viewer parses with its own libghostty-vt, and
  receives a state snapshot at attach, then history behind it. Parsing happens twice (server and
  viewer). coder/boo shows the same pieces: a daemon owns the PTY and a persistent `ghostty-vt`
  stream, passes output through byte for byte, and rebuilds the screen with libghostty's
  formatter on reattach ([coder/boo](https://github.com/coder/boo)).
- **B-state (WezTerm, mosh):** the server parses once and sends changed lines. WezTerm's mux codec
  has `GetPaneRenderChanges` answered with `dirty_lines` and `bonus_lines`
  ([wezterm `codec/src/lib.rs`](https://github.com/wezterm/wezterm/blob/main/codec/src/lib.rs),
  PDUs 24/25, struct at line ~915); mosh syncs screen state and may skip intermediate frames
  ([mosh.org](https://mosh.org/)). tmux control mode instead sends each pane's raw output, escaped,
  as `%output` with optional flow control (`pause-after`, `%extended-output`)
  ([tmux wiki: Control Mode](https://github.com/tmux/tmux/wiki/Control-Mode)).

On Android the server would be either an `android:process=":sessions"` service (Java + JNI, like
`:linuxwindows`) or a native daemon started from the prefix. Bytes to the viewer: Binder (oneway)
or a `LocalSocket`; for volume, a ring in `SharedMemory` (API 27,
[SharedMemory](https://developer.android.com/reference/android/os/SharedMemory); NDK `ASharedMemory`
from 26) with an eventfd wake. Kitty images: decoded once in the server into `HardwareBuffer`s
shared to viewers, or each viewer reads the files itself (same uid), duplicating storage.

| For the user | |
|---|---|
| Gains | Shells survive a crash of the UI process (the home screen falls over, the sessions do not); remote attach and a second device's viewer become possible; the UI process can be restarted to shed memory. |
| Loses | Force-stop and updates still end every shell (same uid, every process); a second process's baseline memory; added latency on every keystroke echo (one more hop); two parsers per session in B-raw (CPU and battery). |
| Android | Allowed. The server should be a foreground service or Android may kill it under memory pressure; shells forked by it are still "phantom processes" subject to Android 12+'s phantom-process limits as today ([agnostic-apollo, phantom processes](https://github.com/agnostic-apollo/Android-Docs/blob/master/en/docs/apps/processes/phantom-cached-and-empty-processes.md)). |
| Memory | A Java service process costs its ART baseline **[hypothesis: use `:linuxwindows`' PSS as the proxy]**; a native daemon costs little beyond session state. B-raw doubles screen and scrollback state per attached session unless the viewer keeps only the screen and streams history on demand. |
| Risk | Every launcher feature that reaches into a session (OSC handlers, notifications, program status OSC 7501, agent fields like `TerminalSession.mAgentName` at `TerminalSession.java:60-64`, the panes API, `launcherctl`) must cross the process line. |

**Live Overview with B.** No easier than A for terminals (the viewer still draws), and harder for
kitty if images live in the server. Its own contribution is that a far window's state exists
somewhere without a view, which A already has.

### 5.3 C — A scene process that owns all content as GPU buffers

**Shape.** Extend `:linuxwindows` into a scene server that owns every window's pixels: Wayland
windows as today, terminals drawn by a GPU text renderer in that process, kitty images uploaded
there. Each window is a `SurfaceControl` layer the launcher positions (Java `SurfaceControl` API
29, `Transaction.setBuffer`/`setScale`/`setCrop` API 33:
[SurfaceControl.Transaction](https://developer.android.com/reference/android/view/SurfaceControl.Transaction);
NDK `ASurfaceControl_create`/`ASurfaceTransaction_apply` API 29:
[surface_control.h](https://developer.android.com/ndk/reference/group/native-activity)), or embedded
views through `SurfaceControlViewHost` and `SurfaceView.setChildSurfacePackage` (API 30:
[SurfaceControlViewHost](https://developer.android.com/reference/android/view/SurfaceControlViewHost)).

| For the user | |
|---|---|
| Gains | One composition (SurfaceFlinger) instead of TextureView's two; a UI crash keeps the pictures and sessions; a live Overview could reference the same buffers (a buffer shown on two layers **[unverified]**). |
| Loses | **Glass over content breaks:** the launcher's glass samples its own HWUI content, and "Android has no public call that blurs a child layer's background" (`DisplayKeyboardBlur.java:40-42`, which uses hidden calls for its one layer). Physical glass by default is a decided stance. Every terminal feature drawn by HWUI today (RenderNode rows, effects, cursor trail, find overlay) is rewritten. Devices below 29/33 keep the old path, so both paths live forever. |
| Android | Allowed on pong (Android 16); partial below API 33 (position and crop are hidden before 33, `DisplayKeyboardBlur.java:64-66`). No public API wraps an arbitrary dmabuf fd as an `AHardwareBuffer` **[unverified]**, so Wayland's CPU copy stays unless clients allocate AHardwareBuffers. |
| Memory | Per window a buffer chain at full resolution: about 10 MB per 1080×2400 buffer, ×3 for triple buffering, ≈31 MB per full-screen window, counted as graphics in PSS; four windows ≈ 124 MB against an idle baseline of about 207 MB (`docs/agents/performance.md`, baselines table) **[hypothesis]**. |

### 5.4 Side by side

| | A in-process | B session server | C scene process |
|---|---|---|---|
| Smooth heavy scenario | yes, if H1–H6 are the cost | no direct effect | only if composition is the cost |
| Shells survive UI crash | no | yes | yes (if it also owns PTYs) |
| Independent viewports | yes | yes | yes |
| Remote attach | no | yes | no |
| Live Overview, terminals | cheap | cheap (in the viewer) | cheap |
| Live Overview, Linux | second small Surface or shared buffer | same as A | native |
| Live Overview, X11 Display | PixelCopy or Xlorie change | same | same |
| Glass over content | unchanged | unchanged | broken without hidden APIs |
| New memory | small | a process + duplicated state | a buffer chain per window |

## 6. Recommendation and order

Build A in steps, each usable alone; decide B on evidence; do not build C.

1. **Measure** (section 7), on the current build, both engines. Nothing else is decided before it.
2. **Kitty frames, cheapest first.**
   a. In the fork, let pixel recognise the launcher (`parse_xtversion`, `present/mod.rs:152-168`) as
      a terminal that takes patches, or ship `render.presenter=patched` as the tlstore default;
      the A/B is a setting today (`settings.ts:117-129`), so measure before changing code.
   b. Tell programs a pane is hidden. Pixel already drops to 4 fps when told (`web/host.ts:380-382`);
      it hears only Herdr's hosted protocol. A launcher private mode like the existing 5523
      (`TerminalEmulator.java:352`) plus a fork change, or focus events (mode 1004), would carry it.
   c. Read `t=f` frames off the main thread, keep only the latest per image, and do not read for a
      pane no viewer shows; give each session its own decode lane.
   d. If H5 holds: support `t=s` with Android shared memory (an ashmem/memfd fd the program names;
      the spec's POSIX name does not exist in bionic), or move frame files to a path backed by
      memory **[unverified: which]**.
3. **Parse off the main thread** behind the mirror's one-owner swap, Fast core first; the Standard
   core keeps the main-thread path until the snapshot model covers it. Parity test per AGENTS.md's
   "one owner per two-phase number".
4. **Live Overview, per kind:** terminals as second draws (row nodes when warm, emulator draw when
   cold); Linux windows through a card-sized Surface the host fills only while Overview is open;
   X11 Display by PixelCopy at a low rate, or schematic until measured. All or nothing, as the
   developer wants: ship when all three kinds pass the thresholds.
5. **Then decide B.** If UI-process crashes are frequent enough to matter (ApplicationExitInfo
   counts), or remote attach is wanted, build B-raw with a native daemon, using step 3's snapshot
   as the attach payload. Otherwise stop at A.

## 7. Measurement plan for pong

Ask before touching pong (AGENTS.md); run with the developer's go, on a staging build
(`:app:assembleStaging`), once with Standard and once with Fast (`-Pghostty=true`). Read the
display's active rate and name it beside each frame number (performance.md).

### 7.1 Scenario (scripted, repeatable)

- **W1** (Workspace in front): column 1 Claude Code **replayed**: record one real session's PTY
  output once with `script -t`, replay it at recorded speed with `scriptreplay` in a pane (plus one
  live run for realism); column 2 `nvim` on a 20 000-line file scrolling one line per 16 ms
  (`:call timer_start(16, {-> execute("normal! \<C-e>")}, {'repeat': -1})`); column 3
  terminal-browser on a **local** HTML file with a full-pane CSS animation (no network).
- **W2** (not a neighbour of W1, so cold): a second terminal-browser on the same file.
- Phases, 60 s each: P0 idle (only shells); P1 text (replay + nvim); P2 + browser 1; P3 + browser 2
  off screen; P4 swipe W1↔W2 with a `scripts/perf-frametime.sh` scenario; P5 open Overview 10 s;
  P6 add one animating Wayland app (for example `weston-simple-shm`) on W1.
- Repeat P2–P3 with terminal-browser's "Image transmission format" set to **Patches**, then
  **Whole frame** (the H4 A/B, no code change).

### 7.2 Trace config (perfetto)

```
buffers { size_kb: 131072 fill_policy: RING_BUFFER }
data_sources { config { name: "linux.ftrace" ftrace_config {
  ftrace_events: "sched/sched_switch" ftrace_events: "sched/sched_wakeup"
  ftrace_events: "power/cpu_frequency" ftrace_events: "power/cpu_idle"
  ftrace_events: "writeback/writeback_dirty_page"
  atrace_categories: "gfx" atrace_categories: "view" atrace_categories: "input"
  atrace_categories: "sched" atrace_categories: "freq" atrace_categories: "dalvik"
  atrace_apps: "<package>" } } }
data_sources { config { name: "android.surfaceflinger.frametimeline" } }
data_sources { config { name: "linux.process_stats" process_stats_config {
  scan_all_processes_on_start: true proc_stats_poll_ms: 1000 } } }
data_sources { config { name: "linux.sys_stats" sys_stats_config {
  meminfo_period_ms: 1000 vmstat_period_ms: 1000 } } }
duration_ms: 70000
```

Existing sections to read: `Terminal.append`, `Terminal.mirror` (`TerminalSession.java:760,778`),
`Terminal.render` (`TerminalRenderer.java:1042`), `Panes.render`, `Terminal.scrollCache.*`, `Wall.*`.
**Sections to add first** (one commit, logging build, no behaviour change): `Kitty.fileRead` around
`readTransmissionFile`, `Kitty.decodeRaw` on the worker, `GhosttyImages.bitmap`, and in the Rust
host an `ATrace_beginSection` around the per-window copy (`window.rs:99`), so H1, H3 and H7 have
numbers.

Beside the trace: `dumpsys meminfo` for the main process, `:linuxwindows`, Electron and Xwayland at
the end of each phase (TOTAL PSS, Graphics); `/proc/<electron pid>/io` `write_bytes` and the block
device's sectors written before and after P2 and P3 (H5); `dumpsys gfxinfo <package>` per phase;
`terminal.state` → `performance` with `resetPerformance` first (performance.md).

### 7.3 Metrics and go/no-go thresholds

Baselines from `docs/agents/performance.md`: heavy terminal output median frame 5 ms, under 3%
janky; frame budget 11.1 ms at 90 Hz.

| Decision | Metric | Go if | No-go if |
|---|---|---|---|
| Step 2a (patches) | pixels read per second and P2 jank, Patches vs Whole frame | Patches cuts bytes read by half or more with no drawing faults | no change, or artefacts in the launcher |
| Step 2b (hidden signal) | P3: kitty frames parsed per second for the hidden pane | above 1 per second | already near 0 |
| Step 2c (latest-only, off-main reads) | `Kitty.fileRead` share of main-thread time in P2–P3; GC slices on `HeapTaskDaemon`; decode worker busy % | file reads above 10% of main-thread time, or GC above 5% of wall, or the worker above 50% busy | all three below half those |
| Step 2d (shared memory frames) | Electron `write_bytes` and device sectors written per minute in P2 | above 50 MB per minute of animation | under 5 MB per minute |
| Step 3 (parse off main) | `Terminal.append`+`Terminal.mirror` share of main-thread time in P1–P3; App Deadline Missed frames whose main-thread work overlaps an append | append above 25% of main-thread time, or above 5% App Deadline Missed with append as the overlap | append under 10% and jank under 3% |
| Step 4 (live Overview) | P5 with live cards prototyped: frame p90 and jank while Overview is open; added PSS | p90 ≤ 11.1 ms, jank ≤ 3%, added PSS ≤ 15 MB (the live-glass worst case, performance.md rule 3) | any above |
| B (session server) | (i) UI-process deaths per week from `ApplicationExitInfo`; (ii) a prototype tee through a second process: added keystroke-to-echo p99 (`LatencyProbe`), CPU of the tee under a flood | crashes weekly or remote attach wanted, **and** added p99 ≤ 2 ms and tee CPU ≤ 5% of a core | either latency or CPU above, or crashes rare and no remote use |
| C (scene process) | P6: RenderThread `DrawFrame` time with Linux windows on screen vs none; host copy time | TextureView composition above 3 ms per frame **and** glass over windows can be dropped | otherwise (expected) |

A change that moves a baseline the wrong way by more than its noise is red (performance.md,
"Done").

## 8. Open questions and what could not be verified

**Open questions for the developer.**

1. Is shells surviving a UI crash worth a second process when force-stop and updates still end
   them? How often has the main process crashed on pong lately?
2. Is remote attach (a laptop or a second phone viewing pong's sessions) a goal? It is B's main
   gift.
3. May the fork's pixel treat `termux-launcher` as a patch-taking terminal, and may the launcher
   define a private "pane hidden" mode for programs?
4. Should Overview's live X11 Display card wait for a measured PixelCopy cost, or stay schematic
   while the other kinds go live?
5. Should the Standard core get the off-thread parse, or should Fast become the default first?

**Not verified.**

- The Rex architecture quote has no primary source; it rests on a third-party review.
- Every number marked [hypothesis]: pane pixel sizes, copies per frame inside libghostty-vt,
  allocation rates, flash writes, process PSS, GPU buffer counts.
- What frame rate Electron's headless display reports on pong (pixel uses the display's rate,
  else 60), and whether Electron 43's shared-memory offscreen mode works under Termux.
- That terminal-browser on pong really runs the Full presenter over file frames: read from code
  only; pixel logs "presenting frames as …" and "frames go through …" at start (`terminal.rs:648-655`,
  `present/mod.rs:219-223`), which the measurement run should capture.
- Whether one `AHardwareBuffer` can be shown on two SurfaceControl layers at once; whether any
  public API imports a dmabuf fd as an `AHardwareBuffer`.
- `ASurfaceTransaction_setBuffer`'s exact API level (its page was truncated; the header family is
  API 29).
- Zellij's and kitty's internals were not read at the source; they are not cited.
- The phantom-process limits come from a community doc, not an Android page.
