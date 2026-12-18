# Linux apps on the GPU for less battery: what was built, measured and decided (2026-12-17/18)

The record of two days' work on getting Linux app windows to the screen without a copy, per GPU way,
and on the flows that set it up. Decisions live in ADRs 0058-0062; this note keeps the measurements,
the dead ends and the reasons, so nobody re-runs them. All device numbers are from pong (Adreno 730,
Turnip names it 725; Android 16; Wayland Display) unless a line says otherwise.

## 1. What shipped (v2-redesign, pushed)

| Merge | What a user gets |
|---|---|
| 1790ec492c | Host-lent GPU buffers (M2, ADR 0059): Turnip-Zink apps draw straight into buffers the window's own layer shows. |
| 89cdbb9f51, da4b2abb10 | Per-phone proof (ADR 0060): the benchmark's less-battery check (`lent_pass`) and the Graphics page mark "Less battery, same smoothness". |
| 889efd7f17 | Firefox and GTK windows get their own layers (ADR 0062): shadows, rounded corners and a content subsurface no longer refuse promotion. |
| 90f3d226bc | Virgl apps draw into CPU-writable lent buffers (ADR 0061, `tl_buffer_pool_v1` v2 `allocate_cpu`). |
| 584ac08e02 | Firefox draws in software on Phone's OpenGL (virgl / virgl-angle) when its Graphics row follows. |
| 81ae3592f0 | Set up Linux apps: a display step (Wayland recommended), the add-on installed under Wayland, a graphics check on the home screen after Done; display-switch card and row hint. |
| d5415644a1 | First Graphics-page fix (battery pass moved to home) — superseded by b066718454. |
| bc1fdcd9dd | A failed package upgrade no longer stops the benchmark, setup, desktop installs or Mesa first-run setup; store add-ons install after the package steps. |
| b066718454 | The Graphics page benchmark runs on the home screen under Wayland, screen kept on, interrupted runs keep earlier results. |
| 523f96ed2a | A way too slow in a window is not marked less battery. |

tlstore: `mesa-wayland-egl` 26.3.1 **+tl.5** (tl-gl-check test program) and **+tl.6** (virgl lent
Mesa, patch 0004: binds `tl_buffer_pool_v1` v2 only when offered, mmaps the dma-buf with
`DMA_BUF_IOCTL_SYNC`, NEON R/B swap, never reads the previous frame back for lent buffers) are live.

## 2. Measurements

### Turnip-Zink, lent (M2)
- `--lent-check`: posts=1076 lent=942 pattern=ok. Pass rule (benchmark `lent_pass`): lent >= 60,
  lent*2 >= posts, pattern ok.
- A drawer-launched Firefox gets lent buffers even with `MESA_VK_WSI_DEBUG=sw`.

### Firefox / GTK own layers (ADR 0062)
- What they send (WAYLAND_DEBUG): GTK3 mousepad = one shm surface incl. 20 px shadow margins, opaque
  region = the geometry exactly. Firefox = root shm frame+shadows, one desync content subsurface of
  LENT buffers exactly on the geometry, a 2x2 lent surface at (-200,-200); both opaque except 8 px
  rounded corners.
- After: Firefox promoted, content subsurface lent 1673/1762, then 1929/2012 after the corner fix;
  host 1.07 ms/frame, 18 % of a core; corners clean. mousepad and gtk3-widget-factory promoted
  (copied, CPU-drawn); menus fall back to composing and come back.

### Virgl (Phone's OpenGL), es2gears 519x275, % of one core (app / server / host = total)
| Build | App | Server | Host | Total |
|---|---|---|---|---|
| copied, before | 14.4 | 29.1 | 29.0 | 72.5 |
| lent, read-back skipped (8108f4b) | 20.7 | 28.9 | 21.0 | 70.6 |
| lent, NEON swap (f571be2) | 17.8 | 29.8 | 22.2 | 69.8 |
| copied, same session | 13.6 | 28.1 | 29.6 | 71.3 |

The host saves ~7 points; the app pays part back for the R/B swap; the server dominates. tl-gl-check
under virgl: 953/1083, 745/870, 655/782 lent, pattern ok (three builds).

### Where host time goes (perfetto, tl-gl-check at 90 fps)
- A lent post (`Wl.postLent`) = 1.22 ms: build 0.09 + `ASurfaceTransaction_apply` 1.07, of which 0.87
  is the synchronous binder call to SurfaceFlinger; only ~0.36 ms is on-CPU. **Nothing to trim.**
