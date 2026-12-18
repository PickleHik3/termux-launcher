# Linux windows on their own layer: options and a recommendation

Design proposal, 2026-12-01, read-only, on `perf/lw-trace` at `9195440d4`. Nothing built, no
device touched. AOSP line numbers are from `main` as fetched today (frameworks/base,
frameworks/native). **[unverified]** = no primary source or measurement; **[inference]** = reasoned
from source, not measured.

## 1. The problem

Each Linux window is a `TextureView` (`LinuxWindowsController.java:262-277`) fed by the `:linuxwindows`
compositor, which locks the view's `Surface`, copies the client frame and posts it
(`wayland-host/src/android/window.rs:150-200`). The spike (`87875d017`) put the window on a
`SurfaceView` instead. On pong, two rounds:

| | TextureView | SurfaceView |
|---|---|---|
| Native GL window, frames shown (84-86 posted) | 67/s | 86/s |
| Same, beside a scrolling launcher terminal | 43-51/s | 88/s |
| GTK app posting 60/s | 46/s | 60/s |
| Launcher main + render thread, one animating window | 380-510 ms/s | 13-15 ms/s |
| Total CPU, one animating window | 1.39-1.90 cores | 1.13-1.60 cores |

A separate layer shows every frame, frees the launcher's UI thread and saves about a quarter of a
core. It breaks: the departure picture and Overview cards (`TextureView.getBitmap`,
`WindowPictures.java:171-173`), rounded corners, tilt / alpha / sink dim during motion, a blank
frame whenever a page leaves, a Float hides or a window is reparented, and pane glass behind
translucent pixels (the spike hand-off lists ten items with lines).

The 84-86 posts/s match the old 11.2 ms timer; the vsync tick (`9195440d4`) landed after these
rounds and its effect on TextureView delivery is unmeasured.

## 2. Why the TextureView loses frames (read this first)

Traced through AOSP:

1. The compositor's post lands in a `SurfaceTexture` whose frame listener runs on the launcher's
   **main thread** (`TextureView.java:481`, handler `mAttachInfo.mHandler`). It only sets a flag and
   calls `invalidate()` (`TextureView.java:922-926`). Nothing is latched until the next launcher
   frame draws the view (`applyUpdate`, `TextureView.java:434, 549-566`).
2. The queue drops frames. TextureView's `SurfaceTexture` is app-controlled
   (`android_graphics_SurfaceTexture.cpp:285-289`, `isControlledByApp = !singleBufferMode`), the
   `Surface` handed to the host is producer-controlled-by-app (`android_view_Surface.cpp`,
   `new Surface(producer, true)`). On connect that sets `mQueueBufferCanDrop`
   (`BufferQueueProducer.cpp:1440-1446`), so a second post before the first is latched **replaces
   it** (`:1066-1069, 1097-1113`). HWUI then "discards all but the last frame" anyway
   (`DeferredLayerUpdater.cpp:168-171`).

So **a TextureView shows at most one post per launcher frame that actually draws.** Frames are lost
in two ways:

- **The launcher draws fewer frames than the host posts.** On Android 15+ a view that is invalidated
  votes a frame-rate category: a large view votes NORMAL (60 Hz) when the
  `toolkitFrameRateDefaultNormal` flag is on, else HIGH (`View.java:25796-25803`); intermittent
  updates vote at most NORMAL (`View.java:34207-34219`); and TextureView itself votes NORMAL
  whenever its frames are more than 15 ms apart (`TextureView.java:900-906`), which is exactly a
  60 fps GTK app. Whether pong's ROM ships those flags, and what rate the display actually ran
  during the rounds, is **[unverified]**. It would explain 46 of 60 shown (beat between a 60 Hz
  launcher and an 11.2 ms timer) **[inference]**.
- **The main thread is late.** In the mixed phase the main thread ran at 636 ms/s with 60% of frames
  past deadline; every missed launcher frame collapses two posts into one. Nothing inside
  TextureView fixes this: its latch is tied to the UI thread's draw.

**Cheap fix, inside TextureView (pong, API 35+):** ask for the rate. Either
`TextureView.setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_HIGH)` (public, API 35,
`View.java:34374`) while frames flow, or `ANativeWindow_setFrameRate` (NDK API 30) from the host on
the TextureView's window, which TextureView forwards to `setRequestedFrameRate` when the toolkit flag
is on (`TextureView.java:482-489`). Plus post at most once per launcher frame, early in it, which
the vsync tick now does **[inference]**. This can recover the 67→84 and 46→60 gaps **if** the
launcher was rendering below 120 Hz; it does nothing for the main-thread stalls (43-51/s) or for the
380-510 ms/s of launcher work per animating window. It is the first measurement to make, because it
is a few lines and changes no look. Cost: the display holds 120 Hz while a Linux window animates
(battery), which performance rule 5 favours over a lower rate.

