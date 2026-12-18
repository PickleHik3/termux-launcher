# Device checks owed (Developer)

Built, merged, and waiting for the developer's hand on the phone: feel, frame timing, a thumb
mid-gesture, a lock screen, taste, a Linux container or package only the developer installs,
Perfetto. Agents never work this file's items; an agent that owes one offers it to the developer in
a numbered list first and adds it here only if picked (`docs/agents/testing.md`, "Owed checks").
Items an agent can drive over adb live in `project-docs/device-checks.md`.

One line per item: date · commit or PR · what to look at · what passes · how (device, route).
Seen items are **deleted**, never ticked; the commit or a bug is the record. Before a drop or a
cut the developer works this list or accepts what is left (recorded as in
`docs/agents/releasing.md`, "Cutting a stable release").

## Wayland path, overnight performance round (2026-12-13, perf/wl-night)
- 2026-12-13 · perf/wl-night (touches reach a Linux window as they come; the host runs in the launcher's scheduling group; 120 Hz while a window animates) · Scroll Herdr (`~/.local/lib/herdr-gui-wgpu/bin/herdr-app`) and a GTK app with a finger: the content follows the thumb at least as closely as before, flings are no rougher, and a page swipe that starts on a Linux window still moves the page smoothly. Measured over adb on pong: a touch's age at the host fell from 7 to 2 ms (median), launcher-to-host p90 from 7.1 to 1.8 ms; injected swipes cannot show resampling, a finger can. · pong, by hand.
- 2026-12-13 · perf/wl-night (the display runs at 120 Hz only while a Linux window animates) · With a Linux window showing a blinking cursor and nothing else moving, leave Home still for ten seconds: the rate stays at 90 Hz (`dumpsys SurfaceFlinger | grep renderRate`) and nothing flickers; scroll the window and it reaches 120. · pong, by hand.

## Depth effects unlock entrance (2026-12-12, fix/unlock-entrance-once)
- 2026-12-12 · fix/unlock-entrance-once (a second ACTION_USER_PRESENT for one unlock no longer replays the entrance) · A Layered photo with the clock behind the subject on Home, a staging build. Lock and unlock ten times, by fingerprint and by PIN: the clock rises once each time, never drops back and rises again; `logcat | grep "Entrance: unlock"` shows ", repeat ignored" on the second line of a pair. Unlock into another app, then press Home: no entrance. · pong, by hand.

## Redraw cost after kept fits (2026-12-12, refactor/fitted-words)
- 2026-12-12 · refactor/fitted-words · A Perfetto trace on pong of Home's page-dot glide and a Home↔Workspace bar change, on a staging build. It decides which parts of the Dock bar are worth keeping as recordings (kept RenderNodes); the agent brings the numbers before building any.

## Agents inside a proot-distro guest (2026-12-12, feat/upstream-refresh)
- 2026-12-12 · feat/upstream-refresh · In a proot-distro guest run one of Gemini CLI, Cursor, Cline, Copilot CLI, Droid or Kiro. The window chip shows the agent's dot at all (the guest program is recognised by name), Working during a turn, Needs you on an approval prompt, Idle at rest. The rules for these six were written from herdr's manifests, not from the agents' real screens, so a wrong reading here is a rule to correct, not a surprise.

## Frame timing (2026-12-06)
- 2026-12-06 · fix/settle-frame-cost (the window's IME flags written only when they differ; nested trace sections under Accessory.geometry.*, Place.toolbar, Bar.refresh and Keyboard.suppressSystemIme) · A staging build on pong, `terl.desktop` on, the same Workspaces as ~/reports/pong-interactions-2026-12-06. Re-run `capture.sh` and `capture-accessory.sh` there, then `analyze.py`, and compare against staging b365de812: `Settle.arrangement` (15–20 ms), `Keyboard.showInternal` (26–29 ms) and the first-Back traversal (about 30 ms). Passes when none is worse, the new sections (`Geometry.*`, `Toolbar.*`, `Bar.hidden.*`, `Bar.lazyClock`, `Keyboard.measure`, `Keyboard.suppress.*`) show where the untraced time goes, and the keyboard still keeps the phone's keyboard away in a terminal and hands it to a Home widget's text field. Not measured: the saving is reasoned from the code · pong, Perfetto.

## Linux windows, performance round (2026-12-01)
- 2026-12-01 · 9195440d4, b90857379 (Linux windows performance round) · Tearing on a fast native GL client (`glmark2-es2-wayland`, full screen and 800x600): with frames handed over through shared memory no half-drawn frame should show. Passes when: no tearing by eye over a minute · pong, by eye. Not judged by an agent: a screenshot cannot show it.
- 2026-12-01 · cd7b43741..cd00ba5d1 (a settled Linux window on its own layer, debug pref `debug_linux_window_surface_view`, off) · Seen by an agent on pong 12-04 (fdc3e958a): a GL window is promoted 0.7 s after settling, goes back while the keyboard moves and when the Workspace is left, is promoted again, glass intact. Owed by hand with the pref on: Workspace swipes under the finger, Overview, a tile move and a Float over it, each with no flash, jump or black frame at the swap · pong.
- 2026-12-01 · Linux windows performance round · Input latency of a Linux window (a drag in gtk3-demo, a scroll in Firefox) feels no worse than a terminal pane; never measured · pong, by hand.
- 2026-12-01 · project-docs/active/linux-apps-open-in-2026-12-01.md (gates for Windows as the default) · A second, non-Adreno phone on a release build: a GTK app, Firefox and an X11 GL program open under Windows (Wayland Display) · another phone. Phone's Vulkan could not be checked on pong (driver too old).

## Linux windows and desktops: not drivable over adb (moved from device-checks.md, 2026-12-04)
- 2026-11-26 · desk/409 (#409) · Seen on pong 11-27 (03d2e15b2 with the WLR_RENDERER/ALLOCATOR fix): Sway and labwc open from the drawer as one window, taps land under the finger, the rim tab has no Scale, opening XFCE asks to stop sway, `swaymsg exit` closes the window. Owed: weston with the patched Mesa overlay; a scrollbar drag inside nested sway; sharp first frame after a launcher restart; a plain `sway` from a pane (fails today: the pane has no WAYLAND_DISPLAY) · pong
- 2026-11-26 · feat/compositor-slice6 (window policy slice 6, limited `zwlr_layer_shell_v1`; host ILinuxWindows VERSION 13 after the merge with #389: launcher and host from the same build) · Build with `-Pwayland=true`. (a) `fuzzel` (or `wofi --show drun`) started from a terminal window shows over the current page, at the top or centre as the app anchors itself, with no chip and no mark in the page bar; with the launcher's keyboard up (raise it by hand), typing filters its list; picking an app, or Escape, closes it and the page is as before; the same started over Home and over a Linux window's page shows over that page. (b) With `mako` running (kill any other notification daemon first), `notify-send hello world` shows a bubble at the corner mako anchors it to, over the page in front, with no chip and no mark; it times out and goes by itself; two sent in a row show both; paging to another page hides a bubble over the old one. (c) `swaybg -c 336699` and `waybar` are refused: the app exits or logs that its layer surface was closed, nothing shows over or behind the launcher, and `logcat -s TLWayland` has one "refused: the launcher is the shell" line each; the launcher does not crash and other Linux windows are untouched. (d) A layer surface that asks for no keyboard (`mako`, `fuzzel` never) takes none: typing still goes to the shell or the window behind. (e) A layer surface is no window of the row: the window bar, the page bar and Overview list nothing for it, and closing it leaves the row as it was. (f) Under Docked and Floating, keyboard up and down, at font scale 1.3: a full-width bar-like surface (size 0 with left and right anchors) fills the page's width between its margins. Exclusive zones are ignored: a panel-like surface on the top layer does not push the terminal. Not seen on a device: any of it (a compile, the native build and pure tests only). · pong
- 2026-11-23 · fix/drawer-surfaceview · Start a GUI app on the X11 Display (herdr or any), open it as a Workspace window, then open the app drawer (Default type) over Home and over the Terminal, in Categories, Apps and search, live glass on and off, Docked and Floating; also swipe Home ⇄ Terminal with the window open. Passes when nothing flashes in the drawer (bottom-right corner tab and search capsule included) or on the Display window, and the glass beneath shows the window's frame and everything around it as before. Not seen on a device: any of it. · pong
- 2026-11-26 · desk/400 (#400) · Seen on pong 11-27 on sway: Full screen fills the screen. Owed: Back took two presses and the pane came back with the keyboard down though it was up; the bottom-edge swipe (adb's went Home); an X11 desktop as a Linux window · pong
- 2026-11-12 · Display typing · Gboard on the Display: typing a word in herdr-gui shows no cursor stepping back and retyping as a letter is corrected (LorieView.replaceText retypes the word; not fixed) · pong, by the developer.
- 2026-11-26 · desk/406 (#406) · Seen on pong 11-27: MATE installs and opens (desktop icons show twice); Plasma installs, opens its X11 session (c4a6bdc42; startplasma-x11, kwin_x11, plasmashell) and its row opens its page. Owed: Plasma drew only a Welcome Center window on black after 40 s (no panel) — judge whether it settles given longer · pong
- 2026-11-26 · desk/405 (#405) · Seen on pong 11-27: LXQt with the tick off keeps ~/.config/lxqt; MATE and Plasma with it on remove packages, manifest, drawer entries and settings (caja and three Plasma rc files added to the lists after the run left them); XFCE untouched. Owed: nothing beyond a re-run of Plasma's Remove to see the three rc files go · pong
- 2026-11-27 · desk/410 (#410, sway and labwc, held back) · Needs a build with `-Pwayland=true` and `DesktopCatalogue.WAYLAND_DESKTOPS_OFFERED` set to true (it ships false: the entries are hidden from the Desktops page and the set-up guide). Settings › Linux apps › Desktops lists Sway and labwc after Plasma. Install Sway: `$PREFIX/bin/sway`, `foot` and `~/.config/sway/config` exist, the file is the stock config (`$PREFIX/etc/sway/config`) followed by `output * scale N` with N the Linux windows default scale; open it from the drawer: one Linux window, `Mod+Return` opens foot, and the desktop draws at the scale in the file. Edit the file, Install again (or Remove then Install without the settings tick): the edited file is not overwritten; Remove with "Also delete its settings" removes `~/.config/sway`. Same for labwc: `~/.config/labwc/autostart` (stock autostart plus a wlr-randr `--scale` line); check the scale takes (the output name is the first one wlr-randr lists) and that wlr-randr and foot are installed. Not seen on a device: any of it, nor that the Termux sway and labwc packages ship `share/wayland-sessions/*.desktop`, `etc/sway/config` and `etc/xdg/labwc/autostart` where the catalogue says (upstream layout, not read from a package file list). · pong, emulator
- 2026-11-28 · terl-live-windows M6 view build cost · Pong, perfetto around `TilingDesktop.render` / `bindWindows`, meminfo before/after: a cold Workspace of 6 terminals and one Linux window made warm (Switcher hover, then the jump). Pass: ≤ 1 frame per window; per-window bytes recorded (TextureView buffers). Not measured. · pong
- 2026-11-28 · hd/terl-settings-ai (mesa on first setup, review fix-up) · Fresh install of the stock edition on the emulator (clear data), on mobile data or Wi-Fi alike, Terl on or off. Passes when: right after the bootstrap a quiet notification "Setting up graphics for Linux apps" shows (its text names the download's size once apt prints it) while the launcher stays usable, and goes away; meanwhile the Setup sheet's Graphics for Linux apps card reads "Downloading the graphics drivers for Linux apps (N MB)…"; it never opens the sheet by itself. With the wizard's Display setup running at the same time, neither fails on the package lock (Mesa waits). Afterwards `pkg list-installed | grep -e mesa -e x11-repo` lists both, `$PREFIX/opt/tl-mesa-wayland/MESA_VERSION` names the same release as `mesa`, the card reads done, and `$PREFIX/tmp/terl-mesa-setup.log` holds the run. `pkg uninstall mesa` then restart the launcher: nothing installs again. An existing install updated to this build: no card, no install, ever. Offline at first start: no notification, the card reads "Installs by itself soon"; turning the network on starts it. Force-stop mid-install, relaunch: the next try first repairs dpkg (`dpkg --configure -a` in the log) and finishes. Nix or vaj edition: no card, nothing runs · emulator tl16 via device-checker. Not seen on a device.
- 2026-12-01 · fix/workspace-pointer-wheel · Pong, Terl on, the Mouse tool on, herdr running in a terminal pane with two or more panes. Two fingers scroll up and down over a pane in herdr: it scrolls, and after moving the cursor over another pane and scrolling again, that pane scrolls (not the first one). Two fingers sideways in a program that takes the horizontal wheel reports left and right; in a plain shell it does nothing. A click-free session (no click since the mode went on) still scrolls where the cursor is. The cursor is half its old size on pong (10 dp, about 26 px) with its tip, the text beam and the resize handles still at the point that clicks; check a larger screen, if one is at hand, for a bigger cursor, and that rotating or folding resizes it. Not seen on a device. · pong
- 2026-12-02 · lb/keys-focus (keybinds over app windows) · With `terl.desktop` on, a staging build, pong, a hardware keyboard. Passes when, over the Display (X server scancode workaround on and off) and over a Linux window, a stroke bound in the user's own bindings file (e.g. `map ctrl+f12 bar.search`) runs the binding once, a bound leader chord (Ctrl+Alt+Space) still opens the palette, and an unbound Ctrl+C or Alt+Tab reaches the app; a Ctrl chord bound in the file, struck on the launcher's keyboard, runs over the Display too. Not seen on a device. · pong with the developer's go-ahead.

## Control bar refinement (2026-11-29, 34c215479)
- 2026-11-29 · 34c215479 · The Terl control bar's look and feel on pong: the App deck's icons read as one set (per-icon optical sizing, `AppDeckGeometry` TARGET_MASS 0.30 is a first guess: Firefox should not look bigger than Phone), old square icons cut to the circle do not look cropped badly, reflections at 35% feel like a reflective floor rather than smudges, the capsule glass reads as glass on glass, the ~300 ms morph between Home, a Workspace, keyboard up and the palette feels like one object growing (the moving edge is plain frost for its duration, the rim comes back on landing: acceptable or not), the palette's two-column tiles and its query line (no pill drawn behind it yet) look right in the bar, and a page swipe with the deck shows no hitch · pong.

## Clock Flip as glass tiles (2026-11-26, widgets/clock-tiles)
- 2026-11-26 · widgets/clock-tiles · The Clock widget's Flip face as glass tiles ("C1 · Glass tiles clock") on Home: at 4×2 and 4×1 an hours tile, a minutes tile and, with Seconds on, a narrow third tile (PM over the seconds; 24-hour the seconds alone on the seam); at 2×1 and 2×2 two tiles with a small accent AM/PM in the hours tile's corner; at 1×1 one tile, hours over minutes. The digits and AM/PM are the platform's bold sans, tabular. At one row (2×1, 4×1) the tiles take the full height with no date or alarm line; at 4×1 the zones stand on their own tile beside them. Passes when the tiles read as separate pieces of the same glass on pong's wallpapers in light and dark, the date tile (two rows) and the zone tile sit right beside them, and with Fancier Glass the edge light does not look wrong on the tiles' inner edges (it follows the card's outline, not each tile). Then watch a minute change: the minutes tile's top half folds down over the seam (the hours tile on the hour), no fold in lazy mode, the seconds change without moving anything else · pong.

## Home gesture is one motion (2026-11-26, fix/home-gesture-one-motion)
- 2026-11-26 · fix/home-gesture-one-motion · A Home gesture (gesture navigation) from a Terminal page, from an Assistant page and from a second Home page each reads as one motion, the system's, and lands on the home page with the dock, status bar and keyboard at rest, no wall slide after it. With a sheet or the drawer open the layers clear first as before. With three-button navigation the wall still springs to the home page · pong.

## Marks row redesign (2026-11-26, feat/marks-redesign)
- 2026-11-26 · feat/marks-redesign · Is a number readable inside a 12dp square at arm's length. If not, the row goes to 18dp (the spec's fallback) · pong.
- 2026-11-26 · feat/marks-redesign · Feel of the touch: the zoom is instant and lights the mark you touched; the leftmost marks start a slide and Back does not take it; a brush against the row now changes page (there is no first tap): too easy, or fine · pong.
- 2026-11-26 · feat/marks-redesign · Look: the packed spacing reads as one object; the accent alone marks the current page clearly enough, and the dimmed app icons still read; the hairline's strength; the touched mark staying under the finger, no glass behind the marks, and the title capsule's glass over the readings; icons in colour among ink marks, and whether the attention burst still reads · pong.
- 2026-11-26 · feat/marks-redesign · The title in the readings' place and its trip round the row; Home's pill above the dock, its fit and how it grows under the finger · pong.
- 2026-11-26 · feat/marks-redesign · Decide the four things the build chose alone: a filled screen for a Display with no icon; two upright cards for Overview; the glass hugging the widened line; no title when the bar is down a side edge · pong.
- 2026-11-26 · feat/compositor-slice6 · Layer surfaces: `fuzzel` over the page takes typing once the keyboard is raised by hand (it does not ask for one) and closes when dismissed; `mako` with `notify-send` shows a bubble that times out; `swaybg` is refused without a crash. Known limits: only a surface's first size and anchors are honoured, and layer popups are untested. Clients are in pong's Debian container (`swaybg` also in the prefix) · pong.

## Wayland Display desktops (2026-11-24)
- 2026-11-24 · v2-redesign 24f7a3bf1 · XFCE's desktop background. Pong's XFCE has no `xfdesktop` (its log says "Unable to launch xfdesktop"), so the desktop under Wayland Display is plain black; set-up installs it for new desktops, pong's install predates that. After `pkg install xfdesktop`, the desktop window shows XFCE's wallpaper and icons; the dock's four identical gear icons are likely a missing icon theme, worth a look at the same time · pong.

## Sound and display without variables (2026-11-24, feat/wayland-sound)
- 2026-11-24 · feat/wayland-sound · Sound from an ssh shell with no variables. `ssh termux 'env -u PULSE_SERVER -u PULSE_COOKIE paplay <any .wav>'`, Sound on and the launcher's server running. Passes when it plays and `cat $PREFIX/etc/pulse/client.conf.d/termux-launcher.conf` shows the launcher's header · pong.
- 2026-11-24 · feat/wayland-sound · Sound from a hand-opened distro login. After a resume of the launcher, `proot-distro login debian -- sh -c 'cat /etc/pulse/client.conf.d/termux-launcher.conf; paplay <any .wav>'` plays; again with `--isolated`, which should still play (TCP on loopback and the cookie's copy live in the rootfs) · pong.
- 2026-11-24 · feat/wayland-sound · The display login script. With Wayland Display chosen, after a resume: `proot-distro login debian -- bash -lc 'echo "$WAYLAND_DISPLAY $DISPLAY"'` prints the prefix's `tmp/wayland-0` path; with `--shared-x11` and an X11 app open in the shared Xwayland it also prints `:n`; with X11 Display chosen and nothing running it prints nothing; `--isolated` prints nothing. Also `DISPLAY=:0 xdpyinfo` in a default login while X11 Display runs: if it connects (abstract socket), the script's socket-file test is stricter than needed · pong.

## Page bar and keyboard settings (2026-11-21, #298)
- 2026-11-21 · 09ef9a875 · How the page bar looks and feels: filled glyphs, the pill hugged and centred above the dock (at the dock's bottom line when every dock row is hidden), full width from the page switcher key, the stack of windows, the bubble while sliding. Passes when it reads as one piece with the dock and the widgets on pong's wallpapers · pong.
- 2026-11-21 · 09ef9a875 · Decide: a press on the page switcher key with no slide leaves the bar up for one use and the next touch anywhere, the key included, puts it away. On the emulator that read as every second hold "doing nothing". Keep, or have a second press on the key keep the bar · pong.
- 2026-11-21 · 733986e1d · Decide: holding Home's grabber over the dock opens the Apps row menu and the bar does not brighten under the finger (it does while the keyboard swipe moves it). Keep, or brighten on touch · pong.
- 2026-11-21 · a343af9ad · Decide: the pill's light-mode look changed with the night fix: it now wears the widget's card and lift over the glass, and its glyphs take the widget's tinted text colour. Passes when that still reads as glass to you; the Look's frost is not part of the ink's solve (a shared-recipe change if wanted) · pong.
- 2026-11-21 · 94dcc60ba · Possible product bug behind a test fix: the dock's Drawer tile went missing on page 0 when animations ran at zero duration in tests. Check on a phone with Developer options → Animator duration scale off that the Drawer tile is still in the dock · pong or the emulator.
- 2026-11-21 · fa42beebe · Layouts page preview and the cycle chips on Keyboard theme: taste, height and whether the default layout's chip name "Launcher layout" is the right short name · pong.

## Photo shader wallpapers (2026-11-18, #277)
- 2026-11-18 · feat/photo-shader-picker · The real model's memory and run time: Generate depth on a 12 MP photo on pong (one run seen 11-18: about 6 s, lowest free memory 3.3 GB, but the model process was still alive at about 283 MB afterwards). Passes when peak memory (`dumpsys meminfo` during the run) stays within what the model estimate promised, the run takes about as long as a model load plus one image, and PSS returns to its idle ground afterwards (nothing from the model stays resident) · pong.
- 2026-11-18 · feat/photo-shader-picker · The lotus round trip with a real AI tool: copy the instructions, give them to an AI tool with the lotus photo, choose the photo, paste the answer with Paste at the bottom, Apply. Passes when the photo moves calmly in place, a compile error pasted back gets a fixed shader, and the page reads as three plain steps in order · pong.
- 2026-11-18 · feat/photo-shader-picker · The same round trip with Generate depth. Passes when leaves move more than the far sky, the view leans as pages slide, a touch pushes the picture and it settles over about 2 s, and it looks right again after Remove on the Depth row · pong.
- 2026-11-18 · feat/photo-shader-picker · Power against the 2026-11-09 video numbers: a photo shader with depth on the wallpaper for a battery-stats window. Passes when the cost is about a video wallpaper's and the heavy-frame guard never steps it down at the default half quality, 30 fps · pong.
- 2026-11-18 · feat/photo-shader-picker · How the picker feels: two entry buttons, the one-page photo flow, and the Photo and Depth rows. Passes when the rows read as part of the editor and the thumbnails look right at 36 dp · pong.
- 2026-11-18 · photo-editor-rework · Choosing or removing a photo or a depth image in the editor: scroll down to Photo, choose an image from the system picker. Passes when the page returns at the same scroll position, with no keyboard, and Generate depth is in view · pong.

## Extra-keys bar core (2026-11-14)
- 2026-11-14 · feat/extra-keys-bar · Press feel: a press glows from the touch point and the rim and fades over 220 ms; a modifier armed shows its dot and locked shows the bar on a filled cap; a held arrow repeats every 80 ms with a pulse and a light tick; a swipe-up shows the bubble growing above the cap and fires past 24 dp. Passes when each reads as in the prototype, in light, dark, black, Material You and scheme chrome, and at font scale 1.3 labels stay on one line · pong.
- 2026-11-14 · feat/extra-keys-bar · Key pages of 1 and 2 rows: the page lands, then the bar grows or shrinks over 160 ms and the terminal resizes once with no jitter; a flip starts at about a third of the width; rows never overlap. Passes on Docked and Floating, keyboard up and down, on a Display page and in the Assistant · pong.
- 2026-11-14 · feat/extra-keys-bar · Key size from Settings › Keyboard & extra keys: set 0.4, 1 and 3, tap Save, return to the terminal. Passes when both pages scale and Back before Save asks to discard · pong.
- 2026-11-14 · feat/extra-keys-bar · The morph between key sets: Terminal window to a Display page and back. Passes when keys both sets share stay put while the others scale and fade over 180 ms, as one motion after the page lands with no second motion; with a taller and a shorter set the glass and the terminal step once · pong.
- 2026-11-14 · feat/extra-keys-bar · Key size per place: in Settings › Keyboard & extra keys give Terminal 0.6 and Display 1.6, Save. Passes when each place's bar shows its own size and a place without a size follows Global · pong.
- 2026-11-15 · feat/extra-keys-bar · The Home pill by hand (no switch UI yet: set `place.dress.home.<portrait|landscape>.extra_keys` to true in the launcher's shared preferences with `run-as` + `sed` before a force-stop). Taste calls: is the glass, shadow and 46 dp height right beside the dock; does the lift (scale and shadow, firm haptic) read as picked up; is the Edit keys chip easy to reach and does 2.6 s feel right; does the flight to the docked bar and the ride with the keyboard feel like one object; which UI should switch Home's keys on · pong.


## Ghostty parity: Fast engine input (2026-11-12)
- 2026-11-12 · feat/ghostty-parity · Keys on Fast now come from libghostty's encoders. By hand in a shell, vim or neovim, and Claude Code: type with the in-app keyboard and with Gboard, use the extra-keys row with sticky Ctrl and Alt, hold a key to repeat. Passes when nothing you type daily prints stray characters or loses a modifier. Known changes to judge, as Ghostty does them: Shift+Enter sends `\e[27;2;13~` and Alt+Tab sends `\e^I` in normal mode; the full table is `project-docs/reference/terminal/ghostty-parity-input-differences-2026-11-11.md`. If something breaks, `setprop debug.tl.terminal_input java` and a new pane restores the old bytes · pong.
- 2026-11-12 · feat/ghostty-parity · Touch as mouse on Fast: in a mouse-aware program (htop, neovim with mouse on, tmux) tap, drag a selection or a split border, and scroll with two fingers. Passes when clicks land on the cell under the finger and drags and scrolls track it. A one-finger swipe in drag-reporting modes scrolls instead of dragging; that is the view's older behaviour, not this change · pong.
- 2026-11-12 · feat/ghostty-parity · Hardware keyboard on Fast: modifiers, function keys, numpad, key release in a kitty-keyboard program, dead keys and AltGr on a non-US layout. None of these ran on a device · pong with a keyboard attached.

## Dock carry feel (2026-11-11, #155 rework)
- 2026-11-11 · fix/dock-carry-feel · By hand on pong, Docked and Floating, keyboard down and up:
  a dock icon carried over another place parts the row about 0.2 s after it settles; resting on an
  icon's middle still swells it within about a third of a second and a release makes a folder,
  and the faster parting does not make a folder hard to aim for · pong.
- 2026-11-11 · fix/dock-carry-feel · Hold a dock icon and a drawer icon until the menu opens, then
  slide it up, diagonally and down: each lifts the icon after a short slide, and the drawer no
  longer closes under the finger. Note what you lose: a slide from the held icon onto a menu row
  now lifts the icon instead of choosing the row (Home already worked this way) · pong.
- 2026-11-11 · fix/dock-carry-feel · Several dock pages: a carried icon held at either end of the
  row turns the page after about 0.7 s, and again only after another full hold; with one finger
  carrying, a sideways swipe by a second finger on the row turns the page both ways and the gap
  opens on the new page; lifting the carrying finger first drops the icon there · pong.
- 2026-11-11 · fix/dock-carry-feel · Pick up an app in the drawer: the drawer closes by itself and
  Home with its dock shows under the finger; let go on the row (it pins at that slot) and on a
  Home cell (it is placed there); with Home's layout locked, the drawer stays open as before · pong.

## Swipe stalls (2026-11-08)
- 2026-11-08 · 96f3c94ae, 30270fe41 · Bench `set.sh` x3, H2 ↔ WS and WS ↔ AI, against
  9dae2f26e: the landed frame (`Wall.landed`) under 16.7 ms; `Wall.pageSettled` now runs in the
  frame after, at rest (its cost is unchanged; check that frame shows nothing changing); on
  Home2 → Workspace with Peek glass, `Chrome.applyChromeSpec` drops from 10-15 to about 3-5 per
  swipe and `Chrome.requestSync 161` no longer repeats mid-drag. By eye: no flash of the
  pre-landing chrome after a swipe lands; the Peek card's reflection never lags the dock while
  the keyboard rises · pong.
  > Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design.

## Live glass hand-off (2026-11-04)
- 2026-11-04 · 98eec710c
  · Live blur on, Carousel, a Home page of built-in widgets: a screen recording of page swipes
  read frame by frame shows no widget glass dark or empty as a swipe settles or a page leaves;
  the same for a Home float shown and minimised · pong.

## Editor sliders (2026-10-31)
- 2026-10-31 · horizontal slider rows (ef0f80ede) · on pong, the thumb on a card's slider: a
  sideways drag takes the slider at once and never scrolls the card; an up or down swipe that
  starts on a track scrolls the card or moves the sheet and leaves the value alone; a tap jumps
  the handle there; the row's two-line layout reads right (or say to put the track on the name
  line, `SliderRow.TWO_LINES`) · pong.

## Not drivable over adb (pong checker, 2026-10-26)
- 2026-10-25 · commit "fix(x11): GPU setup follows Termux's own package manager, refreshes once,
  never asks; add --estimate" · a full run on pong (pacman Termux with dpkg installed) prints
  "Package manager: pacman", syncs the databases once, installs the Vulkan wrapper's
  .pkg.tar.xz, asks nothing after the page's confirmation, and removes glmark2 and the losing
  drivers at the end (`pacman -Q glmark2` → not found) · pong.
- 2026-10-25 · commit "feat(settings): run the graphics benchmark on its page, in a read-only
  terminal" · Run benchmark: the dialog says "Working out the sizes…", then three sizes, Run
  enabled; Run shows the panel with "Step N of 8 · …" and live output, no session/pane/tab
  appears in the session manager; Stop during step 3 shows the script putting packages back and
  ends "stopped" with nothing half-removed; leave mid-run: the notification counts steps and
  tapping it reopens the page on the live output (no second Settings on top); return after it
  finished: Close, then the results list shows the new scores; no "press Enter" line at the end ·
  pong.
- 2026-10-25 · commit "fix(peek): the strip under the pill wears the card's soft rim on its
  sides" · Peek glass, Docked, keyboard down, Android 13+, on the home page whose wallpaper is
  bright just left of the card (page 1 on pong): no lighter patch in the strip under the first
  icon, the card's sides run on into the strip's with no change at the seam; check the right
  side too, with Fancier glass on and off, and that the strip's top and bottom edges show no bend.
  Keyboard up / Floating / Search field on: the strip as before (full width, seamed) · pong.
  > Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design.
- 2026-10-25 · same commit · Sound off: server, `dbus-daemon --config-file=…/bus.conf` and the
  media helper are gone at once, both drop-ins (prefix and every distro) removed, a new session
  has no PULSE_SERVER/DBUS_SESSION_BUS_ADDRESS; Media controls greys out · pong.
- 2026-10-25 · same commit · an MPRIS player playing (Termux's kew 4.4.1 registers no MPRIS
  name: use mpv with mpris or a distro player): the media notification shows title, artist and
  local cover art; play/pause, next, previous and seeking from the notification and the lock
  screen drive the player; the status-pane media row and the home Media widget show it · pong.
- 2026-10-25 · same commit · focus: an MPRIS player playing, a navigation prompt / short
  transient: it pauses and resumes by itself; a duck (a notification sound while playing): volume
  dips and returns; Firefox from the drawer playing a video (no MPRIS) is muted while another app
  plays and unmuted once one of them stops · pong.
- 2026-10-23 · #142 phase 2 (commit "feat(place): the crossing morphs the dock's row and holds
  every reader") · the audit's slide clips re-shot, frames recorded: Home → window and window →
  Home, Docked and Floating, each of Tray, Beads and Strip → the pinned icons change size and
  spacing smoothly over the whole slide with no step at the landing (the 118 → 143 px snap gone:
  measure the icon in the last slide frame and the first rest frame, equal within 1 px), the
  Drawer tile fading with its half rather than leaving at the end, no blurred flash at the pane's
  top as the last band settles, Strip's clock not leaving in the last frames, the pane not
  shortening after the landing, the keyboard travelling with the half that has it open · emulator.
- 2026-10-24 · "fix(glass): hold the refraction's corner radius to half its rect" · Floating,
  dock rows hidden, keyboard down, extra keys alone: the pill's ends are round, with no notch
  folding in and no line along the middle; same with the keyboard up, light and dark. The
  emulator never showed the defect, so only pong can confirm the fix · pong.
- 2026-10-24 · bezel commit · how the CRT bezel looks over a real wallpaper with fancier glass on:
  does it read as a monitor frame, not a second pane? · pong.
- 2026-10-24 · commit "feat(home): carry an app from the drawer onto a Home page" · the drawer to
  Home hand-over feels like one gesture: no flash or jump of the icon as the drawer closes and the
  wall slides, and the drop settle reads like Home's own · pong.
- 2026-10-24 · finding (emulator, #152) · a 35° drag from the bottom gap, 500 px across, did not
  turn the page under injection though the ramp asks ~2.6 slops: a thumb at about 35° on pong turns
  the page, and one past 60° never does · pong.
- 2026-10-23 · #142 phase 2 (commit "feat(place): the crossing morphs the dock's row and holds
  every reader") · a slow drag Home → window and back, and a fling reversed mid-way, in both
  Styles with Beads on Home and the Tray on the window: the icons grow or shrink with the finger
  and track it back on the reversal, they never look soft or blurred while scaled, the dock and
  keyboard feel as before, nothing lands late · pong.
- 2026-10-23 · #153 (commit "feat(widgets): widget pages settle on the wall's spring") · on
  Home with two or more pages, a quick flick and a slow drag past the commit point, and a short
  drag let go to spring back, in Slide and in a turning page transition: the page settles like
  the wall does (a flick lands quickly, a slow drag eases in), no step at the release, no
  overshoot, the wallpaper pans with it; Animation speed Slow and Off still apply · pong.
- 2026-10-23 · #151 (commit "feat(launcher): the App menu as grouped rows with an arrow") · the
  App menu's open and close on pong: the open's slight overshoot out of the arrow, the 83 ms row
  fade, the 233 ms close, one long-press buzz on open (none twice, none with Haptic feedback off)
  → feels like Launcher3's, never laggy · pong.
- 2026-10-25 · commit "flip end pins at the old clips' size" · Flip Clock widget, the expanded bar
  and the dock: each card shows a clear small rectangle at both ends of the split line (3.2dp by
  7.4dp at card scale, a pixel past the card's edge), under the digit so none crosses a glyph; no
  leaf shading at the fold; the flipping leaf carries no pins and they stay put between flips ·
  pong.

## Owed since before 2026-10-26
- 2026-10-25 · commit "fix(statusbar): the status row flows around the camera and clears the
  screen's corners" (#163) · on pong with the bar along the top in Full screen: the gap sits on
  the camera, nothing hides under it, the row's first and last items clear the corner curve in
  Docked and Floating; folding the bar open and shut moves no chip under the camera; Camera
  cutout › Custom moves the gap with Position and resizes it with Width, Off removes it · pong.
- 2026-10-25 · commit "fix(graphics): the benchmark bar stands apart from the cards, and its
  output fits" · during a run the floating bar reads as a layer above the cards (tint, outline,
  shadow) in light, dark, black and the Material You scheme; the terminal's lines mostly fit
  without wrapping and the text stays readable; rotate mid-run and the text resizes · pong.
- 2026-10-25 · commit "feat(settings): run the graphics benchmark on its page, in a read-only
  terminal" · the run panel and the confirmation read well in light, dark and black themes and at
  font scale 1.3 (the terminal box keeps the terminal's own colours); rotate during a run · pong.
- 2026-10-25 · commit "feat(settings): Sound and Media controls switches on the Linux apps page" · the
  Audio section's two switches and its status line read right and do not clip at font scale 1.3
  and in dark/light/scheme themes; Media controls greys out with Sound off · pong.
- 2026-10-25 · commit "feat(sound): one launcher-run sound server and media controls for every
  shell and distro" · Settings › Terminal › Linux apps › Audio shows "Sound kept stopping…" after
  three kills of the server within a minute (`kill -9`), and "Using your own sound setup" with a
  `client.conf` in `~/.config/pulse`; each line goes once the cause does · pong.
- 2026-10-25 · commit "feat(sound): one launcher-run sound server and media controls for every
  shell and distro" · a day of real use: sound from kew, Firefox and an xfce
  desktop survives closing them, the screen off and an hour idle (the reporter's moto g15 case);
  battery at rest no worse than before (the server suspends its sink when idle) · pong.
- 2026-10-25 · commit "fix(dock): each Peek glass surface wears its own reflection fade" ·
  Fancier glass on, Peek, gesture navigation: under each icon a mirrored icon starts right at
  the icon's lower edge on the card (the strongest part, about 29 px on pong, above the strip)
  and fades on down behind the pill with no break, step or dark line where the strip starts;
  before the fix the card above the strip showed none of it (screenshot
  `peek-dock-bug.png`, 10-25). If the card part is still empty, `adb logcat -s
  PeekGlassReflection` prints each view's parent, child index, size, origin and band: send that
  line for the host · pong.
  > Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design.
- 2026-10-25 · same commit · the band at the pill's height: the strip under the pill reads ~25%
  darker than the card right above it in the gaps between icons (pong screenshot: card
  48,69,141 → strip 29,53,112 at x 328), with or without a reflection; this fix does not touch
  it (the strip's glass and tint are the shared under-pill code). Judge whether it also shows
  under the Tray; if only under Peek, it is the card's own glass program, if under both it is the
  strip's · pong.
- 2026-10-25 · same commit · a page swipe and an icon press under Peek, Fancier glass on: the
  reflections ride with the icons with no stutter, GPU bars flat at rest · pong.
- 2026-10-25 · commit "feat(dock): draw the Peek glass card and the icons' reflections on it" ·
  Home, Docked, Dock card → Design → Peek: a dark glass card inset about 3% from each side with
  generous top corners, the icons' centres on its top edge, no lower corners anywhere, the card
  running on under the gesture pill with no seam or step where the strip under the pill starts,
  the rim on its top and sides continuing down the strip's sides; the row's end icons stand inside
  the card · pong.
  > Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design.
- 2026-10-25 · same · Fancier glass on (managed wallpaper, Android 13+): each icon's reflection
  hangs from its lower edge and fades and blurs down the card into the strip; pressing an icon,
  a notification dot arriving and an icon changing show in the reflection on the same frame; a
  page swipe carries the reflections with the icons; at rest the GPU bars stay flat (no redraw)
  and nothing janks during a swipe · pong.
- 2026-10-25 · same · Fancier glass off: the reflections are soft still pictures that come back
  about 0.2 s after an icon or a dot changes, step away during a page swipe and return on the page
  the row lands on; no redraws at rest · pong.
- 2026-10-25 · same · the reflection hangs from the icons' lower edges, not from the card's top
  edge as the brief said (mirrored about the icons' centres it falls exactly under the icons and
  never shows); judge the look, the line is one constant (`PeekGlassGeometry.compute`) · pong.
- 2026-10-25 · commit "feat(editor): a Reflection slider on the Dock card for Peek glass" · Dock
  card: Reflection shows only while Peek is the design (Tray/Beads/Strip hide it, picking Peek
  brings it back without closing the card); 0 hides the reflections, 100 is strong, the default
  50 is clearly visible; dragging it updates the dock live without stutter; the card's other rows
  look exactly as before · pong.
  > Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design.
- 2026-10-25 · same commits · Peek glass falls back to the tray's slab (shelf and shadow under
  Floating included) with no reflection left behind: the keyboard up; the system
  keyboard lifting the dock; Search field on; the A–Z row on the dock; a Workspace window with the
  extra keys; and comes back as the card when each goes away. The long-press app menu over the
  icons is not reflected (by design) and nothing flickers under it · pong.
  > Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design.
- 2026-10-25 · same · Peek glass Docked narrows the apps row by the card's inset plus 4 dp, also
  where it falls back to the tray (a Workspace window on the shared layout): judge the icons'
  size there; 3-button navigation (taller strip, buttons over the card) and no navigation bar
  (the reflection only has the air under the icons) · pong.
  > Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design.
- 2026-10-24 · widget settings sheet (7fd67a8c8) · Clock gear: the bottom sheet of cards matches
  the mockup (~/reports/clock-settings-2026-10-24/); real faces in the tiles, check badge on the
  selected one; Save and the Glass labels show their text; the selected Glass segment's corners are
  rounded; Save stays above the keyboard in the Second clock editor; Cancel, Back and swipe-down
  discard; Weather's gear in the same cards · pong (no emulator).
- 2026-10-22 · #133 · Slide to Home with Beads, Search field and Drawer tile on: `dumpsys
  gfxinfo` framestats over ten slides each way against the merge note's baseline (median 17 ms,
  p99 57 ms); no worse, no visible step at the settle; both Styles · pong, release build.
- 2026-10-21 · chrome unification · Workspace → Home swipe slow and fast, keyboard up and down:
  the dock never sinks then snaps, only the extra keys fold; Beads swell and fuse into the slab as
  Home slides away and shrink back out on return, no bare dock or square frame; the Workspace dock
  settles as one frosted slab · pong for jank (first confirm Beads draws at all: the emulator
  showed a slab, "Found in the sweep" 1).
- 2026-10-21 · Border drag between windows starts reliably near the seam; taps, long press, dock
  paging and selection are unaffected; last-row swipe, diagonal, short flick, A–Z scrub · pong.
- 2026-10-21 · Three windows, keyboard up on the last: rightward swipe on text, border drag and
  chip tap to the previous window at 60 fps, the dock and keyboard stay put every frame · pong.
- 2026-10-20 · glass refraction · Taste: page drag 18°, held border 6°, pane press 1° read as
  refracting tipped glass; the glint travels round the corner with the tip and fades at the
  settle, rest light restored with no top-left smear; knobs TILT_* and in GlassRefraction · pong.
- 2026-10-20 · glass refraction · Frame time of a held page drag and a seam fling, two panes,
  Living glass on vs off (`perf-frametime.sh`); report any p90 worse than off beyond noise · pong.
- 2026-10-19 · page effects · Depth, Stack, Carousel, Fade with a glass pane, a glass widget and a
  Home float: the frosted wallpaper inside slabs never reads misaligned while the page scales,
  nothing snaps at rest; frame time of each effect vs Slide, drop any effect with p90 worse beyond
  noise · pong.
- 2026-10-19 · wall seams · Home → terminal slide with own layouts: dock leaving and bar arriving
  as one motion; `Wall.seamLayout`, `Wall.seamDress`, `Wall.canvasReach` frames not red against
  the pre-roll frames; a widget never visibly reflows on the first slide frame · pong.
- 2026-10-19 · Body-swipe angle: 1.5× across-over-down pages, vertical scroll never pages, a lazy
  diagonal flick does, start-on-text and border feel the same · pong.
- 2026-10-19 · settings restructure · Taste of the Settings root, Home and Terminal sections
  against the approved plan (names, order, summaries) and the new drawer rows' wording; General ›
  Animation speed Slower, Faster, Off visibly change Home swipe, palette open and float-out · pong.
- 2026-10-19 · On the Surface, landscape and portrait: two-pane Settings list and section read
  well side by side, light and dark · surface.
- 2026-10-19 · Display window arrival and departure feel like a window switch, no empty or black
  frame; plank tilt on a border drag off the display once its still copy is up · pong.
- 2026-10-18 · release build · Start in = Terminal cold start with no Home flash (the emulator
  landed on Home: "Found in the sweep" 2); Appearance over Home set apart (Floating, Margin 24);
  dark theme, rotation, font scale · pong.
- 2026-10-17 · Fresh-session welcome card reads well over light and dark wallpaper (the emulator
  showed its description lines nearly invisible on dark glass in the light theme); "Tap to read
  the docs" opens the guide · pong, release build.
- 2026-10-16 · touch engine · After days of typing on 1dbeda5b1,
  `project-docs/verification/touch-engine-passbar.py --pong`: space take-backs drop 30%+, no
  other key's rate rises · pong.
- 2026-10-15 · voice · One sitting by voice: dictate a sentence the cleanup changes, edit the
  card text, marks stay and move with typing, committed text equals what was shown; Mic
  sensitivity Normal and High pick up soft speech, clicks never open a phrase · pong.
- 2026-10-15 · terminal · Drag, fling and settle a long transcript with bold, 256 colours, URLs, a
  kitty image and text-sizing blocks, one and split panes, keyboard up and down: every row lands as
  before, blocks whole, cursor row right, find overlay tracks · pong.
- 2026-10-12 · Export settings, then Import settings as the default home: the launcher returns as
  home within seconds with the same look, layout and font size, no home-app picker · pong.
- 2026-10-13 · TAI · E4B GPU load near 3.7 GB free with a memory hog: `oom_guard` stops the
  runtime, launcher and Shizuku stay, booked as stop not crash · pong, by hand, everything saved.
- 2026-10-23 · ported from 1.3.0-pre.2 · Daily use with the real GPU and Firefox: display keyboard
  and touchpad, the mode button's look and TalkBack, Qt and dialog focus, drawer search from
  Keyboard off, the xterm text tap gap; stock x11 Chromium opens from the drawer and plays video
  with sound once the pulse stopgaps are removed · pong, release build.
- 2026-10-23 · ported · Fullscreen on: the window bar sits at the top with no empty band on Home
  and Workspace; does the punch-hole camera cover window-bar chips · pong, release build.
- 2026-10-22 · round-fix branch, by hand · No icon reflection over the docked keyboard on the
  terminal; Glass 0 shows only the rim; chip-jump `TermuxWindowBar` log trace · pong.
- 2026-10-22 · second drop · Home → window 2 → window 1 by chips leaves no wallpaper gap above the
  extra keys, also split; the apps row → Home slide shows icons at their final size, Docked,
  Floating, Beads · pong.
- 2026-10-25 · commit "feat(wall): the page overview replaces the Edit pages list" · Pinch in
  on Home's free area, Home's sheet › Edit pages, and Settings › Home › Edit pages all zoom out to
  one strip: Home pages, a gap with a thin divider, then the session's windows (display where its
  chip stands); the zoom out and back in has no jank and no flash at either end; the wallpaper
  stays full-screen behind; the focused card is live (clock ticks, terminal text scrolls, dock
  shows) and the next card peeks in from the right; red × centred on each card's top edge (none on
  the last Home page), home button on the bottom edge of Home cards only, filled on the default
  page and outlined elsewhere, tap makes that page the default; dots below, three dark pills at the
  bottom, legible at font scale 1.3 · pong.
- 2026-10-25 · same commit · Scroll and fling settle on a card; cards you have scrolled past show
  their picture afterwards (not the live page or a wrong page); a terminal card never focused shows
  its text; the display card shows the display's picture, and the display's surface never shows
  through the cards; hold a card and drag: its own half makes room, dropped across the seam it
  springs back, dropped in its half the order sticks after the overview closes (Home pages, floats
  and the default page follow; window chips follow) · pong.
- 2026-10-25 · same commit · × on an empty page or an idle terminal goes at once; on a page with
  items, a terminal running something (`sleep 100`) or the display: the card goes with an
  "Undo" snackbar above the pills; Undo brings it back in place; after the snackbar times out, or
  another action, or closing the overview, it is really gone (the `sleep` shell is killed only
  then; the display stops) · pong.
- 2026-10-25 · same commit · + Add page with a Home page focused inserts right after it, with a
  window focused after the last Home page; + Add terminal / + Add display after the focused window,
  or first from a Home page; + Add display greyed while a display is open; Back and a tap on a card
  zoom into that card and the wall rests there (Back from the Settings row returns to Settings
  › Home); TalkBack reads each card, its × and its home button · pong.

## Graphics acceleration page (#162)
- 2026-10-24 · same · Run benchmark on pong (Adreno): every fitting profile gets a score, the
  fastest wins, the Automatic row and the Set up Linux apps summary name it; pick another
  installed profile and open a GPU app: it draws, and glmark2-es2 names that renderer · pong, by
  hand.
- 2026-10-24 · commits "feat(x11-server): a headless server never announces itself…" and
  "fix(x11): the GPU benchmark tests on a headless display of its own…" · display on and showing
  a session, Run benchmark: the display window never switches or reloads during the run, and
  afterwards shows the same session, still connected, glass intact, no "soft reset"; the log
  names the test display (:7 or the first free number above) · pong.
- 2026-10-24 · same · display off, Run benchmark to the end, then once more stopped with Ctrl-C
  during step 5: afterwards no `termux-x11` process (`ps -ef | grep termux-x11`) and no new socket
  in `$PREFIX/tmp/.X11-unix` · pong.
- 2026-10-24 · commit "feat(settings): a Graphics acceleration row on Linux apps" · Settings →
  Linux apps: a Graphics acceleration row with an icon right under Set up Linux apps; tap it: the
  page opens, Back returns to Linux apps; search "graphics" finds the page under Linux apps; the
  guide's own Graphics link still opens it · pong.

## Power-user round, wave 1 (2026-10-25)
- 2026-10-25 · b6b33bc7c · Contrast floor on pong: a Powerline/starship prompt on a transparent pane has no colour seams at the arrows; typing, scroll and heavy-output frame times match the baselines in docs/agents/performance.md · pong.
- 2026-10-25 · 4957e1b52 · A floating terminal on Home fades with the drawer and comes back without a flash · pong.
- 2026-10-25 · — · First tap on an A–Z letter whose apps aren't pinned: how long the grey loading tiles show (decides whether to pre-render) · pong.

## Power-user round, wave 2 and follow-ups (2026-10-25)
- 2026-10-25 · b27f2b2df · First tap on an unpinned A–Z letter: icons already there on release; repeated scrubs leave no memory growth · pong.

## Power-user round, wave 3 so far (2026-10-25)
- 2026-10-25 · 5b5b34d01 · Five seconds for Undo: long enough in real use? · pong.

## Power-user round, Home ↔ dock and shortcuts (2026-10-25)
- 2026-10-25 · 6b6fc51b8 · Drag feel on pong: the hold, the sideways pickup from the dock, no jank in the carried picture · pong.

## Editor redesign (2026-10-26)
- 2026-10-26 · editor redesign wave 5 (commit "feat(launcher): A–Z glass off, Faint and Pull
  tab") · A–Z Pull tab: Back still works from that edge above and below the tab, and the page
  swipe never takes a drag that began on it (Faint and Pull tab on Right, Left and Top, Home and
  Workspace, Docked and Floating seen on emu 10-26; injected edge swipes cannot prove Back) · pong.
- 2026-10-26 · editor redesign wave 5 (commit "feat(launcher): long-press popup on the dock,
  status bar and keyboard") · the dock popup under Floating Style, on Home and the Workspace,
  keyboard up and down (dock, status bar and keyboard popups under Docked seen on emu 10-26) · emulator.
- 2026-10-26 · wave 4 · The welcome page's two choice cards: do they read as the app's segment style? · pong.
- 2026-10-26 · wave 4b · Dark labels with a pale glow on a light wallpaper: does it read as Home's label, or should the shadow stay dark always? · pong.

## Home ⇄ Workspace as one motion (2026-10-26, f30d90c1c)
- 2026-10-26 · A spring-back to Home leaves Home's room intact (no stray bottom inset) · pong.
- 2026-10-26 · Lens beads and the Search field during the crossing; a plain border with the pre-size · pong.
  > Superseded 2026-12-16: Peek glass, Lens beads and Wall strip are retired; Glass tray is the only design.
- 2026-10-26 · Halves dressed alike under Slide: keyboard timing unchanged from the 09-27/28 calls · pong.
- 2026-10-26 · Home-only swipes, Peek, the drawer, reduced motion and Animation speed off: unchanged · pong.
- 2026-10-26 · Perfetto: first-frame cost of the stack picture (trace section Wall.stackPicture) and memory while a crossing runs; below Android 10 the old dip runs · pong.

## Fix batch (2026-10-26 night)
- 2026-10-26 · f8b7497f9 · The slimmer A–Z Pull tab (about 15 dp) is still easy to grab with a thumb · pong.
- 2026-10-26 · 898eaa163 · Holding Backspace or a key's edge no longer repeats; is the 4 dp band the right size in the hand? · pong.

## Look grid, editor redesign, landing and sound (2026-10-30/31)
- 2026-10-31 · 7ad038290 · Home → Terminal with the keyboard up: no soft frame at the landing. The log shows one resize per crossing on pong; the frames at `~/reports/device-checks-2026-10-31/05-frames-h2t/sheet.png` look clean, but the eye decides · pong.
- 2026-10-31 · c579644da · Launcher vibration off (Settings › General): no tick from the page overview, the strip row, the bars list or the window bar · pong; `dumpsys vibrator_manager` cannot tell which touch vibrated.
- 2026-10-31 · 2760842ad.. · the editor's springs: the card swap Dock → Status bar (fade out and back, rows rising a little), the sheet's detent moves, the editor's enter and exit, Reset this row's overshoot, Reset card's rows one after another, the wallpaper page's rise and fall (watch for a flash at the end of the fall) · pong; frames at `~/reports/device-checks-2026-10-31/09-swap/sheet.png` and `17-open-editor-frames/sheet.png`.
- 2026-10-31 · 2760842ad.. · "Reset this row" is reached by a long-press on a row's name; on pong the checker's long-press on the name moved the slider instead, and a hold higher up opened the What chip's popup. Is the name a big enough target with a thumb? · pong.
- 2026-10-31 · a04acf498 · the terminal More sheet and Home's long-press card both wrap long labels onto two lines at pong's width ("Command palette", "Share transcript", "Kill process (8944)", "Launcher settings"): keep, shorten the labels, or drop to one column · pong, taste; shots `02-terminal-more-sheet.png`, `20-home-longpress-card.png`.
- 2026-10-31 · 0f2cf4a04 · a sound longer than the 3 s grace (the checker's 5 s clip) ducks the music for 3 s and then pauses it, and VLC does not resume afterwards (its own choice on a permanent loss). Is 3 s the right grace, and should a short-sound stream ever be promoted? · pong, policy.
- 2026-10-31 · f2b4cc385 · Home → Terminal swipe: Home's dock rides out with its page (gone at 0.43 s), the band under the arriving terminal stays empty until the landing (0.89 s), then the strip row and keyboard rise over about 0.16 s. One resize, invariants clean (pong, `~/reports/device-checks-2026-10-31/29-swipe2-dock-frames.png`). Does the half-second empty band before the rise read as a pause? If so, the rise could start on the settle's last stretch instead of at the landing. Also: a swipe turned back before landing, and Terminal → Home, by hand · pong.

## AI low-memory retry (2026-11-01)
- 2026-11-01 · 1ac2f4ef6 (#191 follow-up) · a GPU load that Android's low-memory killer ends
  (503 `tai_runtime_crashed`, `exitReason: "low_memory"`) is tried again by the next automatic
  load five minutes later at the full window, with `memoryBudget.retriedAfterLowMemory: true`;
  within the five minutes an automatic load reports the GPU skipped for memory and loads on CPU.
  Only a real kill shows it: the Saga reporter on #191 is the device, or pong with memory filled
  by other apps during a cold GPU load · pong or the reporter's reply on #191.

- 2026-11-17 · feat/wr-step3 · the keyboard following the finger in a Home ⇄ Terminal swipe (it now sinks over the middle of the way on the look's curve instead of being gone by half, and the chrome rests over the first and last fifth of the way): does it read right under the thumb, slow and fast, and with Stack, Depth and Fade page transitions · pong.

## Editor motion (2026-10-31, moved from device-checks.md)
- 2026-10-31 · look grid W2/W3 editor springs · on pong, by eye: a card swap (dock, then the status bar) fades the title, glyph, chips and rows out and back relabelled with the rows rising a little and the ring flying from one to the other, the sheet staying at half; opening the editor drops the bar in and the Appearance ring grows to stand 4dp out round the whole frame, not clipped; changing page with a card up fades the ring out and back in on the new page's surface once it lands; the Wallpaper page rises over the card and falls on Back with no flash at the end and the card at its old detent, Done closing both in one reveal; Reset this row springs the slider with a small overshoot and fades the dot, Reset card moves the rows one after another, quickly, top to bottom; with Remove animations on, moves jump while fades still run · pong.
- 2026-11-20 · fix/herdr-snapback · Typing with the cursor trail on (Default style, kitty.conf naming no trail): press Enter, then type a word at a normal pace, in herdr and in fish directly, Fast engine. Passes when no key leaves a cursor-coloured block on the cell behind the cursor (the "snap back"), while a newline, a Home or a pane switch still draws its trail · pong.

## Notifications list swipe (2026-11-26)
- 2026-11-26 · widgets/notifications-list · The swipe's feel on the Notifications widget: a row follows the finger one to one up to the arm (50 dp) and then slows, the accent area with the reply arrow comes into view from under its end, and the release settles in a short spring; the right-hand direction (new, not in the design) dismisses on an error-tinted ground with a close mark; a row without a reply gives only a little. Is 50 dp the right arm and does the dismiss direction read as intended · pong, by hand.
- 2026-11-26 · widgets/notifications-list · Paging Home around the widget: a sideways swipe that starts on a row belongs to the row and never pages Home (the row claims the drag from half the touch slop and tells the pager not to take it); a swipe that starts on the widget's header or on the page beside it still pages; a slow diagonal swipe that turns vertical hands the gesture back to Home (drawer, shade); long-press on a row still enters the widget edit mode · pong, by hand.
