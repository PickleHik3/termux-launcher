# x11-server — vendored from termux/termux-x11

This module is a copy of termux-x11's `lorie` library module, in the same package
(`com.termux.x11`) so it stays diffable against upstream. The native half — `libXlorie.so`, the
Xorg "Xlorie" DDX built against sixteen freedesktop submodules — is not built here: it is a
committed prebuilt under `app/src/main/jniLibs/<abi>/`, produced by
`.github/workflows/build_x11_native.yml` (and `../x11-local-build.sh`) from the same commit, for
arm64-v8a, x86_64, armeabi-v7a and x86. The two 32-bit builds were added on 2026-10-27 (built
locally with the workflow's exact steps and NDK r29, as Actions were unavailable; a local arm64
build from the same steps exports the same symbols as the CI one), so 32-bit phones get a display.
The four were rebuilt locally on 2026-11-21 with the workflow's exact steps and NDK r29
(29.0.14206865) for the chunked clipboard-picture change to 0004, and again the same way on
2026-12-09 for 0005 (the frame tick at rest) and on 2026-12-23 for 0006 (drawing only what
changed) and 0007 (flushing only the drawn lines), and on 2026-12-25 for 0008 (stopping the
renderer with its view), with the pin unchanged.

- upstream: <https://github.com/termux/termux-x11> (GPLv3, the licence this app already ships under)
- upstream commit: `9df8b767645aa0d0a2f2576767449df55b41962f` (2026-09-04)
- pinned in three places, which must agree: this file, `x11-server/version.gradle`, and the
  workflow's `TERMUX_X11_COMMIT`. Java from one upstream and a native library from another is a
  JNI mismatch waiting to happen.

Read this before merging a newer upstream. Everything below is a deliberate deviation; anything
not listed is upstream's code unchanged, and should be updated by taking upstream's version.

## Why the module exists at all

Termux:X11 is a second app: the `termux-x11` command starts the server as `app_process`, which
class-loads that app's APK and hands its running activity a Binder. A launcher cannot embed
another app's surface on Android 14–16, so the only way to put an X display inside the home
screen is to own the server. See `docs/adr/0104-the-x11-server-is-termux-x11-inside-the-app.md`.

## What is not vendored

| Dropped | Why |
|---|---|
| `MainActivity` | The display is a page of the pane wall, not a fullscreen single-instance activity. Replaced by `LorieHost` (below). |
| `LorieBroadcastReceiver` | The launcher declares its own receiver for the server's `ACTION_START` broadcast — not exported, behind a signature permission. |
| `LoriePreferences`' activity and `LoriePreferenceFragment` | The launcher's display settings are one screen in its own settings, written as product copy. Only the store (`PrefsProto`) and the receiver `termux-x11-preference` talks to are kept. |
| `extrakeys/*`, `utils/TermuxX11ExtraKeys`, `utils/X11ToolbarViewPager` | The launcher types into X through its own in-app keyboard and extra-keys row. A second keys bar inside the page would be a second keyboard. |
| `utils/KeyInterceptor` | An accessibility service that captures the meta key. A home screen must not install one on the user's behalf. |
| `utils/ImeHeightProvider` | Insets are the launcher's own; it has a keyboard choreographer already. |

## Deviations in the files that are vendored

- **`LorieHost.primePrefs(Context)` (new)** and `release()` keeping the `Prefs`: the launcher's
  Display page is on the wall — measured, which reads the resolution preference through
  `getPrefs()` — while the display is switched off and no host exists. Upstream's view is never
  in that position, because its activity is the host.
- **`LorieHost` (new)** stands where `MainActivity` did. It carries the exact names the view and
  input classes already use — `getPrefs()`, `prefs`, `handler`, `getInstance()`, `findActivity()`,
  `getLorieView()`, `mInputHandler`, `getRealMetrics()`, `toggleKeyboardVisibility()`,
  `handleKey()`, `setCapturingEnabled()`, `setExternalKeyboardConnected()`, `finish()`,
  `ACTION_CUSTOM`, `ACTION_STOP` — over a plain `ContextWrapper` and a `Callbacks` interface the
  launcher implements. Keeping the names is what makes a nightly merge stay a merge.