- Host CPU by thread: main 11.9 %, AChoreographer relay 4.2 %, binder callbacks 3.3 %.
- Parked idea: take vsync on the main thread (removes the relay thread's hop).

### CPU-drawn GTK (mousepad, typing)
- The copy is already damage-limited: `Wl.copy` 0.2 ms/frame.
- `AHardwareBuffer_lock` of the whole 2.3 MB buffer: 0.44 ms CPU/frame (more than the copy).
- Tried locking only the damage rect (`FramePool::region`): 0.59 ms — no change (noise). Qualcomm
  gralloc ignores the rect. **Dropped**; Mali unmeasured.

### Virgl render server (step 0)
- Per thread: server main 14.2 % user + 13.7 % kernel; vrend-sync 1.7 %; es2gears 7.1 % user + 6.1 % kernel.
- strace (8 s): futex dominant; per frame memfd_create + ftruncate + mmap + munmap + sendmsg (a fresh
  shared block each frame), ~60 syscalls/frame.
- simpleperf, server: libc self 60 % (ioctl 21, read 8.5, memcpy 7.5, memset 2.5);
  `virgl_renderer_transfer_read_iov` 40 % inclusive; Adreno `gsl_command_issueib_sync` ~20 %; a
  libvirglrenderer loop ~7.7 % (likely the BGRA swizzle). App: memcpy 26.6 %, socket I/O ~27 %.
- Conclusion: the synchronous GPU read-back (glReadPixels) is the big item; copies/swizzle are ~11 %.

### Benchmark windows from Settings vs home (12-18)
| Way | in a window, from Settings | in a window, on home | X11 window |
|---|---|---|---|
| software | 2 | 18-19 | 20-25 |
| turnip-zink | 3 | 129-131 | 211-225 |
| virgl | 3 | 74-76 | 88-89 |
Hidden windows get only keep-alive frame callbacks, so a benchmark run under Settings judged every GPU
way "too slow in a window", dropped the proofs and wrote software into `x11-gpu.env`. Off-screen
scores: software 15-19, turnip-zink 188-216, virgl 197-207 (the two GPU ways trade places run to run).
Lent check on home: Adreno driver ~430/560, Phone's OpenGL ~370-430/470-570, both pattern ok; the
check reused a running virgl server with mousepad on it (same pid, both alive).

## 3. Findings that changed the plan
- **Firefox on virgl draws black/white tiles** with lending on, off, and on stock Termux Mesa: its GL
  renderer on virgl is broken, independent of this work. Correct with `gfx.webrender.software=true` or
  the Software way's env; on virgl-angle it fell back to software by itself on Adreno (unverified on Mali).
  Hence 584ac08e02. Not covered: Firefox inside a desktop session or from a shell.
- **A stale Firefox parent** (`firefox --no-remote…`) survives a kill of `/usr/lib/firefox/firefox`
  children, so the next launch joins it silently: kill every `pgrep -f firefox` pid and the profile
  locks before a Firefox test. This produced one false conclusion before it was caught.
- **Termux's pacman repo mid OpenSSL 4 rebuild** made every `pacman -Syu` fail, which stopped the
  benchmark at step 2/8 and skipped the store add-ons chained behind it (`&&`) — why pong never got
  `pulse-aaudio-sink`. Rule now: a failed upgrade never stops a flow; installs are still tried and only
  an install failure stops it, naming the package. Accepted risk: a partial upgrade on pacman (a
  broken candidate just scores as failed in the benchmark).
- **procps rejects `ps -o ARGS`** (uppercase); toybox takes both. Termux's `ps` is procps: use `args`.
- **`X11CliInstaller.VERSION` must be bumped** with the pinned sha256 whenever `x11-gpu-setup.sh`
  changes, or phones keep the old script (VERSION now 36).
- **Monitoring traps:** `pgrep -f NAME` over ssh matches its own command line; a log grep for "could
  not" matched the previous run's text. Watch the screen and the run's final summary line instead.

## 4. Research not acted on: removing virgl's read-back
Options studied (virglrenderer b8fcefb, Mesa df4f595, termux-packages ec2f1e9):
- **b1** RGBX front buffer: the server's glReadPixels then needs no temp/calloc/swizzle and the client
  no R/B swap. One Mesa patch + a tiny virglrenderer-android change. Saves roughly the ~11 % copy/swizzle.
- **b2** the server reads straight into the lent buffer (new vtest command passing the fd): removes the
  client's two copies. ~250 + ~100 lines.
- **a** render into a host-lent AHardwareBuffer (EGLImage colour attachment, native fence back to the
  host): the only route that removes the GPU read-back stall. ~1000-1500 lines across Mesa,
  virglrenderer-android and the host; unknowns: AHB as render target under system EGL and ANGLE on
  Adreno/Mali, native-fence support. Spike it server-only first.
- Not Venus. The Mali Vulkan wrapper (ADR 0060) stays the alternative to (a).
Target if pursued: server < 10 %, app < 8 %, total < 40 % (vs ~70 %).

## 5. Design decisions (the developer's)
- Adreno: lent buffers on every Turnip GPU, proven per phone; no model list.
- Mali: build `vulkan-wrapper-android` in tlstore, checked by a tester. Virgl-angle (Mali's first pick)
  now lends too, which may cover Mali before the wrapper.
- Graphics page label: pill "Less battery, same smoothness", line "Linux apps draw in step with your
  screen's refresh rate and use less battery."
- Setup: fold the graphics check into Set up Linux apps (keep the Graphics page for manual choice);
  recommend Wayland; run the check on the home screen after Done.
- Display switch with missing pieces: a card (Set up / Not now) and a row hint until set up.
- Graphics page benchmark: "Run it all on home" (over splitting it between Settings and home, or
  pacing hidden windows).
- Only an Automatic pick follows a check; a manual pick stays.

## 6. Owed
- Device: the benchmark-finished notice (not yet seen); Mali tester for virgl-angle lent, Firefox on
  virgl-angle, and the wrapper; re-running Set up Linux apps installs `pulse-aaudio-sink` on pong.
- A results file from VERSION 35 can carry a too-slow way's proof through an interrupted run (dev
  phones only) until the next full run.
- Ideas parked: vsync on the main thread; virgl b1/b2/a; the second Linux window on its own page
  showing blank (unfiled).
