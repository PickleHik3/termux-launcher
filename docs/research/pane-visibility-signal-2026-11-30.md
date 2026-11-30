# Telling a program its pane is hidden: reuse DEC private mode 2033

Research and design study, 2026-11-30, on `v2-redesign` at `e1e7069c4`. Read-only: nothing was
built, no device was touched. Claims about this repository cite `path:line` on that commit;
claims about terminal-browser cite `3d0cee3`; claims about other projects cite a URL or a
source file at the commit named. A claim marked **(reasoned)** is an inference from code and
waits on the test plan in section 5.

## Short answer

1. **The convention already exists; do not invent a number.** "Visibility reports" are DEC
   private mode **2033**, written up by rockorager on 2026-07-25 and shipped within days by
   Ghostty, kitty and foot. Enable `CSI ? 2033 h`, disable `CSI ? 2033 l`, detect with DECRQM
   `CSI ? 2033 $ p`, one-shot query `CSI ? 998 n`, report `CSI ? 999 ; Ps n` (1 potentially
   visible, 2 not visible). It is deliberately separate from focus (1004), which is exactly the
   "visible but unfocused split pane" case. No other mode in the xterm, kitty, Ghostty, Contour,
   foot, WezTerm or Windows Terminal lists uses 2033 for anything else.
2. **The Fast engine already half-implements it.** The pinned libghostty-vt 1.0.0 contains mode
   2033, DECRQM for it, DSR 998 and the enable-time report, but its C API has no way to say "this
   terminal is hidden": it always answers "visible". An unknown mode (say 5525) is dropped inside
   the library and Java never sees it, so reuse is also the cheapest route on Fast. The Standard
   (Java) engine needs the mode added by hand (about 40 lines, modelled on 2031 and 1004).
3. **The launcher already computes most of "not visible" per pane**, in one private place:
   `TerminalView.updateKittyAnimationVisibility()` (`TerminalView.java:5464`), which pauses kitty
   animations when a pane is off the wall, not shown, or its window is not visible. It does not
   cover Overview, a Linux window standing over the terminal, or a Terl column scrolled out of the
   screen. Those three are the gaps.
4. **terminal-browser is one parser arm away.** Everything downstream of `Event::Visible` exists
   and works (`host.setVisible` drops Electron to 4 fps); only the terminal-report side is
   missing, and the hosted Herdr protocol is the sole producer today. Hiding does **not** stop
   audio or JS timers (`backgroundThrottling: false`), so 4 fps saves paint and encode work, not
   script work.

## 1. Existing conventions

| Terminal or spec | What it defines | Format | Request or unsolicited | Adoption |
|---|---|---|---|---|
| **Visibility Reports** (rockorager) | Whether the terminal's view of the session is potentially visible. Reports 2 only on positive knowledge it is hidden; unknown means visible; independent of focus | `CSI ? 2033 h/l`; DECRQM `CSI ? 2033 $ p` answers `CSI ? 2033 ; Ps $ y` (0 or 4 unsupported); query `CSI ? 998 n`; report `CSI ? 999 ; 1\|2 n` | Both. Enabling must immediately send the current state, even if already on; while on, one report per effective change; the query always answers | Ghostty, kitty, foot shipped; Rio PR open |
| **xterm** | `CSI 11 t` asks whether the window is iconified: `CSI 1 t` not iconified, `CSI 2 t` iconified. No mode, no notification, and iconified is not occlusion or a hidden tab | `CSI 11 t` | Request/report only | Ancient; not fit for this (no push) |
| **kitty** | Mode 2033 as above (`VISIBILITY_REPORTS (2033 << 5)`) | as above | both | Changelog entry after 0.48.2 |
| **Ghostty** | Mode 2033 (`report_visibility`), DSR 998, host callback `Surface.occlusionCallback` ("fully visible or not, regardless of focus state") | as above | both | Merged 2026-07-28 (#13494) |
| **foot** | Mode 2033 from the Wayland `xdg_toplevel` suspended state; DECRQM answers it | as above | both | Listed in CHANGELOG under 1.28.0 |
| **Contour** | Nothing. Its `docs/vt-extensions` publish 2026 (sync), 2034 (semantic block query) and others; none is about visibility | n/a | n/a | n/a |
| **WezTerm** | Nothing found. Its terminal state keeps `focus_tracking` (1004) only | n/a | n/a | n/a |
| **iTerm2** | Nothing. Its proprietary escape-code page has no visibility or occlusion code | n/a | n/a | n/a |
| **tmux** | Nothing. It relays focus (1004) for the active pane and handles 2031 but has no 2033 case, so a program inside tmux gets no 2033 and a DECRQM answer of 0 **(reasoned from the switch statements)** | n/a | n/a | n/a |
| **Windows Terminal** | Nothing. Its private-mode enum has 1004, 2004, 2026, 2027, 9001, no 2033 | n/a | n/a | n/a |

Detail and sources:

- The spec text, read in full: <https://rockorager.dev/misc/visibility-reports/> (dated 2026-07-25;
  the page does not name its author, the contact address suggests Tim Culverhouse). It says an
  application "may pause animations or skip presentation work, but should keep processing input
  and state", must render the latest state when visibility returns, and "must not assume a
  minimum hidden duration". A session shown in several views is potentially visible if any one
  view may be observable.