- **`LorieHost.setLorieView`** does what upstream's `MainActivity.onCreate` did after inflating
  the view: builds the `InputEventSender` and `TouchInputHandler`, hangs the touch, hover,
  generic-motion and captured-pointer listeners on the view, sets the view's `Callback` so the
  handler learns the input transform as the viewport changes, and reloads the handler's
  preferences; `handleKey` hands hardware keys to the sender. Both were missing in the first
  vendoring — the display drew but nothing on it could be touched. It destroys the handler it had,
  as `release()` does: Android's `InputManager` holds a handler until its `onDestroy()`.
- **`LorieView`**: `MainActivity` → `LorieHost`, and its `activity` field is nullable and no
  longer final. Upstream can never see a null host — its activity exists for the life of its
  process — but the launcher inflates this view as a page of the pane wall, which can happen
  before a host exists and can outlive one, and a null dereference here is the home screen
  falling over. `LorieHost.setLorieView` hands the host back to the view so construction order
  does not matter. The one behavioural cut is the composing-text path's call into upstream's
  additional-keys bar, which is not vendored.
- **`input/TouchInputHandler`, `input/InputEventSender`**: `MainActivity` → `LorieHost`. Three
  gesture/notification actions lose their target — "toggle additional key bar" and "open
  preferences" become no-ops, and the notification's "restart activity" is gone — because they
  were upstream's own chrome.
- **`input/TouchInputHandler.letGo()` (new)**: a touch that is taken away, and a display that leaves its window, let go of
  whatever is held in X (a mouse's or a touchpad's button, a finger, a pen). Upstream's `DexListener` keeps the button it pressed
  down at a cancel, its pen and mouse read the cancel like any event, and its view never leaves its window; here the launcher
  takes touches over and moves panes, and the cancels made up for that (no tool type) were ignored.
- **`utils/SamsungDexUtils.dexMetaKeyCapture`** takes a `Context` instead of an `Activity` and
  resolves the component name itself; there is no activity behind the page.
