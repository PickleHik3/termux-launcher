# Touch interactions for Wayland windows

Research note, 2026-12-07, on `v2-redesign` (832e5dba03). Read-only: nothing was built or run, no
device was touched. Repo facts are `path:line`; outside claims carry a URL. Anything not checked
against a primary source is marked **[unverified]**, and **[inference]** marks my reading.

Source note: gitlab.freedesktop.org refused automated fetches (bot wall), so the Wayland XML was read
through the generated spec pages at wayland.freedesktop.org and wayland.app, which are rendered
from the same XML files. Toolkit source came from GitHub mirrors (raw.githubusercontent.com).

## 1. Verdict

Yes, and most of it already exists. A Wayland window today can be driven two ways, chosen per app
(Touch or Direct). **Touch** already sends real multitouch `wl_touch`, so any app with real touch
support gets single-finger scroll, pinch and tap from its own toolkit. What is missing is for apps
that cannot use `wl_touch` well: Direct mode turns one finger into a mouse drag (so it selects text
instead of scrolling), has no pinch and no long-press, and the compositor offers no
`zwp_pointer_gestures_v1`. The recommended direction is to keep `wl_touch` as the default, make the
fallback smarter per client (section 8, approach B), and leave the pinch of a window's content to
the app.

## 2. What a finger does today (repo)

### 2.1 Path

- Each Linux window view gets an `OnTouchListener` that calls `onTouch`
  (`app/src/main/java/com/termux/app/wayland/LinuxWindowsController.java:304`, `:1346`).
- `onTouch` sends a mouse (`TOOL_TYPE_MOUSE`) down the mouse path, takes bottom-edge swipes for a
  full-screen window, and at each first-finger down reads the window's touch mode
  (`LinuxWindowsController.java:2891-2899`).
- Mode **Touch** (`"2"`, the default): every MotionEvent goes to the host in one call, all pointers
  with ids and positions, as one `wl_touch` frame (`LinuxWindowsController.java:2900-2913`;
  `wayland-host/src/android/host.rs:1345-1416`, `touch.frame` at `:1416`). Up to
  `MAX_TOUCH_POINTERS` fingers (`host.rs:138-139`).
- Mode **Direct** (`"3"`) sends no touches: `LinuxTouchPointer` turns fingers into pointer events
  (`LinuxWindowsController.java:2917-2945`, `LinuxTouchPointer.java:6-18`).
- Settings: `X11AppSettings.java:28-30` (`TOUCH_TRACKPAD "1"`, `TOUCH_TOUCH "2"`, `TOUCH_DIRECT "3"`);
  the per-app value overrides the display's, and a stored Trackpad reads as Direct because Trackpad
  became a Workspace mode (`LinuxTouchModes.java:80-101`, `X11AppSettings.java:50-58`).
- The mode is read at each first finger's down, so a mode never changes mid-gesture
  (`LinuxWindowsController.java:2896-2898`).

### 2.2 Direct mode gestures (`LinuxTouchPointer.java`)

| Finger action | Result |
|---|---|
| Tap (lift within 250 ms, `:28`) | pointer moves there, left click |
| One finger moves past slop, or stays down 100 ms (`:30`, `:208-212`) | left button pressed, drag follows the finger |
| Two fingers | left button released if held, then vertical and horizontal `axis` events, source finger, stop on lift (`:227-240`, `host.rs:1538-1554`) |
| Two fingers tapped together | right click (`:6-13`, `twoEnd`) |
| Pinch | nothing special: it reads as a two-finger scroll of the midpoint |
| Long press | not a gesture; a held finger just presses the button after 100 ms |
| Double tap | two clicks, which clients read as a double click |

### 2.3 What the compositor offers

- Seat: pointer and touch always, keyboard when xkb data loads (`host.rs:826-838`). Globals
  delegated: compositor, shm, xdg shell, xdg decoration, output, seat, data device, fractional
  scale, viewporter, dmabuf, xdg activation, idle inhibit, presentation, toplevel icon, layer shell
  (`host.rs:3430-3444`). **No `zwp_pointer_gestures_v1`, no relative pointer, no pointer
  constraints** among the delegates (`host.rs:22-36`; also grep of `wayland-host/src` found none).
  Text input has its own module (`host.rs:711`).