- Ghostty implemented it in PR #13494 (<https://github.com/ghostty-org/ghostty/pull/13494>, merge
  commit `03eaa01d484b8c6a098bc94c948e474f33879677`, 2026-07-28), "Implements #13451".
  `src/terminal/modes.zig:415` (tag `vt-1.0.2`) defines `report_visibility = 2033`;
  `src/terminal/device_status.zig:11-56` encodes `CSI ? 999 ; 1 n` and `; 2 n` and the request
  `998` (`:119`). The same files are in our pinned 1.0.0 tarball, see section 2.
- kitty: `kitty/modes.h:97-98` at `ff8e3f317eb384181c754247f9d7d9e1cd31a7cb` (`VISIBILITY_REPORTS
  (2033 << 5)`, next to `FOCUS_TRACKING (1004 << 5)` at `:71`); `kitty_tests/screen.py:746-752`
  test DECRQM `?2033$p` answering `;2$y` then `;1$y` after enable; `docs/changelog.rst:1060`
  links the rockorager page.
- foot: `csi.c` master as fetched 2026-11-30: `case 2033` enables and sends a report at `:572-575`,
  DECRQM at `:673`; `CHANGELOG.md` 1.28.0 "terminal visibility reports, using the Wayland
  `xdg_toplevel` suspended state" (<https://codeberg.org/dnkl/foot>).
- Rio: <https://github.com/raphamorim/rio/pull/1784> (open) combines active tab, minimisation,
  suspension and occlusion, the same inputs we need.
- xterm: <https://invisible-island.net/xterm/ctlseqs/ctlseqs.txt> (Patch #411), `:1662-1664` for
  `CSI 11 t`; its private-mode list has 1004 (`:979`) and nothing for visibility.
- Contour: `docs/vt-extensions/*.md` at `98f3d60e` (`semantic-block-query.md:1` is mode 2034;
  grep for visib/occlu/minimi finds nothing about panes).
- tmux `input.c` master: DECRQM for focus at `:1772`, 2031 cases at `:1786`, `:2184`, `:2285`; no
  2033. Windows Terminal `src/terminal/adapter/DispatchTypes.hpp:541` lists the modes it has.

**Recommendation: reuse 2033 exactly.** No private number is needed, so there is no collision to
check beyond confirming that nobody else gave 2033 another meaning (none did in the lists above).
Our own private modes stay clear of it: 7727 dictation marks, 5523 touch reports
(`TerminalEmulator.java:342`, `:358`). Two consequences:

- **Detection is DECRQM, as the spec says.** terminal-browser already probes 2031 this way
  (`terminal.rs:937-941`) and Termux Launcher's Java engine already answers DECRQM for any mode
  it maps, and `0` otherwise (`TerminalEmulator.java:2582-2600`).
- **Do not enable without probing.** A terminal that does not know 2033 will ignore the enable,
  and an app that skips the probe merely never hears a report. Nothing breaks, but unlike 1004 a
  stray `CSI ? 999 ; 2 n` is not in terminal-browser's parser today and would surface as a
  `Key::Unknown` (`terminal.rs:1646-1648` falls through to it), which is another reason to
  probe first.

## 2. The launcher side

### 2.1 Focus reporting, the model

- Emulator bit: `DECSET_BIT_SEND_FOCUS_EVENTS = 1 << 8` (`TerminalEmulator.java:267-269`); mode
  number mapping `case 1004` (`:903-904`); the set/reset switch accepts 1004 with the other
  stateless modes (`:3259`).