- **`LoriePreferences`** is a plain container for `PrefsProto` and `Receiver`. Its
  `ACTION_PREFERENCES_CHANGED` constant is kept and made public, and the string the command-line
  `main` broadcasts is the new public `ACTION_CHANGE_PREFERENCE`: the launcher's manifest
  declares the vendored `Receiver` for it (not exported, signature permission — the same guard as
  the server's announcement), and `X11DisplayHostController` listens for the changed broadcast to
  re-read the store into the live view, which is what upstream's `MainActivity` did. The
  `enableAccessibilityServiceAutomatically` and `extra_keys_config` branches of the receiver's
  setter are gone with the features they set. `PrefsProto.IntPreference` gains the `put(int)` its
  boolean and string siblings already have, for the launcher's settings page.
- **`res/xml/preferences.xml`** loses upstream's "main" screen — the rows that navigated into the
  four sections and the version row — because those titles only existed for the dropped activity,
  and AAPT links a resource file whether or not anything shows it. The store's schema, which is
  what `:x11-server:generatePrefs` reads, is untouched.
- **`build.gradle`** is ours: our compileSdk/minSdk/Java 11, `BuildConfig.APPLICATION_ID` from
  the edition's applicationId (the server broadcasts to and class-loads *our* APK), and the
  `generatePrefs` task carried over so the store and its schema can never disagree.
- **`ci/x11-patch/0001-look-up-the-host-class-as-LorieHost.patch`** is the one native change.
  The JNI surface names the host class and the `LorieView` field that holds it — the server does
  `FindClassOrDie("com/termux/x11/MainActivity")` and reads `activity` as that type — and nothing
  type-checks either, so the abort is at runtime, on the first `LorieView`. Two string literals
  become `LorieHost`; `clientConnectedStateChanged()` and the view's `resetIme()` keep their names
  and signatures. The rest of the JNI surface (`LorieView`, `CmdEntryPoint`) is untouched.
- **`ci/x11-patch/0002-forward-the-cursor-name-to-the-host.patch`** adds the second native change:
  an `EVENT_CURSOR_NAME_CHANGED` event that carries the name of the cursor the X pointer is
  showing (`CursorRec.name`, resolved with `ValidAtom`/`NameForAtom` in `lorieSetCursor`, sent only
  when it changed, and repeated when a host attaches). It is how the Display page can tell that a
  tap landed on a text field: X tells the host nothing about focus, and XFixes publishes the name
  only to X clients, which the host is not. The patch applies **after 0001** — it extends the same
  `nativeInit` block — and pairs with `LorieView.onCursorNameChanged` below; `FindMethodOrDie`
  kills the process if the Java method and the prebuilt ever disagree.
- **`LorieView.setClipboardSyncActive(boolean)` (new)**, and with it the `clipboardSyncActive`
  flag, the reduced `onWindowFocusChanged` and the relaxed test in `checkForClipboardChange`:
  the Android → X announce is armed by the page, not by window focus. Upstream registers its
  `OnPrimaryClipChangedListener` in `onWindowFocusChanged`, which the pane wall never fires — the
  Display page is attached with `requestFocus()` inside a window whose focus does not change — so
  text copied in Android was announced to X only by accident. `X11DisplayHostController` arms the
  view while it is attached, connected and `clipboardEnable` is on (`DisplayClipboardPolicy`);
  arming runs one `checkForClipboardChange()`, and the setter is idempotent so the listener can
  never be registered twice. `onWindowFocusChanged` keeps only the re-check, so a focus loss
  cannot silently disarm a page that says it is active, and `onDetachedFromWindow` disarms,
  because the page can go without anyone saying so. `checkForClipboardChange` no longer demands
  `getMimeTypeCount() == 1`: a browser copy carries text/plain *and* text/html, and upstream
  drops it. Both it and `requestClipboard` return early when `connected()` is false, and
  `connected()` itself now checks the pointer — a wall page is asked after it has left its
  window, where upstream's view is already gone with its activity.
- **`LorieView.clipboard` comes from the application**, not the view's activity: Android keeps hold
  of a manager that was listened to, and an activity's own manager keeps the activity.
- **`LorieView.lastClipboardTimestamp` starts at 0**, not at `System.currentTimeMillis()`.
  `checkForClipboardChange` announces a clip only when its timestamp is newer than the last
  one announced, and upstream's initial value of "now" silently excludes every clip copied
  before the view was created. In the launcher the view is created when the display window
  first shows, so a URL copied in the terminal and then a display started for the browser was
  never announced: the paste key (which refreshes before Ctrl+V) pasted nothing. Reproduced on
  the emulator 2026-10-29 with Mousepad: a clip copied before `launcherctl launch mousepad`
  never logged "sending clipboard announce"; one copied after did, and pasted.
- **`LorieView.onCursorNameChanged(String)` (new)** is the Java end of that event: it keeps the
  last name (`getCursorName()`) and forwards it to an optional `CursorNameListener`. Upstream has
  no such method, so a nightly merge must carry it forward with the native patch.
- **`LorieView.nativeDestroy` and `surfaceChanged` are plain natives**, not `@FastNative` as
  upstream declares them. Both block on the renderer thread (`Renderer::destroy` joins it,
  `Renderer::setWindow` waits for it to release the EGL surface), and `@FastNative` keeps the
  calling thread Runnable, which ART's suspend-all cannot stop. The renderer is a JNI-attached
  thread that must pass a JNI transition to finish (`reportViewport`'s `CallVoidMethod`, and
  `DetachCurrentThread` on its way out); with a GC pending it parks there until the suspend-all
  completes, which needs the main thread to stop, which is joining the renderer. The runtime
  aborts after its suspend timeout (`SuspendAll timeout; remaining threads: main`). Seen on a
  Nothing Phone (2), Android 16, when a wallpaper change made the launcher `recreate()` with the
  Display page attached; any recreate with the page attached can reach it. Upstream never sees
  it because its activity holds the view for the life of the process. The native side is
  untouched — the C signature of a `@FastNative` and a plain native are the same — so this needs
  no rebuild of `libXlorie.so`. A nightly merge must keep the two annotations off. The remaining
  `@FastNative` entries only take `stateLock` briefly or `write()` a socket; `sendTextEvent` sleeps
  2.5 ms per character and is the one to watch if a long paste ever stalls the GC.
- **`LorieView.sendWindowChange` sends only a change unlike the last one** (`WindowChangeGate`,
  new). Upstream announces its size on every `onMeasure` and every `surfaceChanged`, and the
  server applies and logs each one (`tx11-request: window changed`) even when nothing moved, so
  one real resize reached it two or three times — the keyboard mode switch under the touchpad
  showed three "window changed" per switch. `connect(int)` forgets the last one sent, so a new
  connection always hears the size (`triggerCallback` follows every connect). The cost: a size
  an X client sets for itself (`xrandr`) is no longer put back by the next unrelated measure,
  only by a real change of the view's size.
- **`LorieView.onAttachedToWindow` makes the native context, and nothing else does** (and
  `NativeContextState`, new, holds the two pure decisions so a JVM test can pin them). Upstream
  builds the context in the initializer and `onDetachedFromWindow` destroys it, which is fine for
  a view made per activity. The launcher reuses one view (closing the Display tile parks it, the
  wall hands it to a tile), so after the first detach the context stayed zero: surface and
  connection went nowhere and the tile drew black. And a view that never reached a window (its
  activity was relaunched first) was never detached either, so its renderer thread and its activity
  stayed. The attach calls `nativeInit()`, hands
  over a surface the holder already has, and forgets the last window change; the controller
  connects and reloads preferences as on a first connect. Native calls the view makes with a zero
  context are skipped with one warning (`live()`), and `canTakeConnection()` lets the controller
  hold back a descriptor it would otherwise leak into such a view. Every other native entry that
  takes the context (input, zoom, anchor, stylus, lock keys, sync, logcat, connection request,
  clipboard) is skipped on a plain `mNativeContext != 0` compare, silently on input paths. What
  the Java side had pushed to the old context (renderer zoom, stylus, lock-key state) is
  replayed by `replayNativeState()` on attach and again after connect, only when it differs from
  a fresh context's.
- **`stub/`** is upstream's `shell-loader/stub` — compile-only declarations of the hidden
  framework classes `CmdEntryPoint` reaches for while it runs outside an app process.
- Only `res/values/arrays.xml` and `res/xml/preferences.xml` are vendored from upstream's
  resources; its strings, styles, layouts, icons and the accessibility-service config belong to
  the app it was.

- **`ci/x11-patch/0004-offer-clipboard-pictures-to-x-clients.patch`** and its Java half let a
  picture on the Android clipboard (a copied screenshot) paste into X programs. Upstream's bridge
  is text only. `LorieView.checkForClipboardChange` now also announces a clip that holds a picture
  (`ClipboardImageTargets`, new: the clip's own image type, then `image/png`; a wildcard type is
  offered as PNG only) through the new `sendClipboardAnnounceTargets`, saying whether text is
  there too; a clip with text and no picture still goes through upstream's `sendClipboardAnnounce`,
  so text paste is unchanged. The server lists the text targets in TARGETS only when the clip has
  text. When an X client asks for an image target the server calls the new `@Keep
  requestClipboardImage(String, int)` (resolved with `FindMethodOrDie`) with the target and the
  clipboard serial, which moves on every announce. The view reads the picture off the main thread
  — copied when its own type was asked, decoded and re-encoded otherwise — and answers through the
  new `sendClipboardImageChunk`: 64 KiB per frame (`ClipboardImageTargets.CHUNK_BYTES`,
  `LORIE_CLIPBOARD_IMAGE_CHUNK`), one frame per main-thread message, each carrying the serial
  back and a last-chunk flag; a last chunk with no bytes is a refusal. One picture's chunks are
  all sent before the next picture is read, refusals included, so answers never interleave. The
  server assembles one picture at a time on its X thread, drops chunks for a stale serial, and
  frees a half-built picture (refusing its requesters) on a new announce, a chunk for another
  target or a disconnect. The bytes are never kept on either side after the answer, and are
  capped at 32 MiB (`ClipboardImageTargets.MAX_BYTES`, `LORIE_CLIPBOARD_IMAGE_MAX`; the PNG
  encoder writes into a stream that stops at the cap); a picture over 64 MiB decoded is not
  converted. `sendClipboardImageChunk` and `sendClipboardAnnounceTargets` are plain natives, not
  `@FastNative`: they may wait on a full socket, and a frame that cannot be written whole drops
  the connection through `xcallback`'s hangup path. A nightly merge must carry
  `requestClipboardImage(String, int)`, `sendClipboardAnnounceTargets` and
  `sendClipboardImageChunk` forward with the patch, or the first view dies in `nativeInit` or
  `RegisterNatives`.
- **`lorie/clipboard.c` registers a `ClientStateCallback`** (in 0004, beside upstream's
  `SelectionCallback`). A waiting clipboard request holds its `ClientPtr` until it is answered;
  the callback drops a client's requests when it goes or is retained, before the dispatcher frees
  it. Upstream's own text requests (`lorieDataTargetHead`) had the same dangling pointer — a
  client that asked for the Android clip's text and quit before it arrived was written to after
  being freed — and the callback forgets those too. Take this forward on a nightly merge unless
  upstream has fixed it its own way.
- **`ci/x11-patch/0005-stop-the-frame-tick-at-rest.patch`** stops the frame tick (the
  Choreographer callback that queues `lorieRedraw` once a vsync) after six frames with nothing to
  show, and starts it again through an eventfd its looper watches: from a server block handler
  (X drawing, a queued Present vblank, a cursor change), the cursor functions, a host attaching,
  and the renderer's new `EVENT_TICK_REQUEST`, sent for frames the renderer holds that the server
  did not cause (viewport, zoom, a new surface). The shared state gains `tickStopped`; a frame
  held by `waitForNextFrame` waits at most 200 ms before the renderer looks again. Upstream ticks
  for the life of the server, which kept a still Single screen desktop costing about 0.15 of a
  core and 320 mW on pong. The Present MSC does not advance while the tick is stopped. Native
  only: no Java change, so a nightly merge carries the patch alone. If upstream ever stops its
  own tick at rest, drop this one.
- **`ci/x11-patch/0006-draw-only-what-changed.patch`** makes the renderer draw the part of the
  display that changed. The shared state gains `damage`, up to eight boxes of the root (`damage.h`)
  that the server adds before it sets `drawRequested`; the renderer adds the frames since the
  buffer it was handed (`EGL_EXT_buffer_age`) and the cursor's old and new places, and draws inside
  those scissors. With legacy drawing it uploads only those boxes. A frame is drawn whole when the
  age is unknown or the mapping changed. Where ages are known, upstream's clear of one pixel after
  each swap is left out: it made ANGLE drop the rest of the buffer. Upstream clears and redraws the
  whole surface for every cursor move. On a nightly merge: whatever upstream adds to the picture must also enter the
  damage or `LorieView`, or it is left stale on screen. Native only, like 0005.
- **`ci/x11-patch/0007-flush-only-the-drawn-lines.patch`** keeps the root buffer locked from frame
  to frame and cleans only the damaged lines from the CPU's caches (`LorieBuffer_flush`), where
  upstream unlocks and locks the whole buffer. It falls back to that where the buffer is not a
  dma-buf (emulators), on other processors than 64-bit ARM, and after the GPU wrote to the root
  (`rootGpuWritten`), until a frame starts with no copy left in the renderer's queue. On a nightly
  merge: a new GPU write to the root must set that flag and go through that queue, or hold the flag
  itself until its fence fires.
  Native only, like 0005.
- **`ci/x11-patch/0008-stop-the-renderer-with-its-view.patch`** makes `Renderer::init()` and
  `destroy()` go by `thread`, set by the caller, where upstream goes by `ctx`, set by the renderer
  thread once EGL is up. A view detached before that was freed under its running thread, and the next
  one hung Android's main thread (a reload of the look attaches the page's view twice within
  milliseconds). The loop also holds `stateLock` from its first check, and `destroy()` releases the
  view, its class and the `ImageReader`, which upstream keeps. On a nightly merge: whatever `init()`
  makes is released after the join in `destroy()`, not at the end of the thread. Native only, like 0005.