- A client that never bound `wl_touch` gets touch as pointer anyway: `wayland-host/src/touch_pointer.rs`
  (module note `:1-12`). The choice is made once per sequence at the first down from
  `TouchHandle::client_has_touch`, a smithay patch (`wayland-host/patches/smithay-0.7.0-touch-clients.patch`,
  `UPSTREAM.md:35-39`). Emulation: first finger = pointer motion plus left button held; a second
  finger releases the button and becomes a two-finger vertical scroll with axis stop; further
  fingers ignored (`touch_pointer.rs:116-209`). It was added for herdr's GPUI client, which binds
  only keyboard and pointer (`touch_pointer.rs:1-2`).
- Result: under Touch, a client with `wl_touch` gets real touch; a client without gets one-finger
  click/drag and two-finger scroll. Direct forces the second behaviour onto every client.
- Mouse wheel and mouse input take `POINTER_*` entries with `AxisSource::Wheel` and finger sources
  (`host.rs:1490-1554`).

### 2.4 X11

- The shared rootless Xwayland's windows are toplevels like xdg ones
  (`wayland-host/src/android/xwayland.rs:1-12`), so they take the same Touch or Direct path.
  Xwayland is a Wayland client; whether it binds `wl_touch` on this seat is **[unverified]** here
  (it does upstream, see section 6).
- The separate **X11 Display** (own X server, Termux:X11 lineage) has its own handler
  `x11-server/src/main/java/com/termux/x11/input/TouchInputHandler.java`, with `ScaleGestureDetector`
  for pinch (`:30`, `:91`, `:208`, `:374-379`) and its own input modes (`:431-433`). It is a
  different path from the Wayland compositor; this note covers it only to say it already pinches.

## 3. Competing launcher gestures

- **Tiling**: a Linux app's window keeps its own swipes and the Workspace moves by the **border
  hold**; the terminal's "body swipe" and **row swipe** exist for terminals only
  (`docs/GLOSSARY.md:36-44`, `:748-760`). So a finger inside a Linux window is the window's.
- **Edge gestures**: a full-screen Linux window gives the launcher a finger that starts at the
  bottom edge to reveal extra keys (`LinuxWindowsController.java:2503-2529`).
- **Focus and pane**: every first finger focuses the window and tells the pane host
  (`tapped`, `LinuxWindowsController.java:2260-2265`).
- **Carry**: a lifted window takes every touch of the activity first (`carryTouch`,
  `LinuxWindowsController.java:1844-1845`).
- **Page view**: the page that stands over the Terminal's pane host takes all its touches, with a
  rail that can intercept a down (`LinuxWindowPageView.java:338-351`).
- **Terminal pinch** (the zoom the question mentions) belongs to the terminal's own view; a Linux
  window has none of it, so there is no clash there.
- **Workspace Trackpad mode** (decided, not built): one cursor over every window, moved by a finger
  anywhere, with Linux windows then getting pointer events; the bar, keyboard, border holds and
  gaps stay direct (`docs/GLOSSARY.md:919-926`;
  `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md:371-460`). It claims the same
  touches as Touch mode while on.
- Arbitration is by **who owns the touch-down**: the activity's carry first, then the view's
  listener, then the edge rule, then the mode at the first finger. There is no mid-gesture handoff
  between launcher and window except `wl_touch.cancel` (`host.rs:1361-1369`).

## 4. What real touch requires (protocol)

Source: https://wayland.freedesktop.org/docs/html/apa.html (generated from `wayland.xml`).

- `wl_seat` advertises `touch` (capability bit 4, "the seat has touch devices"); a client binds
  `wl_touch` only if that bit is set, and must release it when the bit goes.
- `wl_touch` "represents a touchscreen". Each contact is `down` (serial, time, surface, id, x, y),
  zero or more `motion`, then `up`; the id is unique while the point lives and may be reused after.
- `frame` "indicates the end of a set of events that logically belong together"; a client must
  accumulate everything inside a frame before acting. This repo sends one frame per MotionEvent
  (`host.rs:1392-1416`), which is the correct grouping for several fingers changing at once.
- `cancel` is sent "if the compositor decides the touch stream is a global gesture"; no frame is
  needed after it. This is the hook for a launcher gesture taking over a touch.