- Output: `onFocusChanged(boolean)` (`TerminalEmulator.java:1367-1380`) writes `CSI I` / `CSI O` only
  if the bit is set. On Fast it asks the library for the bytes (`GhosttyCore.encodeFocus`),
  otherwise writes the literal.
- View side: `mReportedFocus` (`TerminalView.java:93`) and `reportFocus()` (`:860-880`) fold the
  view's own focus and its window's, report on change only, and are called from
  `onFocusChanged`, `onWindowFocusChanged` and again when a session comes into the view
  (`:3727`) so a swapped-in session is told.
- Fast mirror: `GHOSTTY_MODE_BITS` (`TerminalEmulator.java:1672-1687`, with
  `{MODE_FOCUS_EVENTS, DECSET_BIT_SEND_FOCUS_EVENTS}` at `:1681`) is applied at every sync by
  `applyGhosttyModes` (`:2071-2078`), so `isDecsetInternalBitSet` answers on both engines. The
  native half is `MODE_BITS[]` (`ghostty_jni.c:91-107`, `{1004, 1 << 9}` at `:101`) read by
  `read_modes` (`:1051-1059`), with the matching constants in `GhosttyNative.java:78-95`
  (`MODE_FOCUS_EVENTS = 1 << 9`, `:91`). Bits 0 to 15 of the native word are used.
- Tests to copy: `DecSetTest.testFocusEvents` (`DecSetTest.java:19-32`) and
  `GhosttyInputEncodersTest.testFocusReportsFollowMode1004` (`:291-306`).

### 2.2 The Fast engine (libghostty-vt)

The native core is vendored by script, not committed: `terminal-emulator/ghostty/build-libghostty.sh`
downloads libghostty-vt **1.0.0** by SHA-256 and links it into the JNI shim
`ghostty/ghostty_jni.c` (`build-libghostty.sh:15-17`). The unpacked tree sits at
`~/.cache/termux-launcher-ghostty/src/libghostty-vt-1.0.0` and is what the citations below read.

- **An unknown private mode never reaches Java.** The stream parser looks the number up with
  `modes.modeFromInt` (`src/terminal/stream.zig:2272-2275` for set, `:2293-2296` for reset) and for
  a miss only calls `logUnsupportedOnce("unimplemented mode: {}")`. DECRQM of a miss reports
  `not_recognized` (`src/terminal/modes.zig:579`, test). The library has an "unknown sequence"
  callback (`GHOSTTY_TERMINAL_OPT_UNKNOWN_SEQUENCE`, `include/ghostty/vt/terminal.h:2459-2480`) but
  it carries sequences the library does not implement (APC/OSC), and `ghostty_jni.c` never sets it.
  So a made-up mode on Fast is silently lost, and this is why 5523 and 7727 are Java-engine
  features; reusing a mode the library already knows is the only route that works on both.
- **2033 is already known to the library.** `src/terminal/modes.zig:415`
  (`report_visibility`, value 2033); `include/ghostty/vt/modes.h:92` exports
  `GHOSTTY_MODE_REPORT_VISIBILITY`; `src/terminal/stream_terminal.zig:2061` sends a report when
  the mode is enabled and `:1787-1802` answers DSR 998, both through the write-pty callback that
  `ghostty_jni.c:236-253` forwards to Java (`on_reply`, so the bytes land in the session like any
  reply). `src/terminal/stream_terminal.zig:6614-6652` tests the exact exchange.
- **But the library cannot be told the pane is hidden.** The answer is read from
  `terminal.flags.visible` (`stream_terminal.zig:1798`), default `true`
  (`src/terminal/Terminal.zig:134-136`, "unknown visibility is represented as visible"). Only
  Ghostty's own app sets it, in `Surface.occlusionCallback` (`src/Surface.zig:3440-3465`). There is
  no setter in the 1.0.0 C headers or in `src/terminal/c/terminal.zig` (grep for `visible` finds
  only the cursor); the same holds on upstream `main` fetched today. So today, on Fast, an app
  that enables 2033 gets `CSI ? 999 ; 1 n` once and never hears more. The launcher has to send
  the changes itself.
- **Java can read the mode.** `ghostty_terminal_get(GHOSTTY_TERMINAL_DATA_MODE)` is how
  `read_modes` (`ghostty_jni.c:1051-1059`) and `nativeSetColorScheme` (`:892-909`) read mode
  state, and `GHOSTTY_MODE_REPORT_VISIBILITY` is in the headers. Adding `{2033, 1 << 16}` to
  `MODE_BITS[]` is enough for the bit to reach `isDecsetInternalBitSet`.
