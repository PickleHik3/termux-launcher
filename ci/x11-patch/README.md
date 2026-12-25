# Native patches applied to termux-x11 before building `libXlorie.so`

`.github/workflows/build_x11_native.yml` applies every `*.patch` in this directory to a fresh
checkout of `termux/termux-x11` (at the commit pinned in `x11-server/UPSTREAM.md`) with
`git apply`, in filename order, before running CMake. `../x11-local-build.sh` does the same.

Almost nothing needs to change in the X server core to run it inside the launcher. Add a patch
here only for something that genuinely has to, and say in its header why the Java side could not
do it instead. Eight things are here:

- `0001-look-up-the-host-class-as-LorieHost.patch` — a rename on the JNI surface, which names a
  host class the launcher does not have.
- `0002-forward-the-cursor-name-to-the-host.patch` — a new event carrying the name of the cursor
  the X pointer is showing. The server keeps that name in its own atom table and publishes it only
  to X clients; the host is not one.
- `0003-name-core-glyph-cursors.patch` — names the cursors a client without an Xcursor theme makes
  from the core "cursor" font, which otherwise reach 0002 with no name at all. The names are the
  shapes of `X11/cursorfont.h`, the same ones libXcursor uses, so `xterm` means a text caret
  whether or not a theme is installed.
- `0004-offer-clipboard-pictures-to-x-clients.patch` — offers a picture on the Android clipboard
  to X clients as its own type and `image/png`. The server is the selection owner, so only it can
  list those targets and answer them; the host sends the bytes only when a client asks, in
  64 KiB chunks stamped with the clip's serial.
- `0005-stop-the-frame-tick-at-rest.patch` — stops the once-a-vsync frame tick after a few frames
  with nothing to show, and starts it again on X drawing, a Present vblank, a cursor change or the
  renderer's own change. The tick is posted and re-posted by the DDX itself, so a still display
  kept the server process and SurfaceFlinger waking at the refresh rate whatever the host did.
- `0006-draw-only-what-changed.patch` — hands the server's damage to the renderer and redraws, or
  with legacy drawing uploads, only that part of the display. A moving cursor or a blinking caret
  cost a full-screen pass; both the damage and the drawing are native.
- `0007-flush-only-the-drawn-lines.patch` — keeps the root buffer locked and cleans only the drawn
  lines from the CPU's caches. Unlocking and locking it cost a walk over the whole buffer, over 3 ms a
  frame on a phone.
- `0008-stop-the-renderer-with-its-view.patch` — stops the renderer thread also when its view goes
  before EGL is up, and releases the view with it. The thread was left running on freed memory, and the
  next view's teardown waited for it on the main thread for good.

A patch belongs in lorie's own sources. The sixteen freedesktop trees under
`lorie/src/main/cpp/` are submodules that termux-x11's CMake patches itself at configure time, so
a hunk of ours in one of them is a second uncontrolled edit, re-fetched away on the next bump —
0003's header shows what avoiding that costs: a dispatch-table wrapper instead of three lines in
dix.

Order matters: 0002 extends the same `nativeInit` block 0001 renames, so it applies only after it,
and 0003 edits the file 0002 has just added to. 0004 extends the event enum, `nativeInit` and the
event loops after all three. 0005 appends its event after 0004's and edits functions 0002 and
0004 changed, so it applies after them, 0006 edits the tick and the drawing 0005 left, and
0007 the tick 0006 left. 0008 edits the renderer 0006 left.

A patch that adds a JNI call also needs its Java method in the same commit — the native side
resolves methods with `FindMethodOrDie`, which kills the process when one is missing.