- `shape` and `orientation` are only sent if the device reports them (Android's MotionEvent has
  `getTouchMajor`/`getTouchMinor`/`getOrientation`; not used here, and few clients use them:
  Chromium and SDL leave them empty, see below).
- Delivering real multitouch therefore needs: the touch capability on the seat, `down`/`motion`/`up`
  per finger with stable ids, one `frame` per input event, `cancel` when ownership is lost. All are
  done here. Nothing in the protocol carries gestures: pinch, flick and long-press are the client's
  job.

## 5. What clients do with `wl_touch` alone

| Toolkit | Touch handling | Scroll, pinch, tap with `wl_touch` only | Source |
|---|---|---|---|
| GTK (GDK Wayland) | `touch_handle_down/motion/up` emit `GDK_TOUCH_BEGIN/UPDATE/END`; first touch emulates the pointer; `frame` is empty; `cancel` emits `TOUCH_CANCEL` for every point | Yes at the toolkit level: GtkScrolledWindow has a touch-only drag gesture and kinetic deceleration; GtkGestureZoom recognises two-finger pinch | https://raw.githubusercontent.com/GNOME/gtk/main/gdk/wayland/gdkseat-wayland.c , https://raw.githubusercontent.com/GNOME/gtk/main/gtk/gtkscrolledwindow.c , https://docs.gtk.org/gtk4/class.GestureZoom.html |
| Qt (qtbase Wayland plugin) | `touch_frame` calls `QWindowSystemInterface::handleTouchEvent`; a touchscreen device only exists when the seat has touch | Scroll: by QtQuick Flickable/QScroller **[unverified here, not read]**; tap: yes, Qt turns the first touch point into a mouse event by default; pinch: QtQuick PinchHandler reads touch points **[unverified]** | https://raw.githubusercontent.com/qt/qtbase/dev/src/plugins/platforms/wayland/qwaylandinputdevice.cpp , https://doc.qt.io/qt-6/qtouchevent.html |
| Chromium / Electron (Ozone Wayland) | `wl_touch` down/motion/up/frame/cancel forwarded as touch events, optionally dispatched on frame; shape and orientation unimplemented | Gesture recognition is elsewhere in Chromium (not in this file) and I did not read it: scroll, pinch and tap **[unverified]**. Electron's command-line switch doc lists no touch switch | https://chromium.googlesource.com/chromium/src/+/main/ui/ozone/platform/wayland/host/wayland_touch.cc , https://raw.githubusercontent.com/electron/electron/main/docs/api/command-line-switches.md |
| Firefox | Source not read. User reports: on Wayland a touchscreen two-finger scroll or pinch only selected text with W3C touch events off; separate bugs cover touchpad pinch | **[unverified]**; search found only bug reports | https://bugzilla.mozilla.org/show_bug.cgi?id=1700819 , https://forum.manjaro.org/t/touchscreen-wayland-firefox-cannot-scroll-or-pinch/137684 |
| SDL3 | `wl_touch` becomes `SDL_EVENT_FINGER_DOWN/MOTION/UP/CANCELED`; frame/shape/orientation empty; no mouse synthesis seen in this file | App-dependent: the game or app must read finger events; SDL also reads `zwp_pointer_gesture_pinch` | https://raw.githubusercontent.com/libsdl-org/SDL/main/src/video/wayland/SDL_waylandevents.c |
| winit / egui, GPUI | not checked; herdr's GPUI client is known from this repo to bind no `wl_touch` (`touch_pointer.rs:1-2`) | **[unverified]** | none |

Reading of the table **[inference]**: GTK and Qt apps work with real touch out of the box; the
toolkits that only forward raw finger points (SDL, and whatever the app does with them) behave only
as well as the app. A client that never binds `wl_touch` gets nothing from real touch, which is why
the repo's emulation exists.

## 6. The alternative: compositor-side translation

### 6.1 `wl_pointer` axis (what Direct's two-finger scroll uses)

Source: https://wayland.freedesktop.org/docs/html/apa.html.

- `axis_source` finger says the scroll came from a finger on a surface; for that source the
  compositor must send `axis_stop` when the finger lifts "which allows kinetic scrolling". For
  wheel and continuous sources clients "must not rely" on an axis_stop.