- **A precedent exists for the exact shape.** Colour scheme (2031 and DSR 996) is owned by the
  library on Fast and by Java on Standard (`TerminalEmulator.java:5773-5800`), and the host feeds
  the library through `nativeSetColorScheme`, which returns report bytes only when the mode is on
  and the value changed. Visibility should be a copy of that.

What a new (non-2033) mode would need, for the record: Standard engine, a `DECSET_BIT_*`, a
`mapDecSetBitToInternalBit` case (`:880-928`) and a `doSetMode` case (`:3325-3356`); Fast engine,
**the library to know the mode**, which for an unknown number means patching Zig in the vendored
tree (not worth it when 2033 exists).

### 2.3 Where the launcher knows a pane is not visible

Names follow `docs/GLOSSARY.md` (Home pages, Terminal page, Workspace, window, Overview, Switcher,
Pane, Home float).

| Situation | What knows it | Counted today by `updateKittyAnimationVisibility`? |
|---|---|---|
| Terminal page parked off the wall (another **Home page** is in front, or the wall is sliding all the way off) | `PaneWallLayout.placePage` computes `onScreen = Math.abs(x) < width` and calls `onTerminalOffScreenChanged` (`PaneWallLayout.java:3907-3923`); `TerminalPaneController.onWallPose` tells every pane (`TerminalPaneController.java:7186-7198`); the view stores `mWallOffScreen` (`TerminalView.java:5492-5504`) | Yes |
| **Workspace** not in front (Terl) | `TilingDesktopView.placePage` sets the page `INVISIBLE` when `TilingLivePolicy.onScreen(level, position)` is false (`TilingDesktopView.java:699-704`, `TilingLivePolicy.java:46-48`); `isShown()` goes false and `onVisibilityChanged` re-runs the update (`TerminalView.java:5525-5529`) | Yes |
| Pane view not built or detached (outside the live-window residency rings) | `WindowResidency`/`GlassResidency` drop views beyond the ring (`live-window-residency-2026-11-28.md:196-197`); a detached view is not shown | Yes (`isShown()`) |
| **Home float** minimised or on another Home page | `HomeFloatPolicy.shownOn` sets its container `VISIBLE`/`GONE` (`TerminalPaneController.java:4573-4575`, `:4660-4661`) | Yes |
| Activity stopped, another app in front, screen off | `getWindowVisibility() != VISIBLE` (`TerminalView.java:5465`), driven by `onWindowVisibilityChanged` (`:5520-5523`). Screen off stops the activity, so the window goes invisible **(reasoned, Android behaviour; not tested here)** | Yes |
| Terl **column** scrolled wholly out of the screen, inside the Workspace in front | `TilingLivePolicy.screensAway(left, right, scroll, width) > 0` (`TilingLivePolicy.java:50-57`), computed for the residency rings in `TilingDesktop.heldBays` (`TilingDesktop.java:3068`). The view stays attached and `VISIBLE` inside a wide row | **No** (nobody tells the view) |
| **Overview** open | `LayersUnderOverview.hide` sets the pages and chrome to alpha 0 (`LayersUnderOverview.java:19-27`); `showUnder` keeps them partly shown during the swipe in (`:30-37`) | **No** (alpha is not visibility) |
| A **Linux window** in front of the Terminal page | `placePage` sets the Terminal host alpha to 0 "behind a Linux window in front" (`PaneWallLayout.java:3915-3917`) but passes `offScreen = !onScreen`, which ignores the cover | **No** |
| **Switcher** (the four-arrow thumb switcher) | Not read in this pass | Unknown |
| Terl window minimised | `TilingWindow.isMinimised()` exists (used at `TilingDesktop.java:2993`); whether its view leaves the tree was not read | Unknown |

**Is a per-pane "visible" answer computed anywhere?** One place, and it is private:
`TerminalView.updateKittyAnimationVisibility()` (`TerminalView.java:5464-5481`) computes
`onScreen = !mWallOffScreen && isShown() && getWindowVisibility() == View.VISIBLE` and passes it to
`TerminalEmulator.setKittyAnimationsVisible` (`TerminalEmulator.java:5984-5987`). It runs on every
event that can change the answer (`:890`, `:898`, `:3725`, `:5433`, `:5499`, `:5522`, `:5528`,
`:5539`). That is the natural single owner for the report: one boolean, one callback, already
deduplicated per view.