Also unexplained: 380-510 ms/s of main + render thread for one TextureView is 4-6 ms per frame,
far more than re-recording one display list. Something else probably redraws per frame (pane glass
re-recording, pre-draw listeners) **[unverified]**; the rounds ran a debuggable staging build, which
inflates Java. A release-type trace of one TextureView frame would show whether a launcher-side
fix exists before any layer work.

## 3. Options

### A. Stay on TextureView, made cheaper

- **User gets:** everything looks as today; frame delivery up to the window's posting rate where the
  launcher was voting low (if section 2's hypothesis holds).
- **User loses:** nothing new. Keeps the UI-thread coupling: a busy terminal still halves a GUI
  window, and every animating window still costs 0.4-0.5 core of launcher work.
- **Build:** a frame-rate request in `Win` (`LinuxWindowsController.java:262-277`) or in
  `window.rs`; a release-build trace of the launcher's per-frame work.
- **Risk:** low. **Unverified:** the ROM's flags; that the vote lifts the display rate.

### B. Promote at rest (hybrid)

The window stays a TextureView in every moving or composed state and gets a `SurfaceView` layer
only while it is settled, shown, posting frames and opaque. Idle windows never promote: a
TextureView with no new frames costs nothing (performance rule 1).

**Precedent.** In this repo: the Display page already does the inverse with `SurfaceStandIn`
(`wall/SurfaceStandIn.java:5-55`): live SurfaceView at rest, a still copy through each motion, with
a 160 ms cover backstop and a 300 ms swap backstop. Chromium promotes video from a SurfaceTexture to
an overlay only after 10 consecutive promotable frames and 2 s since the last unpromotable one
(`promotion_hint_aggregator_impl.cc:18-27`; chooser in `android_video_surface_chooser_impl.cc`).
Flutter's hybrid composition and Media3's surface switching are related but not runtime promotion
at rest **[unverified, from memory]**.

**What decides "settled"** (a pure policy, say `LinuxLayerPolicy`, fed through a Host, tested like
`PageStillPolicy`):
- the wall at rest: `!PaneWallLayout.isMoving()` (`:1334`, drag, slide, Overview settle) and offset
  0, landed via `Listener.onWallCellSettled` (`:106`);
- not in Overview and no Workspace move: `TilingDesktopView.isMoving()` (`:550`);
- no sink dim or offscreen layer on the page (`PaneWallLayout.java:3396-3401`), no press tilt
  (`PaneContentFrame.java:558-600`), no Float animating, no `LinuxCarry`;
- no open `GeometryScheduler` transition (`settle`, `GeometryScheduler.java:354`) or keyboard
  reveal swipe (`PaneWallLayout.java:2937`). A plain resize need not demote: SurfaceView geometry is
  synchronous with view drawing since API 24 (SurfaceView reference) and the host's buffers scale to
  the window **[inference]**;
- the window's last frames are opaque (`PixelFormat.opaque`, `wayland-host/src/pixels.rs:13-22`),
  nothing translucent or another Linux window overlaps it, and it posted steadily for a dwell
  (Chromium's 2 s is a starting point).

**The swap without a visible frame.** The host draws into one `NativeWindow` per window and, given a
fresh Surface, repaints the held buffer on its next tick (`host.rs:1139-1147`). Each consumer has
its own BufferQueue, so one producer cannot feed both; the host must either re-point or post twice.
- *Promote:* add the SurfaceView below the TextureView in the slot. Its hole is covered by the
  TextureView drawn after it, so nothing changes on screen. On `surfaceChanged`, the host feeds both
  targets for a few frames; once the SurfaceView has drawn (a new oneway callback, e.g.
  `onPresented(id, generation)`, interface version bump), the TextureView goes INVISIBLE, which
  removes its frame listener (`TextureView.java:518-531`), and the host drops it. Backstop: if the
  layer has not drawn in 300 ms, abandon the promotion and keep the TextureView. A failed gate
  leaves today's state, never a black window.
- *Demote (motion starts):* the motion never waits. The SurfaceView stays up and follows translation
  and scale. The host takes the TextureView's Surface back; on the first `onSurfaceTextureUpdated`
  (already wired, `LinuxWindowsController.java:380-385`) the TextureView turns VISIBLE and the
  SurfaceView INVISIBLE in the same frame. Tilt and dim start near zero, so the one or two frames
  before the swap read as today **[inference]**. Backstop 160 ms, then swap regardless (a stale
  frame beats a wrong transform).
- *Snapshots:* when promoted, `pictureOf` (`:835-840`) and `WindowPictures` need another source.
  Either demote first, or take `PixelCopy.request(SurfaceView, …)` (API 24, async), or a frame the
  host already holds (it has `Command::Dump`). The departure picture is taken synchronously today
  (`TermuxActivity.java:34058`, per the hand-off), so that call site has to change.

**At rest the look still has to be rebuilt** for the promoted window (see C): corners by the
existing corner mask, glass is invisible behind an opaque window anyway, translucent windows never
promote.

- **User gets:** every posted frame and a free UI thread while watching a video or a game at rest;
  today's live window through every swipe, Overview, Float and crossfade.
- **User loses:** nothing visible if the swap works; at worst a one-frame hitch at promotion, and
  windows with translucency or overlaps keep today's cost.
- **Memory:** while promoted, the SurfaceView's queue (up to 3 buffers) plus the TextureView's last
  image. A full-screen RGBA buffer on pong is about 10.4 MB, so about 31 MB more during a swap
  **[inference]**. It needs a budget: at most one or two promoted windows, demoted when off screen and
  on `onTrimMemory`.
- **Risk:** two presentation paths and a swap protocol across processes; every surface rule applies
  to both paths. Z between two promoted windows is not fixed (`X11PaneFrame.java:900-912` documents
  siblings at one Z flipping), hence the no-overlap rule.

### C. SurfaceView always, look rebuilt

Item by item, from primary sources:
- **Rounded corners.** No public API rounds a SurfaceView. `SurfaceView.setCornerRadius` is `@hide`
  (`SurfaceView.java:755`), and SurfaceView rewrites its layer's radius on every update
  (`:1109`). `SurfaceControl.Transaction.setCornerRadius` is `@hide` but
  `@UnsupportedAppUsage(maxTargetSdk = R)` (`SurfaceControl.java:3644-3647`), so reflection is
  permitted for this targetSdk 28 app. Through a SurfaceView it would be overwritten, so it is only
  usable on a layer we own (D). `setClipBounds` (API 18) crops to a rectangle at most
  (`SurfaceView.java:692-725`); outlines never reach the layer. What works, and ships here, is
  painting the arcs over the hole: `PaneGlassBackdropView.setCornerMaskRadius`
  (`:814-830`), used by `X11PaneFrame` (`:44-49`), paints "what sits behind the page". That is the
  launcher's own wallpaper crop in SELF_DRAWN mode; in PASSTHROUGH the ROM draws the wallpaper
  behind a translucent window (`WallpaperBackdropPolicy.java:5-29`), and the mask paints the
  captured frame at the alignment slider's guess.
- **Snapshots.** `PixelCopy.request(SurfaceView, …)` is API 24 (rect variant 26) and async. A view
  whose surface was destroyed has nothing to copy **[inference]**. The host-held frame works for any
  window, shown or not.
- **Alpha.** Arbitrary SurfaceView alpha only from API 34; with Z-below it is applied to the hole
  punch, and overlapping SurfaceViews may not blend (SurfaceView class doc, `:127-133`). Before 34,
  alpha between 0 and 1 is ignored.
- **Transforms.** Position and scale follow the view synchronously (API 24+, BLAST since 12). Rotation
  and tilt never reach the layer; SurfaceFlinger takes a 2x2 matrix, not perspective, so the
  wall's tilt needs a stand-in whatever the API.
- **Lifecycle.** `setSurfaceLifecycle(SURFACE_LIFECYCLE_FOLLOWS_ATTACHMENT)` (API 34) stops page
  leaves and hidden Floats from destroying the surface, at the cost of keeping its buffers. Below 34,
  and for every reparent (`LinuxWindowsController.java:1293-1301, 1413-1414, 2081-2082`), a
  stand-in has to cover the recreate.
- **Z.** Default Z punches a hole under all window content (chrome, sheets, notices and keyboard stay
  above). `setZOrderMediaOverlay` gives one more step; `setZOrderOnTop` would cover the launcher
  (ruled out by the spike). `setChildSurfacePackage` (API 30) embeds views and does not help.
  `WindowLayer` still owns Z for views; the layers sit outside it.
- **Translucent pixels** show the window below the launcher (the system wallpaper), never pane glass.
  No API puts launcher content under a Z-below layer.

- **User gets:** every frame and the CPU saving for every window, all the time.
- **User loses:** a live window during motion (the Display page's frozen still, its accepted price);
  glass behind translucent apps; fades below API 34; one more corner-mask draw per window.
- **Risk:** every item above is a separate path; plane overflow with several layers (research §1c).

### D. Own SurfaceControl layers (API 29+)

The launcher builds a `SurfaceControl` per window (`SurfaceControl.Builder`, `setParent`, API 29),
parented to a SurfaceView's layer (`getSurfaceControl`, API 29) or to the window root
(`AttachedSurfaceControl.buildReparentTransaction`, API 31; the research note's "33" is wrong).
`SurfaceControl` is `Parcelable` from API 29, so it can cross to `:linuxwindows`; there,
`new Surface(SurfaceControl)` (API 29) or `ASurfaceControl_fromJava` (API 34) gives the host a
handle, and `ASurfaceControl_createFromWindow` (API 29, any `ANativeWindow` parent) a child of its
own. That works on the Surface the host already receives from a SurfaceView, so D can grow out of C.
Doing this across two processes is **[unverified]**; phiresky and DroidDeck do it in one.

- **Buffers the compositor owns:** `ASurfaceTransaction_setBuffer` (API 29) with `AHardwareBuffer`s
  allocated `GPU_SAMPLED_IMAGE` plus CPU write. The host locks only the damaged rect
  (`AHardwareBuffer_lock`, API 26) and keeps its own per-buffer damage, which is the only way round
  `Surface::lock` copying the whole previous frame back. `setDamageRegion`,
  `setBufferTransparency` and `setBufferAlpha` are API 29; release callbacks are API 36
  (`setBufferWithRelease`); a client dmabuf import (zero copy) remains closed on the stock driver.
- **Timing:** `setDesiredPresentTime` (NDK 29), `setFrameTimeline` (NDK 33, Java 35),
  `setOnComplete` (29) for real present feedback.
- **Look:** a layer we own keeps a reflective `setCornerRadius` (allowed at targetSdk 28, see C)
  and takes public `setAlpha` (Java API 29) applied on the launcher's frame through
  `applyTransactionOnDraw` (API 31). It still cannot sit under launcher content without a hole,
  cannot tilt, and shows no glass under translucent pixels.
- **API 26-28:** no `SurfaceControl` at all; fall back to TextureView (A). By Android Studio's
  distribution data (updated 2026-10-29), API 26-28 is 5.1% of Play devices, 29-30 is 16.2% and 34+
  is 56.3%. That is the whole Play base, not this launcher's users.
- **User gets:** C's smoothness plus the copy savings for small updates (a cursor, a spinner) and
  exact frame pacing; a path to zero copy.
- **Risk:** highest. A new presentation stack across a process boundary; hidden-API reflection that
  could vanish for a future targetSdk; vendor layout quirks of CPU-written AHBs (termux-x11 probes
  for them).

## 4. Recommendation

1. **Do A's frame-rate request first and measure it.** If it closes 67→84 and 46→60, the worst
   visible symptom is gone with no look change, on API 35+.
2. **Then build B, promotion at rest, for opaque animating windows.** It is the only option that
   keeps every look the launcher has in motion, Overview and Floats, while giving a video or game at
   rest SurfaceView delivery and the UI-thread saving. It reuses what exists: the corner mask, the
   stand-in backstops, `onSurfaceTextureUpdated`, the host's held-buffer repaint.
3. **Keep D as the next step for the copy cost:** move the promoted layer's buffers to
   compositor-owned AHBs under the SurfaceView, API 29+, once B works.
4. **Do not adopt C** for every window: it trades a live window during motion and glass for savings
   that idle windows never needed.

Every option is held to the rules: no gate without a backstop (B's two), pixel budget (B's promoted
cap), at rest nothing draws (idle windows never promote), Z by `WindowLayer` for views. Surfaces to
check: Docked and Floating dock (corner mask radius per style), keyboard up and down (resize while
promoted), one pane and many (`PaneShape.radiusForBounds` for the mask), Floats and dialogs (no
overlap rule), themes and both wallpaper modes (mask source), editions (none touched).

### First slice that proves it

Build B for one case: a **Main window alone on its Linux page**. Promote after the dwell, demote on
wall drag, corner mask on, behind the existing debug switch (`LinuxSurfaceSpike`). On pong, run
`scripts/perf-linux-windows.sh` for glmark2 native 800x600, glmark2 beside the scrolling terminal,
and the GTK spinner. Pass if at rest it matches the spike (≥84/s shown, launcher main + render
≤20 ms/s). Then a screen recording of ten swipes away and back and one Overview open: no blank or
stale frame, rounded corners in both wallpaper modes, the tilt intact. Run A's frame-rate request as
a separate build first, so the two gains are measured apart.

### Decisions for the developer

1. Is a frozen window during swipes acceptable, as the Display page accepts it? **Recommended: no,
   keep the live window in motion (B), the Display page is a single full-page surface, Linux windows
   are many.**
2. Should translucent Linux windows (CSD shadows, transparent terminals) ever get their own layer
   and lose the glass behind them? **Recommended: no, they stay on TextureView.**
3. How many windows may be promoted at once? **Recommended: one, the front animating window; raise
   it after measuring plane overflow.**
4. May a fix rely on `@hide` API that targetSdk 28 permits (`Transaction.setCornerRadius`)?
   **Recommended: not for B (the corner mask suffices); revisit only for D.**
5. Is the display holding 120 Hz while a Linux window animates acceptable for battery?
   **Recommended: yes, only while frames flow; rule 5 says smoothness first.**

## 4a. Outcome (2026-12-17)

Option D shipped (ADR 0058). A spike on pong proved what this note left open: the host can make a
`SurfaceControl` child of a launcher `SurfaceView`'s surface across processes
(`ASurfaceControl_createFromWindow`), show `AHardwareBuffer`s through it at 120 Hz with release
fences coming back, and the child follows the SurfaceView through a resize. Four buffers per
layer, not three. Corrections: the debug switch was never a `LinuxSurfaceSpike` class (it was
`LinuxLayerSwap`, now `LinuxLayers` and `LinuxPresenter`), and the pane pictures live in
`tiling/desktop/PanePictures.java`, not `WindowPictures.java`.

## 5. Unverified

The ROM's frame-rate flags and the launcher's real refresh rate during the rounds; what the
launcher's main thread does per TextureView frame on a release build; the vsync tick's effect on
TextureView delivery; that an INVISIBLE TextureView keeps its last image after the host disconnects;
that SurfaceView resizes need no demotion; cross-process `SurfaceControl` children; the parent's
corner radius reaching a host-created child; PixelCopy on a destroyed surface; Flutter/Media3
precedent details; plane counts on pong.

## Links

Repository: `app/src/main/java/com/termux/app/wayland/LinuxWindowsController.java`,
`LinuxWindowPageView.java`, `wall/PaneWallLayout.java`, `wall/SurfaceStandIn.java`,
`x11/X11PaneFrame.java`, `terminal/PaneGlassBackdropView.java`, `terminal/GeometryScheduler.java`,
`tiling/desktop/WindowPictures.java`, `chrome/WallpaperBackdropPolicy.java`,
`wayland-host/src/android/window.rs`, `host.rs`, `mod.rs:196-215`;
`docs/research/linux-window-baseline-2026-11-30.md`,
`docs/research/linux-window-presentation-2026-11-30.md`; spike hand-off
`handoffs/perf-lw-surfaceview-spike.md`.

AOSP main (2026-12-01):
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/TextureView.java
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/SurfaceView.java
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/SurfaceControl.java
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/View.java
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/libs/hwui/DeferredLayerUpdater.cpp
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/jni/android_graphics_SurfaceTexture.cpp
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/jni/android_view_Surface.cpp
- https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/libs/gui/BufferQueueProducer.cpp
- https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/include/android/surface_control.h
- https://android.googlesource.com/platform/frameworks/native/+/refs/heads/main/include/android/surface_control_jni.h

API levels (developer.android.com reference): SurfaceView (`setSurfaceLifecycle` 34,
`setChildSurfacePackage` 30, `getSurfaceControl` 29), PixelCopy (SurfaceView 24/26),
SurfaceControl (class and Parcelable 29), SurfaceControl.Builder (29), SurfaceControl.Transaction
(`setAlpha`/`setGeometry`/`reparent`/`setLayer` 29, `setCrop`/`setPosition`/`setScale`/`setBuffer` 33,
`setFrameTimeline` 35), AttachedSurfaceControl (`buildReparentTransaction`, `applyTransactionOnDraw` 31),
View (`setRequestedFrameRate` 35), Surface (`Surface(SurfaceControl)` 29).

Chromium main: `media/gpu/android/promotion_hint_aggregator_impl.cc`,
`media/gpu/android/android_video_surface_chooser_impl.cc`
(https://chromium.googlesource.com/chromium/src/+/main/media/gpu/android/).

Distribution: https://dl.google.com/android/studio/metadata/distributions.json (Android Studio's
chart data, last modified 2026-10-29).