- It can express: a scroll in either axis with a smooth value, an end-of-scroll marker. It cannot
  express: velocity (the client derives it from timing of events), zoom, rotation.
- Client use: GTK feeds finger scroll into its kinetic scrolling (decelerate on finger scroll,
  `gtkscrolledwindow.c`, scroll controller with the KINETIC flag). Chromium handles `axis_stop`
  (`wayland_pointer.cc`, `OnAxisStop`). SDL **discards** `axis_source` and `axis_stop`
  (`pointer_handle_axis_source` and `_stop` are stubs, SDL_waylandevents.c): a finger scroll
  arrives there as plain continuous scrolling.

### 6.2 `zwp_pointer_gestures_v1`

Source: https://wayland.app/protocol/pointer-gestures-unstable-v1 (rendered from
`unstable/pointer-gestures/pointer-gestures-unstable-v1.xml`).

- Provides swipe, pinch and hold; swipe and pinch run begin/update/end, hold begin/end. Pinch
  update carries dx, dy, **scale** (2 = twice as far apart as at begin) and **rotation** in degrees.
- Every interface description speaks of "an indirect input device such as a touchpad". Touchscreens
  are not mentioned. The protocol is a statement about a touchpad, so a compositor sending it for a
  touchscreen is outside what it describes **[inference]**.
- Client use: GTK creates swipe, pinch and hold objects when the seat has a pointer and the global
  exists, and turns them into touchpad gesture events (gdkseat-wayland.c). Qt creates pinch and
  swipe gestures and a "touchpad" device (no hold in the file read). SDL uses pinch only and drops
  dx, dy and rotation. Chromium's pointer file does not use it (the pinch for Chromium would be
  elsewhere, **[unverified]**).
- Can express: pinch zoom for apps that handle touchpad pinch even with no touch support
  (browsers, image viewers). Cannot express: anything about where on the surface the fingers
  are beyond the pointer position, so tap-to-click and one-finger scroll stay in axis and button.

### 6.3 Tap to button

A tap becomes `motion` plus `button` press and release (BTN_LEFT; two-finger tap as BTN_RIGHT).
This is what sway does when the target surface does not accept touch: it moves the cursor to the
touch point and sends BTN_LEFT press (`handle_touch_down`,
https://raw.githubusercontent.com/swaywm/sway/master/sway/input/seatop_default.c; it checks
`wlr_surface_accepts_touch`). The repo's `client_has_touch` is the same test.

### 6.4 Xwayland