### 2.4 What the launcher already saves for off-screen panes

- Kitty animation playback is suspended, frames kept (`TerminalView.java:5460-5481`).
- The cursor blinker keeps its state but skips the invalidate (`:5287-5294`).
- Focus and touch are refused and the pane leaves the accessibility tree
  (`setWallPageOffScreen`, `:5492-5515`; touch at `:2812`).
- Terl keeps off-screen places `INVISIBLE`, so they cost no layer pixels
  (`live-window-residency-2026-11-28.md:196-197`), and views beyond the rings are dropped.
- Attention-glow pulses are held (`TerminalPaneController.java:7162-7176`).

What is **not** saved: the program keeps producing output and the emulator keeps parsing it.
I did not find anywhere that skips the Fast sync or the row model for a hidden pane. That is the
cost the signal removes, and for terminal-browser it is the dominant one: the heavy-mix
measurements found Electron using about 4.2 cores for one browser and about 6 of 8 for two, the
off-screen one included (`launcher-backend-2026-11-30.md`, "Results from pong").

## 3. The terminal-browser side (commit `3d0cee3`)

The chain, end to end, all confirmed by reading the files:

| Step | Where |
|---|---|
| Terminal enables modes at start | `pixel/engine/crates/pixel-terminal/src/terminal.rs:413` and `:415` (`\x1b[?1004h` among them) |
| `CSI I`/`CSI O` become `RawEvent::Focus` | `terminal.rs:1627-1628`; mapped to `Event::Focus` at `:524-527` |
| `Event::Visible(bool)` exists | `terminal.rs:28` |
| Its only producer | `pixel-terminal/src/hosted.rs:131` (`"visible"` in the hosted JSON-over-unix-socket protocol, the Herdr path); a repo-wide grep finds no other `Event::Visible(` constructor |
| Passed on | `pixel-terminal/src/backend.rs:329` then `pixel-core/src/engine/mod.rs:903` (`EngineEvent::Visible`) then `pixel-bridge/src/events.rs:175` (JSON) |
| To React | `pixel/packages/pixel/src/react/core.ts:627-628` (`options.onVisible`) |
| Browser session | `browser/src/session/session.tsx:369-373` sets `sessionHidden` and renders; `:498` passes `hidden` to every tab; `browser/src/ui/chrome.tsx:549` `hidden={!tab.active \|\| coveredByReview \|\| tab.hidden}` |
| To the host | `pixel/packages/pixel/src/webview.tsx:332-333` `host.setVisible(!hidden && !collapsed)` and blur |
| Frame rate | `pixel/packages/pixel/src/web/host.ts:576-584` `setVisible`, `:401-403` `applyFrameRate`: `setFrameRate(this.visible \|\| this.framePinned ? frameRate() : 4)` |

So in a plain terminal nothing ever produces `Event::Visible`; the browser never hides itself
there. It only does under Herdr's hosted protocol.

**What the fork must add** (all in `terminal.rs`, modelled on the 2031 colour-scheme plumbing, which
is the closest precedent):

1. Field `visibility_reports: bool` beside `color_scheme_updates` (`:205-206`, init `:466`).
2. Probe `\x1b[?2033$p` after the 2031 probe (`:438`) with a copy of `probe_color_scheme`
   (`:937-941`) and a `parse_decrqm_2033` copied from `parse_decrqm_2031` (`:1908-1912`; accept
   Ps 1 or 2, as the spec says 0 or 4 is unsupported). Test with the 2031 tests' shape
   (`:2304-2307`, and the fake terminal at `:2697-2698`).
3. If supported, write `\x1b[?2033h` next to `\x1b[?2031h` (`:439-442`). The terminal must reply
   immediately with the current state, so the first `Event::Visible` arrives on its own.
4. Disable with `\x1b[?2033l` at teardown next to `\x1b[?2031l` (`:1277-1279`), guarded by the
   same flag. It does not belong in the fixed string at `:1282`, which would also fire on
   terminals that never enabled it.
5. Parser: add `RawEvent::Visible(bool)` (enum at `:1296-1302`) and an arm beside the 997 one
   (`:1645-1646`): `b'n' if params.starts_with(b"?999;")`, Ps 2 gives `false`, anything else
   `true` (spec: unknown is potentially visible). In `poll_event` map it to
   `Event::Visible(v)` next to the Focus arm (`:524-527`). Tests next to `:2298-2299`.