## `loader/`

Upstream's `shell-loader`, vendored the same way: the few kilobytes of dex that
`$PREFIX/bin/termux-x11` puts on `app_process`'s CLASSPATH, which finds the launcher's APK,
checks its signature against a hash baked in at build time, class-loads its dex and calls
`CmdEntryPoint.main`. It is never installed. Deviations: our compileSdk/minSdk/targetSdk (the
shared user's SELinux domain follows its highest targetSdk, so this one stays 28 too), the package and signature it trusts are
the edition's own, and its error strings say what a launcher user would need to hear. The
`termux-x11-nightly` apt package cannot serve here at all — it bakes `com.termux.x11` into both
the script and the signature check.

Upstream's "is it installed" and "does the signature match" checks are Java `assert` statements.
ART runs `app_process` without `-ea`, so they never executed and any APK with the right
applicationId was class-loaded. Ours are explicit checks that print upstream's error text and exit
non-zero (`Loader.java`); the `AssertionError` catch went with them.

`app/build.gradle` packs the built APK into the launcher's assets as `assets/x11/loader.apk`, and
`X11CliInstaller` writes it and the two scripts into the prefix.

## Merging a newer upstream

1. `git -C <termux-x11 checkout> diff <pinned>..<new> -- lorie/src/main/java lorie/src/main/res/xml lorie/src/main/res/values/arrays.xml lorie/src/main/aidl`
2. Apply what touches the vendored files, re-doing the renames above (`MainActivity` →
   `LorieHost` is the only mechanical one).
3. Bump the commit in this file *and* `version.gradle` *and* the workflow, dispatch
   `build_x11_native.yml`, and commit the new `libXlorie.so` prebuilts from the same run.
4. `./gradlew :x11-server:assembleTermuxDebug :app:assembleTermuxDebug` and check the Display page on a
   device — the JNI surface between `CmdEntryPoint`/`LorieView` and the native library is not
   type-checked by anything.

## Two things that only fail at runtime

Both were found by running it, not by reading it, and both are cheap to break again:

- **The loader must be read-only in the prefix.** ART refuses a writable dex file on `CLASSPATH`
  ("Writable dex file ... is not allowed") and aborts `app_process` before `Loader.main`, so
  `X11CliInstaller` clears the write bit after copying it out.
- **The server needs the XKB data or it exits before opening a port.** It comes from the
  `xkeyboard-config` package, and upstream only knows how to find it under `com.termux`'s own
  prefix, so the generated `termux-x11` points `XKB_CONFIG_ROOT` at this edition's. The Display
  page says what to install when it is missing.

## Touchscreen mode is the launcher's tablet mode

Upstream has three touch modes and the middle one, `touchMode` 2 ("Simulated touch"), is mouse
emulation: one finger moves the pointer, a drag needs a long press first, and two fingers are the
wheel. On a phone that is the wrong half of a tablet. The launcher's Touchscreen mode delivers the
same real XI2 touches Direct touch (`touchMode` 3) does, and keeps the launcher's own behaviour
around them — the keyboard that follows text fields reads its taps, and the picture's pinch-zoom
stays off so the two fingers belong to the X client.

- **`input/InputStrategyInterface.TabletTouchInputStrategy` (new)** is a `NullInputStrategy`
  subclass with nothing added. `TouchInputHandler` already recognises `NullInputStrategy` as "the
  handler sends the raw events itself", so every branch that moves a cursor, sends a mouse click
  or offers the gesture to the zoom detector leaves mode 2 alone exactly as it leaves mode 3, and
  no `instanceof` in that file had to change. The separate type is what keeps the two modes
  distinguishable — in the log line below, and for anything the launcher later adds on top of
  touch without adding it to Direct touch as well.
- **`input/InputStrategyInterface.endsTouch` (new)**: the button a hold pressed comes up at a cancel as
  at a lift, in `SimulatedTouchInputStrategy` and `TrackpadInputStrategy`. Upstream reads the lift only.
- **`input/TouchInputHandler.setInputMode`** builds that strategy for `InputMode.SIMULATED_TOUCH`.
  `InputMode` itself, the preference and its stored values are untouched: the mode a user picks is
  still 2. `SimulatedTouchInputStrategy` is kept in `InputStrategyInterface`, unused, so the file
  stays diffable against upstream.
- **`input/TouchInputHandler.GestureListener.clearPinchZoomFocus`** (new) is what both timers at the end
  of a pinch call: the page can go, and its view with it, before they run. Upstream's view lasts as
  long as its activity.
- **`input/TouchInputHandler.handleTouchEvent`** logs one line per `ACTION_DOWN` under the tag
  `X11TouchMode` — the event's source, its tool type and the strategy about to read it. It is a
  diagnostic for a reported landscape bug where the display behaves as if it were in Trackpad
  mode, and can go once that is understood.

The app side of the same feature is not in this module: Firefox is given `MOZ_USE_XINPUT2=1` by
`X11LinuxAppRunner`, and Android's Back is answered by the launcher (`DisplayBackPolicy`) before
`LorieHost.handleKey` ever sees it — the page's `consumeLauncherKey` takes `KEYCODE_BACK`, lowers
a keyboard the place raised, and otherwise sends Linux `KEY_BACK` (evdev 158, `XF86Back`) as a
scancode through `LorieView.sendKeyEvent`.

## The server names core glyph cursors (2026-09-11)

`ci/x11-patch/0003-name-core-glyph-cursors.patch` is the third native change, and it exists
because 0002 was not enough on a real phone. The cursor name 0002 forwards is only ever set by
libXcursor, on cursors it loads from a theme; a Termux prefix with no `share/icons/*/cursors`
leaves GTK, Qt and Firefox on the core font cursors of `XCreateFontCursor`, which carry no name at
all, so every tap on the Display page reported "(no name)" and the keyboard never followed a text
field.

- **What it names.** Glyph N of the core "cursor" font is the shape `XC_<name> == N` of
  `X11/cursorfont.h` — the list libXcursor's theme names come from — so the server sets
  `CursorRec.name` to that name: `left_ptr`, `xterm`, `hand2`, byte for byte what a themed client
  would have set. Only even glyphs below `XC_num_glyphs` (the odd ones are those shapes' masks),
  only when the source font's `FONT` property is the literal "cursor" (the one core font with no
  XLFD name — the cheap test that the glyphs really are the standard shapes), and never over a
  cursor that already has a valid name, so `XFixesSetCursorName` still wins.
- **Where the hook is.** In lorie's own `InitOutput.c`, wrapping `ProcVector[X_CreateGlyphCursor]`
  from `InitOutput` and naming the cursor after upstream's handler created it. Naming it in dix's
  `AllocGlyphCursor` would be three lines, and a hunk there does apply — but `xserver` is one of
  the sixteen pinned freedesktop submodules, which termux-x11's own CMake patches at configure
  time (`patches/xserver.patch`, `patch -N`), so our edit would live in a tree that is re-fetched
  on every submodule bump and tracked by nothing here. Byte-swapped clients reach the same entry,
  and `ProcVector` is not rebuilt per server generation, hence the wrapper's idempotence check.
- **No Java change.** The names ride the 0002 event, so `LorieView.onCursorNameChanged` and the
  host's `CursorNameListener` are untouched; nothing new is resolved with `FindMethodOrDie`.
- **Merging.** 0003 applies after 0002 and edits the same file, below the block 0002 adds. Carry
  the two forward together, and rebuild the prebuilts from the same commit as always.

## A touch the Android gesture lost is ended on the X side (2026-10-08)

`InputEventSender.sendTouchEvent` replaces upstream's `pointers[]` sweep with a `down[]` array of
the ids the X server has seen begin and not end (32 long; an id outside it is ignored, never
thrown). Upstream ended only the pointer at `getActionIndex()` on UP and CANCEL, and its
move-time sweep never reset `pointers[]`, so after one gesture cancelled with two fingers down,
or whose POINTER_UP was dropped, the server held a touch forever and every later finger reached
Firefox as a second touch (a one-finger drag pinch-zoomed). Now DOWN ends every stale id before
its Begin, MOVE ends every held id the event lacks, and UP and CANCEL end every pointer in the
event and every held id. POINTER_UP still ends only the lifting pointer. The wire calls are
unchanged; the native side ignores an End for an inactive id.

## A launcher layer open over the display takes the keys and the focus (2026-10-22)

Java only, no native change, and `LorieHost.Callbacks` carries it: the view asks the host before it
acts, and the launcher answers.

- **`LorieView.sendKey` and `replaceText`** (the phone keyboard's connection) offer a deletion and
  committed text to the host first — `LorieHost.offerKeyToLauncher`, `textLeftForX` — and send to
  X only what comes back. Both default to "nothing taken", so with no layer open the path is
  upstream's.
- **`LorieView.onWindowFocusChanged` and `triggerCallback`** grab the focus through `takeFocus()`,
  which asks `Callbacks.mayTakeFocus()` (default true).
- `Callbacks.handleKey` is now implemented by the launcher: with the server's scancode workaround
  on (its default) a hardware key reaches the page's `dispatchKeyEvent` first; with it off,
  `dispatchKeyEventPreIme` reaches `handleKey` first and, for Back, `TouchInputHandler`'s
  `backButtonAction` would consume it before the page — so both routes now go through the same
  launcher method.

## A headless server never announces itself (2026-10-24)

Java only. `CmdEntryPoint.HEADLESS` is `TERMUX_X11_HEADLESS=1` in the server's environment (the
generated `termux-x11` passes its environment straight to `app_process`). With it set, the
instance `sendBroadcast()` the native knock listener calls, `sendBroadcastDelayed()` (which the
native side calls once at start and which re-arms itself every second while unconnected), and the
static `sendBroadcast(Intent)` for `ACTION_START` all return without broadcasting. The launcher
adopts any server that announces itself, so the GPU benchmark's throwaway display used to take
over the display window and tear it down when the benchmark stopped it.

Nothing on the native start path waits for an activity: `start` spawns the server thread and
returns, the screen starts at lorie's default 1280x1024 at 96 dpi, the root pixmap is allocated
without a surface, DRI3 and GLX are on regardless, and `lorieRedraw` simply skips drawing while no
surface is attached. X clients — glmark2 `--off-screen` among them — render as usual.

One leftover: the native knock listener still binds its TCP port with `SO_REUSEPORT`, beside the
user's own server, so a knock from the launcher's view can be delivered to the headless server and
go unanswered. The user's server re-announces itself every second while unconnected anyway, so a
lost knock only delays a connection. A merge must keep the three early returns.

## 32-bit installs: the loader runs at the app's bitness (2026-10-27)

- **`CmdEntryPoint.initEntryPoint`** no longer takes `lib/<SUPPORTED_ABIS[0]>/libXlorie.so`, which
  on a 64-bit device names a folder a 32-bit APK does not carry (and a missing library was skipped
  silently, ending in `UnsatisfiedLinkError`). `LibAbiChoice` (new) picks the first ABI of the
  running process's bitness (`Process.is64Bit()`, `SUPPORTED_64_BIT_ABIS`/`SUPPORTED_32_BIT_ABIS`)
  whose library is in the APK, falling back to `SUPPORTED_ABIS` order. None found: it logs the ABIs
  tried, prints "Failed to load native library" and exits 134.
- **The launcher's generated `termux-x11` and `termux-x11-preference` scripts** (not upstream's
  `termux-x11.in`) exec `/system/bin/app_process32` when the launcher is a 32-bit process and that
  binary exists, so the zygote binary matches the 32-bit library. Otherwise `app_process`, as before.
  `X11CliInstaller.VERSION` was bumped so an existing install rewrites them.