- Xwayland is a Wayland client that implemented the `wl_touch` interface (Carlos Garnacho's patch
  series, "xwayland: Implement the wl_touch interface"): it creates an XInput device with touch
  valuators and turns each Wayland touch into XI2 touch events for X clients
  (https://lists.freedesktop.org/archives/xorg-devel/2015-September/047364.html).
- On Wayland, pointer and touch are separate, but on X11 the first touch emulates the pointer;
  Xwayland therefore has pointer emulation, with an option to turn it off
  (https://gitlab.freedesktop.org/xorg/xserver/-/merge_requests/691). Emulated pointer events carry
  the `XIPointerEmulated` flag (https://www.x.org/Development/Documentation/Multitouch/).
- Limits: X11 apps need XI2 touch support to use more than the emulated first finger. Whether
  Xwayland forwards pointer-gesture pinch as XI gesture events: **[unverified]** (not found).

## 7. Other hosts

- **Termux:X11** (upstream README): two modes are documented, touchpad emulation (tap click,
  two-finger vertical swipe scroll) and simulated touchscreen (single tap = left click, long tap =
  mouse hold) (https://raw.githubusercontent.com/termux/termux-x11/master/README.md). The input
  handler's source in this repo, a fork, also uses a `ScaleGestureDetector` for pinch with a
  swipe-vs-pinch disambiguator (`x11-server/.../TouchInputHandler.java:98-99`, `:208-213`,
  `:374-379`). The upstream file itself was not retrievable, so upstream line cites are **unverified**.
  Termux:X11 pinch is a launcher-side camera zoom of the picture, not an app gesture.
- **wlroots/sway on a real touchscreen** (reference): libinput touch events become
  `wlr_touch` down/up/motion/cancel/frame signals with the touch id from the seat slot
  (https://raw.githubusercontent.com/swaywm/wlroots/master/backend/libinput/touch.c); sway sends real
  touch to surfaces that accept it and emulates the pointer for the rest (above). This is the model
  already in `touch_pointer.rs`.
- Lindroid, labwc on Android, Winlator: not checked **[unverified]**.

## 8. Options

Common ground: the finger ownership at the window boundary (section 3) does not change. All three
act only on touches the window already owns, so none conflicts with the border hold, bottom-edge
reveal, carry or terminal swipes.

### A. Pure `wl_touch` passthrough (the current Touch mode, made the default for everything)

- Gain: apps with toolkit touch support (GTK 3/4, Qt, probably Chromium-based) scroll kinetically,
  pinch, long-press-to-context-menu, and tap just as on a touchscreen laptop; the app, not the
  launcher, decides what a gesture means.
- Lose: apps that ignore touch or bind no `wl_touch` get nothing from it unless emulation fills in
  (it does, per `touch_pointer.rs`); apps that read touch badly (select text on drag, GTK-style
  apps with touch disabled in their settings) feel wrong.
- Well: GTK apps, Qt apps. Badly: terminal emulators in GPUI/Alacritty-class clients, and Firefox
  per the user reports (unverified).
- Today this exists. The repo default of Touch is already this.

### B. Smarter compositor-side translation for clients that lack touch support

Extend `touch_pointer.rs` (and/or `LinuxTouchPointer` for Direct) so the fallback behaves like a
touchscreen phone browser: one-finger vertical drag after the slop scrolls (finger source, with
axis stop on lift) instead of pressing and dragging the button; a tap clicks; a long press holds
the button (for selecting) or right-clicks; a two-finger pinch sends `zwp_pointer_gestures_v1`
pinch for clients that bind it, or Ctrl+axis for those that do not **[inference, an app-specific
trick]**. This needs a new global (`zwp_pointer_gestures_v1`, not in smithay's delegated set here).
- Gain: single-finger scroll, tap, pinch work in apps without touch; the same screen behaves like a
  touchscreen everywhere.
- Lose: one-finger drag can no longer select text or drag a window or slider by dragging right away
  (it needs a long press first), which is a loss for apps that want drag; pinch via pointer
  gestures reaches only apps that bind it (GTK, Qt, SDL; not Chromium's pointer path as read).
- Well: browsers on Xwayland or GTK, image viewers, document viewers. Badly: drawing apps, sliders,
  anything that wants immediate drag.

### C. Mode switch (per window or global)

Already exists for Touch versus Direct per app and per display
(`LinuxTouchModes.java:80-101`; settings rows `X11AppPreferencesFragment.java`). Adding a third
value (a scroll-first touch emulation, B) to the same switch, with an auto choice (use B when the
client has no `wl_touch`, A otherwise), keeps the user in control and keeps the herdr-class client
working. Gain: each app picks what suits it; Lose: one more setting, and a wrong default for an
app that binds `wl_touch` but implements it poorly (Firefox is the suspected one, unverified).

## 9. Recommended direction

1. Keep Touch (real `wl_touch`) as the default. It already delivers the screenshot of "an actual
   touchscreen" to GTK and Qt apps, and the compositor already provides what the protocol asks for.
2. Treat the gap as the fallback path: make the no-`wl_touch` emulation scroll-first (B) and
   add `zwp_pointer_gestures_v1` only if a measured app needs pinch there.
3. Offer the choice through the existing per-app touch mode rather than a new surface.

## 10. Unverified

- Chromium/Electron gesture recognition on top of Ozone touch, Firefox's handling of `wl_touch`,
  Qt Quick Flickable/PinchHandler with Wayland touch, winit/egui, Lindroid, Winlator, labwc on
  Android.
- Whether the Xwayland instance here binds `wl_touch` on the host seat and whether it forwards
  pinch gestures to X clients; Xwayland source files were not retrievable (404 on the mirror tried).
- The upstream Termux:X11 touch handler source (only the README and this repo's fork were read).
- Whether `zwp_pointer_gestures_v1` can be added with smithay 0.7.0's delegates here
  (`smithay` has no such delegate in the list at `host.rs:22-36`; not checked in the crate).
- Nothing was run on a device; none of the behaviours above was observed.