6. Nothing downstream changes. `self.hosted` (Herdr) keeps its own producer; in hosted mode the
   plain terminal path is not used.

**Does hiding stop work?** It drops the paint rate and little else.

- `backgroundThrottling: false` (`host.ts:75`) means Chromium does not throttle timers or
  animation frames for a hidden page, and, per the Electron docs, one webContents with it off
  makes the whole window draw and swap frames
  (<https://github.com/electron/electron/blob/main/docs/api/structures/web-preferences.md>,
  `backgroundThrottling`). `setFrameRate(fps)` is only meaningful with offscreen rendering and
  accepts 1 to 240 (<https://github.com/electron/electron/blob/main/docs/api/web-contents.md>,
  `contents.setFrameRate`, `:2284-2289`). The offscreen-rendering tutorial adds that "when nothing
  is happening on a webpage, no frames are generated"
  (<https://github.com/electron/electron/blob/main/docs/tutorial/offscreen-rendering.md>), so 4 fps
  only helps pages that animate, play video or run a canvas.
- **Scripts keep running at full rate (reasoned).** With throttling off, JS timers, `rAF`
  callbacks and layout continue; only paint and the frame copy to the terminal (the part
  `setFrameRate` bounds) slow down. A JS-heavy page keeps its core busy.
- **Audio continues.** Neither Electron nor Chromium mutes a hidden page; Chrome's own
  throttling rules exempt pages that made sound in the last 30 seconds
  (<https://developer.chrome.com/blog/timer-throttling-in-chrome-88>). The host already tracks
  audibility (`audio-state-changed`, `host.ts:241-243`) and can mute (`setAudioMuted`,
  `:287-289`). Hiding must not mute: a pane on another Workspace playing music is normal use.
- **`setHidden` is applied but never called.** `pixel/electron/patches/0009-web-contents-set-hidden.patch`
  adds `contents.setHidden(hidden)` (`WasHidden()`/`WasShown()`), and
  `pixel/electron/scripts/build.sh:77` applies every patch in `patches/`, so it is in the build,
  but a repo-wide grep finds no caller in `browser/` or `pixel/packages/`. Its own doc text says
  that with background throttling off "a hidden page keeps painting", and its C++ re-shows the
  view in that case. So it would change `document.visibilityState` and let a page pause its own
  work, but would not by itself save CPU while throttling stays off.
- **Next step if 4 fps is not enough (reasoned):** while hidden, also call
  `setBackgroundThrottling(true)` and `setHidden(true)`, un-hide first on visible. That lets
  Chromium throttle timers to once per second and stop `rAF`, at the price of pages that depend on
  timers (chat, calls, long-polling) slowing down. Measure on pong before making it default;
  keep it a setting.

## 4. Proposed design

### 4.1 Sequence

Exactly the existing convention, no new number:

```
app -> terminal   CSI ? 2033 $ p        detect: reply CSI ? 2033 ; Ps $ y   (1 or 2 = supported)
app -> terminal   CSI ? 2033 h          enable; terminal at once sends the current state
terminal -> app   CSI ? 999 ; 1 n       potentially visible (also the answer to "unknown")
terminal -> app   CSI ? 999 ; 2 n       not visible
app -> terminal   CSI ? 998 n           one-shot query, answered whether or not 2033 is on
app -> terminal   CSI ? 2033 l          disable
```

Unsolicited only after the app enables it (opt-in, like 1004). The state is per pane: the pane
whose PTY the program holds.

### 4.2 What counts as hidden

Report **not visible** (2) when no part of the pane can be seen by the user; **potentially
visible** (1) otherwise. Conservative both ways: when unsure, 1.

| Case | Report | Why |
|---|---|---|
| Another **Workspace** or **Home page** is in front, pane parked off the wall | 2 | Fully off screen; already `mWallOffScreen` / `INVISIBLE` |
| Launcher backgrounded or stopped (another app in front, **screen off**) | 2 | Nobody can see it; already the window-visibility term. Screen off stops the activity (reasoned). Do not add a separate screen-state receiver |
| Pane on a **minimised** window or Home float | 2 | The container is `GONE` already |
| **Split pane**, visible but not focused | 1 | The whole point; focus is a separate mode and is not an input here |
| Split pane **partly covered** (keyboard over its bottom rows, a sheet, the Appearance editor, a notice, a float over a tile) | 1 | Partly seen is seen; the spec says "does not guarantee a cell is onscreen". Only a **full** cover counts, and the launcher has no covered-pane computation, so cover stays out of scope |
| Terl **column wholly scrolled off** the screen, Workspace in front | 2 | Fully off screen (`screensAway > 0`). Needs the new input below |
| Column partly on screen, or mid-swipe between pages | 1 | Some of it shows; hidden flips only when it is wholly away |
| **Overview** fully open | 2 | The pages are alpha 0 under it (`LayersUnderOverview.hide`); Overview draws its own schematic cards, not the live pane (`overview-live-windows-2026-11-27` decision: cards stay schematic). Report 1 again the moment closing starts, so the first frame back is live |
| Overview part way in (`showUnder`, swipe) | 1 | The pages are drawn beside it |
| **Overview thumbnails** of a pane | 2 for the pane's PTY | The thumbnail is a stored picture, not the live view. Do not report 1 because a card exists. If a future Overview shows live windows (the open question in `overview-live-windows`), that changes to 1 for exactly the live cards |
| **Switcher** open | open | Not read; default 1 until its layering is checked |
| A Linux window covers the Terminal page | 2 | The host is alpha 0 behind it (`PaneWallLayout.java:3915-3917`); needs the new input below |

Reaching visible should be immediate; reaching not-visible can wait a short dwell so that
scrubbing across several Terl columns does not flip an app between 4 fps and full rate: **200 ms
before reporting 2, none before reporting 1 (reasoned; tune on pong)**. The spec lets terminals
"avoid duplicates", and an app "must not assume a minimum hidden duration".

### 4.3 Changes per side

**Standard (Java) engine**, `TerminalEmulator.java` (same pattern as 1004 plus 2031):
1. `DECSET_BIT_VISIBILITY_REPORTS` (next free bit; the table ends at `1 << 20`, `:358`), the
   `case 2033` in `mapDecSetBitToInternalBit` (`:880-928`), so DECRQM works for free
   (`:2594-2596`), and a `case 2033` in `doSetMode` (`:3325-3356`) that, on **every** set, writes
   the current report (spec: even if already on), like `sendInBandResizeReport` for 2048
   (`:3345-3350`).
2. `mViewVisible` (default true) and `public void onVisibilityChanged(boolean visible)`: store;
   if the bit is set and the value changed, write `CSI ? 999 ; 1|2 n`.
3. `case 998` in the DSR (`CSI ?` ... `n`) switch (`:3121-3135`) answering from `mViewVisible`.

**Fast engine**, the library already does enable-time and DSR replies, always "visible":
1. `ghostty_jni.c`: add `{2033, 1 << 16}` to `MODE_BITS[]`; constant `MODE_REPORT_VISIBILITY` in
   `GhosttyNative.java:78-95`; pair in `GHOSTTY_MODE_BITS` (`TerminalEmulator.java:1672-1687`),
   so `isDecsetInternalBitSet` works on both engines.
2. `Core` gains `bool hidden`. New `nativeSetVisible(h, visible)` modelled on
   `nativeSetColorScheme` (`:892-909`): store; if the mode is on and the value changed, return
   the 8-byte report (`ESC [ ? 9 9 9 ; 1|2 n`); Java writes it, as `resetColorsToScheme` does
   (`TerminalEmulator.java:5793-5797`). The library has no visibility encoder in its C API, so the
   bytes are literals.
3. To make the library's own answers truthful (enable-time, re-enable, DSR 998), rewrite in
   `on_write_pty` (`:236-253`): if the library writes exactly `\x1b[?999;1n` and `hidden` is set,
   forward `\x1b[?999;2n`. Eight bytes, no state, covers all three paths. The alternative, a
   Java-side correction after the sync, cannot see a re-enable of an already-set mode. A third
   route, a one-line setter patch to the vendored Zig, is cleaner but moves us off the pinned
   tarball for something the rewrite does. All three are **(reasoned)**.
4. `TerminalEmulator.onVisibilityChanged` routes to `nativeSetVisible` when `mGhostty != null`,
   as `onFocusChanged` routes to the library encoder.

**Launcher**:
1. `TerminalView`: add `reportVisibility()` next to `reportFocus()`, dedup with a
   `mReportedVisible` field, called from `updateKittyAnimationVisibility()` with the `onScreen`
   it already computes, and from the places that hand a session to a view (`:3725-3727`). One
   boolean for animation and for the program.
2. New inputs to the same boolean, each a setter like `setWallPageOffScreen`:
   - Terl columns: where `TilingDesktop` already computes `screensAway` for the rings
     (`TilingDesktop.java:3068`), tell the window's pane view when it is wholly off screen.
   - Overview: tell the panes when `LayersUnderOverview.hide`/`restore` runs (fully open, closing
     starts).
   - Linux window cover: `PaneWallLayout.placePage` already knows `mTerminalCoverShown`; include
     it in what `onTerminalOffScreenChanged` carries, or add a sibling callback.
3. `TerminalPaneController.onWallPose` already fans the off-screen state to every pane
   (`:7186-7198`); the other inputs join the same fan-out so there is one owner.

**terminal-browser**: section 3. Optionally make the hidden state also request throttling
(section 3, last bullet) behind a setting.

**Docs**: add the mode to the launcher's escape-sequence reference next to 1004, 2031, 2048 and the
private 5523 and 7727, and say it is the Visibility Reports convention, not private.

## 5. Test plan

No device is needed except the last item.

1. **Standard engine unit tests** (`DecSetTest`, `TerminalTestCase`): enable replies
   `\033[?999;1n` at once; `onVisibilityChanged(false)` writes `;2n`, `(true)` writes `;1n`;
   repeat of the same value writes nothing; nothing is written while the mode is off;
   re-enable while on and hidden replies `;2n`; `CSI ? 998 n` answers with the mode off;
   DECRQM `?2033$p` answers `;2$y` off, `;1$y` on (today `;0$y`).
2. **Fast engine unit tests** (`GhosttyInputEncodersTest`, host library, same `fastEmulator`
   helper as `testFocusReportsFollowMode1004`): the same list; plus enabling while already hidden
   gives `;2n` (this exercises the `on_write_pty` rewrite), `CSI ? 998 n` while hidden gives `;2n`,
   and a hidden-then-reset (`ESC c`) keeps the host-owned state (the spec and Ghostty keep
   visibility across resets, `Terminal.zig:134-136`).
3. **Parity test:** run the Standard and Fast lists through one parameterised test so the two
   engines cannot drift (the repo already pairs engines this way for focus, `:350`).
4. **View-level:** a unit test that `TerminalView` reports once per change given
   `setWallPageOffScreen`, window-visibility and shown-state sequences, and that two inputs
   changing in one frame produce one report.
5. **Contract tests:** `scripts/contract-tests.sh --regenerate` if the mode is declared in a
   generated sequence table.
6. **terminal-browser:** parser test `parse_event(b"\x1b[?999;2n")` gives `RawEvent::Visible(false)`,
   `;1n` and unknown `Ps` give `true`; `parse_decrqm_2033` copies of the 2031 tests; the fake
   terminal at `terminal.rs:2697` answering `?2033$p` both ways; with an unsupporting terminal
   no `?2033h` is written and teardown writes no `?2033l`.
7. **Owed to pong (not run here):** a browser pane on Workspace 2, switch to Workspace 1, expect
   4 fps within a few hundred ms and full rate on return with no stale frame; Overview open and
   closed; a Terl column scrolled out and back; screen off and on; a split with the browser
   unfocused stays at full rate. Add to `project-docs/device-checks.md` with the build.

## 6. Open questions

- **Terl column and Overview inputs.** The plumbing above is reasoned from where the policies
  live; whether a Terl column's pane view should take the `screensAway` flag directly or through
  the residency service is for whoever builds it.
- **Switcher and minimised Terl windows** were not read; both default to "visible" until checked.
- **Dwell before reporting hidden** (200 ms here) is a guess.
- **Live Overview.** If Overview ever shows live windows (`overview-live-windows`), its
  thumbnails change from hidden to visible for those cards.
- **Library upgrade.** Upstream may add a visibility setter to the C API; if the pin moves, the
  `on_write_pty` rewrite can go. Not checked beyond `main` today.
- **foot and kitty release status.** foot lists it under 1.28.0 and kitty's entry follows 0.48.2;
  whether both are in tagged releases was not checked.
- **tmux.** A program inside tmux will not hear 2033 (reasoned); that matters if the browser is
  ever run under tmux in Termux.
- **Does the browser's `hidden` prop do more than frame rate?** `webview.tsx:333` also blurs the
  focused view on hide; check that this is wanted for a pane that is hidden but would otherwise
  hold the keyboard focus on return.
