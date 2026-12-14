# Device map

How a test agent reaches each part of the launcher over adb, so a device check spends its time
checking rather than exploring. Commands use the `ad` tool of the host's android-control skill;
plain `adb -s <serial>` works the same. Add what you had to find out; fix what turned out wrong.

Sections dated before December 2026 were recorded on the removed wall desktop. Their adb routes,
Linux app and settings steps still apply; the screens they name (the wall, the Appearance editor,
the Layout editor, window chips) do not exist now.

## The app

- Package `com.termux` on the Termux edition (`com.termux.launcher.nix`, `io.vaj.tl` on the
  others). Main activity `.app.TermuxActivity`; it is also the HOME activity.
- Build for the emulator: `gradle-slot :app:assembleDebug`, then install
  `app/build/outputs/apk/debug/termux-app_apt-android-7-debug_x86_64.apk` (`ad install` keeps
  data). Pong runs staging or diagnostic builds during development; the release build only just before an update ships (`docs/agents/building.md`).
- After installing on the emulator the launcher becomes home. Before handing the emulator over:
  `ad shell cmd package set-home-activity com.google.android.apps.nexuslauncher/.NexusLauncherActivity`.
- Leases: `ad lease status` shows only the time left on a lease. Its true age is the `since=`
  epoch in `~/.local/state/ad/leases/<slot>`; read that before applying the 30-minute rule, and
  never take a lease over: a long holder is usually another session's sweep. Ask that session.
- Owed checks: `project-docs/device-checks.md` (agent-drivable, can run here) and
  `project-docs/developer-checks.md` (the developer's hand; never worked by an agent).

## Running commands inside the app

Debug builds allow `run-as`. With this prelude, `ad runas` runs anything in the terminal's own
environment and prints the output — no typing into the terminal, no reading files back:

```bash
export AD_RUNAS_PRELUDE='P=/data/data/com.termux/files; export HOME=$P/home PREFIX=$P/usr TMPDIR=$P/usr/tmp PATH=$P/usr/bin:/system/bin LD_PRELOAD=$P/usr/lib/libtermux-exec-ld-preload.so TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable; cd $HOME'
ad -s emu runas com.termux 'launcherctl pane list'
```

- `launcherctl` (`launcherctl --help`, `docs/en/LauncherCtl.md`) changes the live UI from there:
  `pane open|resize|close`, `window open|focus|close`, `keyboard show|hide`,
  `wallpaper set FILE`, `launch <app>`, `notify`, `toast`, `clipboard copy|paste`.
- To see a command run in the UI, open your own pane and drive it: `id=$(launcherctl pane open
  --print-id --no-focus)`, `launcherctl pane write "$id" --enter 'cmd'`, `launcherctl pane read
  "$id" --lines 20`. `pane write`/`read` refuse panes you did not open (`not_owned`).
- Typing into the user's own pane needs `ad type` one word at a time with `ad key SPACE`
  (e.g. `seq -s w 1 900` fills the pane with long lines).
- `launcherctl keyboard show|hide` raises or drops the in-app keyboard without a tap.
- A fresh `pre` debug install starts Docked, light, font scale 1.0, and opens with a Welcome sheet
  (Skip the tour), a media-permission dialog and a "You're set" card (Start).
- **The Look page's Depth slider is not offered until a wallpaper is set from the launcher**
  (nor in Lazy mode, with Fancier Glass off, or below Android 13). Push a PNG to `/data/local/tmp`, `chmod 644`, then
  `ad runas com.termux 'cp /data/local/tmp/x.png $HOME/x.png; launcherctl wallpaper set $HOME/x.png'`
  (an `/sdcard` path is refused). There is no unset: the emulator keeps that wallpaper.
- `launcherctl keyboard hide` can answer "inaccessible" right after the editor closes; retry.
- A second `launcherctl wallpaper set` (or picker apply) used to drop the Look's blur and opacity
  back to the install's first values (PR #74 fixes it). Until that lands, re-apply the Look after
  a wallpaper change.
- A long-press on the terminal's text starts selection; the terminal action sheet (with Kill
  process, whose confirm is a centred glass card) is the terminal view's context menu, not a
  `launcherctl` command. Other centred cards: the palette's confirm entries. The session browser's
  Rename is inline in the drawer, not a card.
- Pinned dock icons: long-press the dock's empty hint → the pin editor lists installed apps as
  checkable buttons (Calendar, Camera, Chrome, Clock on the stock image) → Done. A letter tapped in
  the A–Z row shows that letter's apps only until the next touch.
- Prefs live in `shared_prefs/com.termux_preferences.xml`; edit them **before** a force-stop,
  never after (AGENTS.md, "It is the home screen").

## Places

| Place | How to get there | Useful ids / text |
|---|---|---|
| Settings | `ad shell am start -n com.termux/.app.activities.SettingsActivity` | `settings_search_input` finds any setting by name; rows by `title` text (Appearance, Apps, …) |
| Appearance editor | reliable: `ad shell am start -n com.termux/.app.activities.SettingsActivity` → Appearance (the root row opens the editor); Done returns to Settings, Back twice to the terminal. Shortcut: long-press the top-left corner of the pane (`long 40 262 900` on the emulator at 420 dpi), then tap Appearance within about a second (`ad find Appearance`); it only opens Appearance when the pane shows no resize handles | pages `appearance_page_mode_wallpaper`, `_look`, `_icon_pack` (Layout has no id: it is the grid icon in the top pill, about 655,218); styles `appearance_editor_style_docked`, `_floating`; Done `appearance_page_done`. Tap by id: the tab row shifts per page. Changes apply only on Done. Look page: tap a Look by its label (Clear, Mist, Tint, Solid, Custom). Sliders (Blur, Depth, …) are vertical and fill from the bottom; a drag must start inside the slider (y about 1980–2295): `ad swipe 745 2270 745 1850 800` takes the fourth slider (Tint) to 100% with six columns, `2000 → 2310` to 0. With the glass edge drawn, Depth is a seventh, last column and the others narrow: find the column's x first. Tapping a status pill in the preview swaps the sheet to Status bar controls; Back with changes asks Keep editing / Discard / Save |
| Icon size, Icons per page | Appearance editor → Layout page | value shows only on screen (not in the accessibility tree); read it from a `zoom` crop |
| Command palette | tap the terminal so the keyboard is up, then swipe up on its space bar: `ad swipe 540 2250 540 2000 250` | type to filter, `ad key DPAD_DOWN` moves the selection; chip strip kbd, pick, split, font; app chips need usage history; a theme change closes it |
| Icon pack | Appearance editor → `appearance_page_mode_icon_pack` (tap a tile by its label, `ad tap Arcticons`; coordinates miss); a pinned override: long-press a dock icon › Change dock icon › a pack › an icon; (the editor reopens on its last page) | tiles `icon_pack_tile_label` (tap the tile art if the label does not take); "Pinned app icons only" is `icon_pack_pinned_only`, on by default. MBE Style (`me.iacn.mbestyle_27.apk`, F-Droid) installs as a PNG pack |
| AI models | Settings → Model centre; Export/Import use the system folder picker (USE THIS FOLDER, then ALLOW), export lands in `/sdcard/Documents/Termux Launcher models` | Get models goes stale after a `tai delete`: leave and re-enter the page. `emu` keeps Gemma E2B installed (Default model = E2B/CPU) for AI checks; its 6 GiB is under E2B's RAM advice, so an Assistant send fails `autoload_preflight_not_clean` until `tai load --cpu`. There is no `tai chat`: test the endpoint with curl to `/v1/chat/completions` (endpoint and token are in Termux's own `~/.launcherctl/`, so read them with `ad runas com.termux`). The Assistant page is one swipe left of Home. After `tai unload` an Assistant send fails at once with `autoload_preflight_not_clean`, so a cancel-during-load check can't be done on emu. Edit pages' "Add assistant" is at about 871,2220. `ad logcat` follows forever: use `ad adb logcat -d --pid=$(ad adb shell pidof com.termux)` for a dump |
| Keyboard layouts | Settings → Keyboard → Layouts (list at about 487,1242) → Layouts (487,671); a tap on a catalogue row slides its strip open, `ad find` by description works ("Add Colemak to the cycle"); cycle to the next layout by swiping down on the space bar: `ad swipe 540 2200 540 2330 250` | — |
| App drawer | reliable: on Home's free area `ad swipe 540 1700 540 900 700` opens the palette with the in-app keyboard; type `>` with an up-right flick on the v key (`adb shell input swipe 535 2130 575 2070 250`; a tap types the letter, symbols are corner flicks), then tap d r a w e r at 327,1968 / 381,1826 / 114,1968 / 168,1826 / 273,1826 / 381,1826 (0.3 s apart) and the "App drawer" row at about 300,1195; `ad ui` then shows `app_drawer_host`; `ad back` closes it. The dock's swipe-down gesture opens it only about one time in three on the emulator (`input swipe 540 2150 540 2390 50`; slow swipes never), so do not rely on it. A slow upward drag from the dock row opens Edit pinned apps (Close at 680,2304) | drawer ids `app_drawer_host`, `app_drawer_glass`; a swipe on the dock's letters scrubs that letter's apps into the dock instead |
| Pinned apps | unpin one: long-press its dock icon → Unpin (about 160,1410; the popup is not in `ui`, screenshot it). Edit sheet: long-press an empty dock spot (about 800,1531, not 540); the first row's remove is about 938,692 and rows shift up after each removal (a tap on a row still animating out is ignored: space taps ~1.5 s); pin from the sheet by searching (field about 540,1484) and ticking the row (`ad swipe x y x y 1200`) → "Edit pinned apps": tap names under MOST USED, then Done; remove with "Remove from pinned apps" | a letter in the dock strip shows that letter's apps in the dock; the letters shift when an app is installed. The dock's grid glyph (about 810,1700) opens a split pane, not the drawer; a pane opened that way is not `launcherctl`'s to close (`exit` in it) |
| Split panes, window chips | `launcherctl pane open` / `window open -- CMD` (a command is required) is faster than the UI; `window close <id>` | window chips switch windows; on Docked, the grid glyph on the dock row opens a split |
| Sessions sidebar (legacy) | tap the session indicator `terminal_sessions_indicator`, the number box left of the chips | after it closes, focus stays on the indicator: tap the terminal before typing |
| Widgets page | tl16 1080×2400: long-press a free Home cell (e.g. 540,1990) → "Add a widget" ≈806,1338 ("Edit widgets" ≈300,1633); Termux Launcher group ≈400,630; edit mode gear ≈143,195, X ≈60,195, ✓ ≈827,178; page swipe `swipe 900 2060 150 2060 250`. Wall store `shared_prefs/launcher_widget_repository.xml` (built-in ids negative; an overlap refuses the whole wall, tag `LauncherWidgets`; force-stop before seeding) | `WidgetPaneView` |
| Voice pill | needs a microphone: pong only | — |

Motion invariants: with Settings › Debugging › Motion log on, drive the page changes, then `project-docs/verification/motion-invariants.sh <serial>` exits 1 and lists any `INVARIANT` line the log recorded; `launcherctl motion-log dump` carries the count as `"invariants"`.

## Routes since the editor redesign (2026-10-26)

Several rows above predate the 10-26 editor redesign; where they disagree, these win.

- **Settings root** is Your launcher (Home, Dock, Terminal, Linux apps), Everywhere (Appearance,
  Keyboard, Notifications, On-device AI), System (General). Appearance opens the editor directly.
  Pages take a few seconds to draw on the emulator: tap after the title and content are both up.
  Back at the root leaves Settings. Settings dialogs (Use as, Animation speed, Terminal effect) are
  not in `ad ui`: screenshot and tap coordinates.
- **Appearance editor**: a card sheet at peek, half or full over a live frame. It opens at half;
  Done, Undo and the Portrait/Landscape chip show only at peek (drag the handle down; Done about
  740,2065). Back twice gives Unsaved changes. A page swipe on the frame switches Home/Workspace.
  `am start ... --es <DOCK_TUNING_SECTION extra> dock|workspace|keyboard` opens a card on a running
  instance. Hidden elements come back from the **Elements list** at the end of a screen's card
  (there are no hidden pills any more). The editor drops the in-app keyboard: `launcherctl
  keyboard show` again after.
- **Dock card**: swipe the sheet up (540,1650→540,700) and scroll inside y 1821–2400. Style is
  `ad find Docked` / `ad find Floating`; Dock type (Tray, Beads, Strip, Peek) below it. A–Z
  settings (`ad find "A–Z settings"`): Position, Glass background, Show (Shown, Faint, Pull tab).
  A–Z Position is kept per screen, per style and per orientation. Prefs: `app_launcher_dock_style`,
  `layout.home.dock_design` (`peek_glass` for Peek).
- **Long-presses**: on bare dock, the status bar or the keyboard's frame margin (not its strip
  icons) a hold opens the Edit/Hide popup, which dismisses itself in a few seconds. The pinned-apps
  sheet is no longer on a bare-dock hold. For app icons use raw input (`input motionevent DOWN x y`,
  hold 1.2–1.4 s, `MOVE` steps, `UP`): `ad long` can launch the app. A lifted Home icon shows Remove
  (about 245,178) and, for user apps, Uninstall (about 705,176).
- **Home actions sheet**: long-press about 540,1200 for 1.2 s: Terminal, Add a widget, Add an app,
  Add a page, Edit widgets, Edit pages, Lock layout switch (about 900,1862), Wallpaper, Appearance,
  Launcher settings, Help. Home's grid is 4×5 at 420 dpi, first cell about 143,383.
- **Drawer**: A–Z letters scrub into the dock and do not open it. Keyboard up, wait 2–3 s, swipe up
  on the space bar for the palette, then the "open" chip (about 250,1340) or type `drawer` and tap
  "App drawer". `adb input text` does not reach the palette field. "Open keyboard automatically"
  is `app_launcher_drawer_search_on_open`, default off.
- **Widget picker**: Home actions › Add a widget; dismiss by a held motionevent drag from the
  handle (a fast `input swipe` releases at zero velocity and can leave it half open).
- **Terminal effect**: Settings › Terminal › Text & display › Terminal effect (pref
  `terminal_retro_effect`). Terminal Opacity is the Terminal card's second slider column (x about
  224).
- **Rotation**: `ad` has no settings subcommand; `ad adb shell settings put system user_rotation N`
  with `accelerometer_rotation 0`.
- Chrome first run: "Use without an account" about 540,2005, then More, Got it. Tapping Calendar
  starts a Google sign-in: force-stop `com.google.android.calendar` and `com.google.android.gms`.

## The app drawer's search (pong, 2026-11-24)

Three check runs opened unrelated apps on the developer's phone from here. The results list
collapses to the category grid the moment the search text is empty, and a tap already queued
then lands on whatever icon is under it.

- Leave the search with Home. Change the text by going Home and typing again.
- Send one tap at a time and re-read the screen before each tap on a result.
- Tap only a row whose subtitle says "Linux apps": the first row with the same name is usually
  the Android app.
- `ad type` does not reach the field; tap the launcher keyboard's keys (q row y≈1783, a row
  y≈1928, z row y≈2081 at 1080x2412).
- To open a Linux app for a check that is not about the drawer, do not search for it:
  `ssh termux launcherctl linux-apps` lists ids and names (tab separated), then
  `ssh termux launcherctl linux-app open <id>` opens it as a drawer tap would.

## Device quirks

- The X server needs `xkeyboard-config`, which lives in x11-repo: `apt install -y x11-repo && apt
  update && apt install -y xkeyboard-config` through `ad runas`. Then `nohup termux-x11 :0 -ac &`
  (with `XDG_RUNTIME_DIR=$PREFIX/tmp`) opens the Display window behind the one in view.
  `launcherctl launch Display` answers 500.
- Windows opened with `launcherctl window open` from one `ad runas` call cannot be closed from
  another (`not_owned`); they pile up across checks until the app is cleared.
- Wallpaper pan: a picture one screen wide cannot pan, so a parallax check needs a wider one
  (`launcherctl wallpaper set` with a 2160 px wide PNG). `ad record` on the emulator keeps only a
  handful of frames, too few to see a settle; log the offset instead.

- The emulator renders on the CPU: judge looks there, never motion or frame time.
- Injected swipes release with zero velocity; read the end state, not the fling.
- `ad ui` does not see dialog windows; screenshot and tap coordinates.
- `ad ui` truncates the terminal's text: read the terminal from a `zoom` crop, or run the command
  through `ad runas` instead.
- Force-stop the app after a density or font-scale change.
- `gradle-slot :app:connectedDebugAndroidTest` installs its own copy of the app and **uninstalls it when the run ends**: the launcher's data (prefs, managed wallpaper, pins, tour) is gone and the next `ad install` is a first run. Run device checks before the instrumentation tests, or set the state up again after.
- Settings reopens on the page it was left on: Back to the root before searching (`settings_search_input`).
- Voice: with no speech model the dictate action opens Google's dictation dialog, not the card, and
  the emulator has no microphone; the card's checks run on pong.
- A contact with a photo: grant `com.termux` READ_CONTACTS, `content insert` into
  `content://com.android.contacts/raw_contacts` and `/data`, push a PNG to `/sdcard/Pictures` and
  broadcast MEDIA_SCANNER_SCAN_FILE, then `am start -a android.intent.action.EDIT -d
  content://com.android.contacts/contacts/lookup/<key>/<id>` → Add picture › Gallery › Save.
- `ad runas` needs `AD_RUNAS_PRELUDE` exported in the same shell call.
- Dock zoom crop: `ad zoom 0,1455,1080,1650` (commas). Palette app rows need a typed name (`ad type cal`).
- The F-Droid site can be blocked by a filter; `mirror.cyberbits.eu/fdroid/repo/` serves the same APKs.
- Never `pkill -f` a pattern that appears in your own command line: it kills your shell.
- `-s emulator-5554` does not resolve until the emulator is up: `ad -s emu emu start` first.
- The Appearance editor reopens on its last page; the Icon pack page's switch is `icon_pack_pinned_only` (about 935,2030).
- The only AVD is tl16 (API 36); there is none for API 29/30.
- Renderer: `-gpu auto` crashes qemu in host libEGL within about 90 s of the launcher drawing
  (`coredumpctl list` shows it; the app's install is lost on the systemd restart). The drop-in
  `~/.config/systemd/user/android-emulator.service.d/gpu.conf` starts it with
  `-gpu swangle -feature -Vulkan`, which holds. `angle_indirect` is not offered by this emulator.
- A cold boot needs the quickboot snapshot moved aside first
  (`~/.android/avd/tl16.avd/snapshots`); `emu stop` + `emu start` reloads a broken GPU state.
- Swapping one debug build for another: uninstall first. `--no-incremental` over a different build
  fails the bootstrap ("reinstall completely"). A fresh install opens the tour: Skip the tour,
  Don't allow, Start.
- Crossing the wall: swipe left goes Home → window, right goes window → Home. A held mid-slide
  frame is `input motionevent DOWN`, MOVE steps, then UP; a start at x ≤ 100 or ≥ 1000 does not
  take.
- Settings root (10-24): Your launcher (Home / Dock / Terminal / Linux apps), Everywhere
  (Appearance / Keyboard / Notifications / On-device AI), System (General). The root's Appearance
  row opens the Appearance editor directly (no page); Home › Appearance and Terminal › Appearance
  open that place's card in the Appearance editor (2026-10-26: Layout mode is retired; Position
  and sizes are rows on the cards). Done (993,220), then `ad launch com.termux` (the Settings task
  stays in front).

## The wall rework (feat/wall-rework, 2026-10-18)

- Home's palette gesture: `ad swipe 540 1700 540 900 700` (an up swipe on the page's free area).
  A Home float opens from `ad long 540 1000` (a free cell) then the Terminal row of the Home actions
  sheet that slides up (`ad tap Terminal`; the sheet's rows are real nodes, unlike the old menu); on a
  full-size float Close is about 1006,283 and Minimise about 796,283.
  A float's bottom-right 28 dp is its resize grip: a page swipe that starts there resizes the float
  instead (with the keyboard up the grip rises to about y 1500 on pong). Start page swipes clear of
  any float, or with the keyboard down.
- The Terminal entry's menu is a long press at 76,2190 on the dock (New float here / New window).
  The dock's edit sheet is a long press at 540,2180; the Terminal entry is under MOST USED there.
- The Appearance editor on a named card without the corner tab (the Layout-mode intent
  `LAYOUT_EDITOR` was deleted 2026-10-26):
  `am start -n com.termux/.app.TermuxActivity --ez com.termux.app.extra.DOCK_TUNING true --es com.termux.app.extra.DOCK_TUNING_SECTION home|dock|status|keyboard|terminal|workspace`.
- Ctrl+Alt+F over adb: `adb shell input keycombination 113 57 34` (C=31, V=47, H=36).
- Migration seeding: force-stop, then `sed -i` through `ad runas` on
  `/data/data/com.termux/shared_prefs/com.termux_preferences.xml` (insert before `</map>`:
  `app_launcher_use_case_mode`, remove `app_launcher_start_in`, set `wall_migration_version` to 0),
  then `ad launch` for a cold start (`am start` into a live instance does not re-land).
- Always run `ad logcat` and `ad crash` under `timeout`; they follow forever. A crash is read with
  `adb -s emulator-5554 logcat -d -b crash`.
- Injected swipes release with zero velocity: use 600–800 ms for page drags, past the middle of the
  screen. A border drag from a side border is a plain `input swipe` starting in the air beside the
  window (no hold needed); a hold is still `input motionevent DOWN x y`, a 500 ms pause, then MOVE
  and UP.
- Export `AD_RUNAS_PRELUDE` in every bash call; a new call loses it and `launcherctl` reports
  "inaccessible". `launcherctl` is also unavailable while no window exists.
- Ctrl+Alt+F over adb needs a prior tap on the terminal for focus.
- Home's corner tab: long press at 1040,175 on the free page; its plus (804,198) adds a page, and a
  long press on an empty cell then offers Remove page.
- The sessions drawer opens from the list key at 990,1700 in the Terminal's key row (the grid key
  at 810,1700 opens a split). In the drawer: the chevron at 102,542 expands a session, Home at
  118,1245, the session's Float row under it.
- The display's controls appear from a long press at 1030,262 on the display window; power at 604,285.
- (Retired 2026-10-26 with Layout mode: the canvas, its tray and its drags.) Dragging a canvas
  block needed `input motionevent DOWN`, a 1.2 s hold, MOVE steps and UP;
  `ad swipe` does not drag it.
- The prefix's gtk3 desktop files ship with `NoDisplay=true`, so they are not Linux apps in the
  drawer or the palette and `launcherctl launch gtk3-demo` answers 404 until that flag is false.
- Display stop: long press 1030,262 on the display window, power at 604,285, confirm Stop at
  841,1420. The display's chip sits at about 298,177 in the window bar.
- In the Home widget edit frame the X at 77,212 removes the widget; it does not exit edit mode.
- `ad home` while a window is showing stays on that window on the emulator's first press; press
  twice to reach Home page 1. Display Stop lands on the terminal window, not Home.
- A release build for the emulator: `scripts/dev-install.sh` keeps arm64 libs only and is for pong.
  For the emulator zipalign the universal release APK and sign it with
  `app/testkey_untrusted.jks` (alias `alias`, the password in dev-install.sh), then
  `adb install -r --no-incremental`; the unsigned APK fails with INSTALL_PARSE_FAILED_NO_CERTIFICATES.
- Popup menus (the dock's long-press menus, the float handle menu) are not in `ad ui`; read the
  screenshot and tap by coordinates. From the Terminal pin's menu, New float here is about 190,1746.
- `ad long` is `input swipe x y x y 800`. Before 31803120e that still press on a dock pin ran
  Unpin (the gesture took the screen corner as its origin); a pin that vanishes on a long press is
  that bug, not the store.
- A blind end-user review: `ad codex "<goal>" -c model_reasoning_effort=medium`, one area per run
  (Home, Terminal, floats, Settings), 6–35 min each; the goal text and answers of the 2026-10-18
  run are in the session scratchpad `codex-review/` and under ~/reports/wall-rework-2026-10-18/blind/.

## Wall rework phase two (feat/wall-rework-phase2, 2026-10-18)

- Home's long-press sheet (a long press on a free cell) has Terminal, Add a widget, Add a page,
  Edit pages, Layout, Wallpaper and Look; Layout opens the Appearance editor (Layout mode itself
  is retired since 2026-10-26).
- The corner long-press toolbar hangs off the page's corner, not the screen's. On a window it is
  the window's (Appearance, minimal, tiling, settings, help); on Home it is Home's (pencil, plus,
  palette, help), whose palette is the button described "Appearance" and opens the Overview. A
  window's corner moves in with the Terminal's Margin. Home's page reaches the screen's edges
  since 9980f4a6d, so its corner squares sit at the screen's corners whatever the Margin.
- A Home float drawn over most of a Home page looks like a window. Which toolbar a corner hold
  brings out (above) tells them apart.
- Widget grid size: enter edit mode (long press a widget), tap the "4 × 5" chip, then the column
  wheel.
- The Margin slider drags relatively: aim from the thumb, read the label after each drag and
  correct.
- The Appearance editor reopens on the page it was last left on.
- Read the log with `adb shell logcat -d` rather than `ad logcat`. `ad -s emu stop PKG`
  force-stops a package.
- After `am force-stop com.termux` on the emulator the app is back within about 3 s, because it
  is the default home. A true cold start needs the stock home set first, or a launch from the
  app's icon.
- A Home page shows a house-icon status pill, the widget grid and the pin dock. A window shows a
  terminal-icon pill and the extra keys.
- The corner toolbar comes out on a long press at (40,262). Its palette button is at (84,284).
- The Home editor's Margin slider spans about x 600–1010 at y 1916, and it drags relatively.
- In widget edit mode the "5 × 5" chip is at (706,178), keep at (828,178) and discard at
  (927,178).
- In the editor, Back steps through the pages and Done closes it. A Layout page left over Home
  and brought back from a window opens on the window's own place (590ff4c8b).
- Long-press at about (540,1000) on empty Home opens the launcher's sheet; Layout at about
  (240,1925) opens the Appearance editor on its Layout page. The editor's Undo button is
  `appearance_page_undo` at about (855,220), shown only after a change; the Unsaved-changes
  dialog is not in `ui`, its Discard is at about (642,1418).
- The Margin slider gives roughly 8 px per dp from the thumb. For an exact value drag fully left
  to 0 (swipe 700→560 at y 1916), then swipe 633→678 for 8. Read the label with
  `zoom 400,1800,1080,1900`.
- `ad -s emu adb shell cmd package set-home-activity com.termux/.app.TermuxActivity` sets the
  launcher as home before a check.
- Look editor sliders at 1080 px wide, column x: Glass 90, Opacity 260–282, Tint 432–453, Shade 603,
  Vibrancy 774, Depth 946. Show them with `ad tap Custom` (the label text; a tap on the pill misses).
  Opacity at x 262: `2290 → 2262` is about 9%, `→ 2180` about 36%, `→ 1850` 100%. The value is not in
  the `ad ui` tree: read the "Opacity · N%" label off a screenshot.
- `am start` of SettingsActivity brings the existing task forward, maybe on a sub-page: tap Navigate up
  first. Set night mode before entering the editor.
- Keyboard crop in the editor preview: `ad zoom 231,1000,849,1590`.
- `ad logcat -d` follows and hangs; use `timeout 20 adb -s emulator-5554 logcat -d`.
- A theme (`cmd uimode night yes`) or font-scale change recreates the activity and closes the
  Appearance editor: live edits stay applied, no Keep/Discard. Same on pre; reopen and check there.
- Swipes near the dock toggle the Ctrl/Alt/Fn latches and the F-key layer; a force-stop clears them.

## The display keyboard on the emulator (ported from pre, 2026-10-22)

Notes from pre's display-keyboard and graphics-benchmark checks, kept where they hold on v2.
Pre's coordinates and its route to the display (Settings → Display, the dock's monitor glyph) are
left out: on v2 the display window opens from the drawer's Display entry under Linux Apps, or from
a Linux app.

- First run needs `xkeyboard-config`: the display window offers an "Install xkeyboard-config"
  button (`x11_pane_install`), which opens a terminal window that closes itself after about 90 s.
  "No display is running" → `ad tap "Start display"`, about 15 s until `x11_display_view` appears.
- No X client is installed on the emulator (no xterm, xeyes, xclock); the bare display surface is
  enough for input checks. The emulator has no proot-distro either, so container checks need a
  device that has one.
- The drawer is open while `ad find app_drawer_host` shows that node. If Back leaves it open,
  `ad home` then `ad shell am start -n com.termux/.app.TermuxActivity` closes it.
- `ad install <apk> --fresh` (the flag after the path; before it, ad reads it as the file). First
  run logs under `Termux.TermuxInstaller`; extraction takes about 8 s on the emulator.
- `launcherctl keyboard show` pins the keyboard: X11TextFocus then logs "ignored: pinned". Run
  `launcherctl keyboard hide` before testing focus-driven show/hide.
- Mousepad from the drawer focuses on a tap into its text area. Drawer apps get the fcitx5
  environment from the launcher; one started by hand needs `GTK_IM_MODULE=fcitx
  XMODIFIERS=@im=fcitx DBUS_SESSION_BUS_ADDRESS=unix:path=$PREFIX/tmp/termux-x11-im-bus-0`.
- Rotate: `settings put system accelerometer_rotation 0` + `user_rotation 1`; restore 1 / 0.
  Keyboard off is the palette's "Keyboard on/off" entry, not the dock key (which only hides/shows).
- Stop the display with `kill <termux-x11 pid>` under runas; never `pkill -f termux-x11` inside a
  runas string, it kills your own shell. `ps -o` fails in the prefix: read `/proc/*/cmdline`.
- Long terminal commands: drive a pane under runas instead of `ad type`:
  `id=$(launcherctl pane open --print-id --no-focus)`, `launcherctl pane write $id --enter "CMD"`,
  poll `launcherctl pane read $id`, Ctrl-C with `launcherctl pane write $id "$(printf '\003')"`.
  `pane wait` caps at 300000 ms. Each `ad runas` call is a new shell: keep a pane id in a file.
- Clipboard: `ad shell cmd clipboard` has no get-primary-clip; read it with
  `launcherctl clipboard paste` under runas.
- Graphics acceleration is the last row of Settings → Linux apps → Set up Linux apps;
  swipe up. Its page's Run benchmark opens a terminal session and closes Settings; the toast
  shows on the launcher after: `ad frames 6 <dir> -- tap "Run benchmark"` and read the last frames.
- The launcher rewrites `termux-x11*` scripts in the prefix only when `X11CliInstaller.VERSION`
  changes (18 on v2 since the graphics page). After installing a build that changed one, check
  `$PREFIX/bin/termux-x11-gpu-setup` and `$PREFIX/bin/termux-x11-im` are the new ones before
  testing them.

## Routes learned in the 2026-10-24 sweep (v2-redesign, 1080×2400 at 420 dpi)

- **Settings root** is Home / Dock / Terminal / Look / Keyboard / Notifications /
  On-device AI / General. It reopens on its last sub-page; after a force-stop it opens on the root.
  The search icon is at about 964,240 and `settings_search_input` exists only after tapping it.
  "Navigate up" from a top-level page leaves Settings for the home app. Start in: Settings › Home,
  last row (pref `app_launcher_start_in=home|workspace`). Swipe up / Swipe down: Home › Gestures.
  Page transition: General › Motion (search "transition"); Battery & performance, Living glass and
  Glass refraction: General (the glass rows are disabled until a launcher wallpaper is set).
- **Layout editor** (retired 2026-10-26; what follows is history): from Home, long-press a free
  cell (540,1000) → Layout (245,1927). Today the cards hold Position and sizes; open one with
  `am start -n com.termux/.app.TermuxActivity --ez com.termux.app.extra.DOCK_TUNING true --es com.termux.app.extra.DOCK_TUNING_SECTION home|dock|status|keyboard|terminal|workspace`. Tap the preview dock (540,1485, about 4 s after opening) for the chips: #1 Tray
  138, #2 Beads 332, #3 Strip 525, Search 746, Drawer 940 at y about 2022–2040. Docked/Floating
  icons about 375/498,1728; the place icon 645,1728 switches Home ↔ window; the tray eye 970,1726
  lists hidden items (Keyboard chip 190,2020 is tap-to-restore); Done 993,221; Undo 858,219 (reverts
  to the editor-entry state). Prefs: `layout.dock_design=glass_tray|lens_beads|wall_strip`,
  `layout.portrait.az_row=false` hides the A–Z row (edit before a force-stop). At 360 dp
  (density 480, font 1.3) the preview dock sits near 540,1330.
- **Home sheet** (long-press a free cell) is a dialog: tap coordinates. Page with content: Terminal
  264,1486, Add a widget 800,1486, Add an app 290,1632, Add a page 790,1632, Edit pages 780,1780,
  Layout 245,1927, Look 725,2128, Launcher settings about 220,2276. With a Remove page cell (empty
  second page) or when the launcher is not home ("Set as default home app" row) every row shifts
  up about 148 px: screenshot before tapping. On a full page the sheet opens only from the gap
  above the page dots (about 540,2030); elsewhere a hold enters edit mode. A tap on the dock's
  Terminal entry opens a Home float; long-press → New window opens a window. Float title bar:
  minimise 725,456, maximise 830,456, close 935,456. Empty Home pages are dropped at restart.
- **Widgets**: the picker has no tap-to-place; hold the row (`input motionevent DOWN x y`, 1.5 s),
  MOVE to a free cell, UP; type in its search field (540,556) to find a row. Edit mode: Edit
  widgets in the sheet, gear 144,280 on the selected widget, check 828,262. Widget numerals:
  Settings › Home › Home widgets chip. Notification access for the Notifications/Media widgets:
  `cmd notification allow_listener com.termux/com.termux.launcherctl.LauncherCtlNotificationListener`.
  Calendar rows: `content insert --uri content://com.android.calendar/events --bind calendar_id:i:1 …`.
  Tasks file syntax `- [ ] text @today|@16:00|@Wed` in `~/notes/tasks.md`; Notes reads
  `~/notes/scratch.md`. Battery saver: `dumpsys battery unplug; dumpsys battery set status 3;
  cmd power set-mode 1` (reset with `cmd power set-mode 0; dumpsys battery reset`).
- **Folders and icons**: Add an app from the Home sheet places the icon in the next free cell;
  drop an icon on another in edit mode (DOWN, 1.0 s hold, MOVE steps, UP) to make a folder. Folder
  prefs `app_launcher_home_folder_density|capacity`, `app_launcher_home_icon_scale`,
  `app_launcher_home_label_size|two_lines|shadow`; folder contents are JSON in the `state` string
  of `launcher_widget_repository.xml` (seed after a force-stop; overlapping cells make the app
  fall back to an old wall, so check the version after seeding).
- **Palette**: on Home, swipe up on the free area (`swipe 540 1700 540 900 700`); from a window,
  keyboard up, `input swipe 540 2250 540 1950 400`. `ad type` reaches the query only when the
  palette was opened from the dock's Search field (tap 540,2190) or after `ad type` with no dock
  Search field on Home for app names; otherwise tap the in-app keys (letters at y 1826/1968,
  `>` is an up-right flick on v). Back may not close it; a tap outside does.
- **Sessions drawer** on Home: the number box at about 80,176; Saved sessions tab by text, then the
  row, then Add to current / Replace. Saved files: `~/.termux/workspaces/<name>.json` (the `name`
  field must equal the file name). Close a window by chip: tap the selected chip, then × at 250,177
  (Display chip × 607,177). Ctrl+Alt+, consume is `input keycombination 113 57 55`, Ctrl+Alt+.
  expel `113 57 56`, scratchpad Ctrl+Alt+` `113 57 68`. Closing the last window respawns a shell.
- **Display**: the palette's Display entry opens a Display window at once; `launcherctl launch
  mousepad|chromium|xeyes` starts the display and the app (about 20 s; xeyes needs `pkg install
  x11-repo xeyes` and a hand-written `$PREFIX/share/applications/xeyes.desktop`). `ad type` never
  reaches X apps; launcher-keyboard taps do. Window-to-window swipes rarely leave the display
  window: tap the home chip (170,177). Keyboard over display: Settings › Terminal › Linux apps ›
  Input.
- **Crossing the wall**: Home → window `adb shell input swipe 900 1000 100 1000 800` (or
  `950 1200 120 1200 700`); window → Home with the keyboard up: the house key in the extra-keys
  row (about 460,1620). A held mid-slide frame: `motionevent DOWN 150 1000`, MOVE 250/350/450/540,
  shot, UP; a rightward held drag on terminal text starts selection, not a slide. Gesture nav's
  back edge eats touches at x < 30: enable the three-button overlay
  (`cmd overlay enable com.android.internal.systemui.navbar.threebutton`, disable afterwards).
- **Pins and popups**: pin editor from `motionevent DOWN 700 2165`, 1.5 s, UP (checkboxes at x 932,
  taps 1.7 s apart); popup menus need the same held DOWN/UP (`ad long` closes them). Icon packs
  show on Home only with "Pinned app icons only" off. Glass looks need a launcher-set wallpaper
  (push a PNG, `launcherctl wallpaper set`, relaunch); a wallpaper cannot be unset.
- **Two-pane Settings**: `wm size 1600x2560` + `wm density 320`, force-stop after. Tour replay:
  About & help › Replay tour; tour log `logcat -d -s TermuxTour`. `ad shot` can return a stale
  frame (`adb exec-out screencap -p` was reliable); `ad ui` can be empty right after a launch; the
  first characters typed into a pane are often lost; `ad logcat -h` hangs. Force-stop does not
  always relaunch the launcher on a pool slot: `am start -n com.termux/.app.TermuxActivity`.

## App menu and the wall, over adb (2026-10-23)

- The App menu from a dock icon opens on release: `ad adb shell input swipe X Y X Y 4000`, then a
  screenshot about 3 s later. A `motionevent DOWN` hold alone launches the app. Dismiss it with
  Back, never a tap: the tap lands on whatever is behind the card.
- A wall drag takes only from the gap just under the pane (about y=1232 in a window at
  1080x2400); mid-screen drags on the terminal do nothing.
- (History: the retired Layout editor opened with a `LAYOUT_EDITOR` intent, now deleted.) The
  Dock design chips sit at about (139,2022) Tray and
  (332,2022) Beads.

## Notes from the v1.2.0 release smoke (2026-10-21, emulator)

- Pong is often asleep (`dumpsys power | grep mWakefulness` not Awake, keyguard up). Check that before taking a lease; a run that finds it asleep reports so at once instead of waking it.
- Appearance editor: the page icons shift per page (the Look icon sits near x 390 on the Wallpaper page and near x 612 on Layout). On the Look page, tapping the terminal pane in the preview shows Cursor trail and Terminal effect; tapping the keyboard shows Keys, Radius and Spacing; tapping the dock shows Glass, Opacity, Tint, Icon size and App icons. "All surfaces" is a label, not a control.
- Backup & restore is the last row of Settings, below App behavior. Export settings goes through the system Save picker with a default name (`termux-launcher-settings-<date>.zip`); Save sits near 927,2273 on the emulator.
- Typing `\e` into the terminal with `ad type`: pass the backslash unescaped, single-quoted in the shell; a pre-escaped form mangles the printf.
- `ad long` on a dock icon launched the app instead of opening the Unpin popup (see device-checks.md, 2026-10-21).


## Notes from the graphics benchmark check (2026-10-21, emulator)

- Long terminal commands: drive a pane under runas instead of `ad type` (typing after a tap near the
  dock can switch to the Widgets page): `id=$(launcherctl pane open --print-id --no-focus)`,
  `launcherctl pane write $id --enter "CMD"`, poll `launcherctl pane read $id`, Ctrl-C with
  `launcherctl pane write $id "$(printf '\003')"`. `pane wait` caps at 300000 ms.
- Clipboard: `ad shell cmd clipboard` has no get-primary-clip; read it with `launcherctl clipboard paste` under runas.
- Benchmark graphics is the last row of Settings → Display → Linux apps → Set up Linux apps; swipe up.
- The launcher rewrites `termux-x11*` scripts in the prefix only when `X11CliInstaller.VERSION`
  changes. After installing a build that changed one, check `$PREFIX/bin/termux-x11-gpu-setup`
  is the new one before testing it.
- The emulator has no proot-distro, so container checks need a device that has one.
- The X11 installer's marker is `$PREFIX/libexec/termux-launcher/x11/.installed` ("… v14").
- Each `ad runas` call is a new shell: keep a pane id in a file (`$HOME/pid`) between calls.
- The Benchmark graphics toast shows on the launcher after Settings closes: `ad frames 6 <dir> --
  tap "Benchmark graphics"` and read the last frames.

## Surface Pro 7 (`ad -s surface`, 2026-11-05)

- Bliss OS 18.8 (Android 15, x86_64, Mesa on Intel GL), 2736×1824 landscape at 320 dpi, 8 CPU
  threads. `su` works from `ad shell` (root): prefs
  (`su -c cat /data/data/com.termux/shared_prefs/com.termux_preferences.xml`), a Java thread dump
  (`su -c 'kill -3 <pid>'`, then `/data/anr/trace_00`) and `simpleperf record -p <pid> --duration N`
  all work on the release build, which is not debuggable (no `run-as`, no `ad runas`).
- The dock glyphs are page tabs, laid out per page: on the Terminal the house at 870,1710 goes to
  Home; on Home the terminal glyph at 500,1700 goes back to the Terminal (1203,1710 is empty there). A border drag along the pane's bottom edge (y≈1685) did not cross, and a horizontal
  `input swipe` on Home's free area at y=1500 pulled the notification shade instead.
- `ad -s surface frames` and `record` refuse with "no lease on 100.68.34.42_5555" while the lease
  on `surface` is held: run `screenrecord` through `ad shell` and `adb pull` the file instead.
- The developer's own terminal (claude under herdr) is usually in front: never type into it, and
  leave the Terminal page in front when done.
- RenderScript has no GPU driver here: `ScriptIntrinsicBlur` runs in `libRSCpuRef.so` on an
  8-thread pool whose threads inherit the submitter's name (`wallpaper-blur`), so nine
  `wallpaper-blur` threads are one worker plus the pool, not nine executors.

## Routes learned in the 2026-11-10 refactor checks (emulator, 1080×2400 at 420 dpi)

- **Page swipes need one shell call.** `input swipe` does not page the wall, and a
  `motionevent` sequence split over several `ad` calls is slow enough to become a long-press
  that selects terminal text (a tap on empty terminal space clears it; Esc does not). Whole
  gesture in one call: `ad adb shell 'input motionevent DOWN 900 1500; for x in 800 700 600 500
  400 300 200 150; do input motionevent MOVE $x 1500; done; input motionevent UP 150 1500'`
  (towards the Terminal); reverse the x values to go back. With an Assistant page between Home
  and the Terminal it takes two.
- **Edit pages**: "Edit pages" in the home actions sheet (long-press empty space on a Home page,
  e.g. 540,1200; `ad find "Edit pages"`). The long-press only works on a Home page. A card's
  menu (Set as home, Rename, Remove) opens from a 1.2 s body long-press. Add page, Add display
  and Add assistant are not in `ad ui`: tap them by coordinates (y about 2257). A Home card or
  the Terminal card reorders by a body drag (DOWN, `sleep 0.9`, MOVEs, hold, UP in one call);
  Display and Assistant cards stay where they stand. The Terminal page is one card ("Terminal",
  or "Terminal, N windows"), whose node also carries "Move Terminal page left/right". Closing
  Edit pages lands on the page that was in front.
- **Dock designs**: values `glass_tray` (Tray), `lens_beads` (Beads), `wall_strip` (Strip),
  `peek_glass` (Peek). Home's design is `layout.home.dock_design` and also `dock_design` inside
  the `"home"` JSON in `shared_prefs/layouts.xml`, which wins: set both, then force-stop. In
  that JSON one run needed plain `&quot;` between key and value and a later one `\&quot;` in the
  replacement (an unescaped `&` is sed's "the match"): check the file after the edit, because a
  corrupt prefs file is reset silently, pins and all, and brings back the "Use as your home
  screen?" sheet (Skip at about 613,2254; Back does not dismiss it). Edit after `ad stop
  com.termux`, writing to a temp file and `cat`-ing it back. The Terminal's is
  `layout.dock_design`. `app_launcher_dock_style` is `docked` or `floating`, absent by default.
  The home app is set with `adb shell cmd package set-home-activity <component>`. Beads are faint at rest: judge them from a zoomed crop. With the
  keyboard up on Home under Beads the icons stand on bare wallpaper, no bead and no slab (the
  same before and after the 11-10 dock moves).
- **Pins**: a fresh emulator has only Terminal pinned and the `700 2165` hold recipe above does
  nothing there. Seed `app_launcher_pinned_items_v2` with activities from
  `cmd package query-activities --brief` (escape `&` in the sed replacement), then force-stop.
  A hold on a pinned icon opens Change icon / Uninstall / Edit dock; a hold on bare dock opens
  Apps row Edit / Hide, and Edit opens the Appearance editor's Dock card.
- **Keyboard on Home**: the palette swipe (`ad swipe 540 1700 540 900 700`); a tap on free space
  closes it. `ad ui` ids: `apps_bar_row_host`, `apps_bar_plank_layer`, `accessory_row_stack`
  (dock rows and the A–Z row, which has no id of its own), `inapp_keyboard_container`.
- **Sheets in the way**: the Setup cards sheet opens at launch only for a card never shown before (Back dismisses
  it); once shown, a card does not reopen it, so a repeat check needs Settings > General > Setup. `set-home-activity com.termux/.app.TermuxActivity` makes it home for a check; set the
  stock launcher back afterwards. After a lease wait the emulator may be stopped: `ad -s emu emu
  start` under the lease.
- **Setup wizard and its AI card**: rerun the wizard with `am start -n com.termux/.app.TermuxActivity
  --ez com.termux.app.extra.RERUN_SETUP true` (Skip on step 01 ends the whole wizard; On-device AI
  is step 05/07). Once the wizard is finished, the AI card ("Models for this phone") opens directly
  with `am start -n com.termux/.app.TermuxActivity --ez com.termux.app.extra.SHOW_SETUP_CARDS true
  --es com.termux.app.extra.SETUP_CARD_ID ai`. A cold start shows ~3 s of splash first: poll `ui`
  for `desc="Voice typing"` before tapping. The AI GPU probe's cache is `files/tai/gpu-probe.json`
  (written by `:tai_runtime`); delete it with `run-as` to make the card or the Model Centre probe again.

## Trmx on the emulator (2026-12-02, tl16b, 1080×2400 at 420 dpi)

- Trmx is the only desktop; no preference turns it on. Look keys in `com.termux_preferences.xml`:
  `terl.look.id` (Clear `minimal`, Frosted `frost`, Tinted `stock`, Solid `solid`, Liquid `liquid`),
  `terl.look.tint`, `terl.look.corners`.
- A fresh install shows "How will you use it?" (Skip 613,2254), then "Appearance was reset"
  (Dismiss ≈465,2295), then a tip (its ✕ at x≈843); wait 2 s between them.
- Edit mode: Ctrl+Alt+, (`input keycombination 113 57 55`), or Search → type "edit" → "Edit mode".
  Chips Global / Wallpaper / Home / Dock / Workspace / Keyboard; Done ≈973,2246. Global's Corners
  slider at y=956, x 316–890 (`swipe 620 956 250 956 700` min, `600 956 950 956 700` max); scroll
  Global (`swipe 540 1300 540 500 400`) for the Tint chips at y≈1448 (Auto x≈606). The Global card
  switches the stage to Home, so judge a window's look after Done.
- Edit mode's screen (feat/edit-miniature, tl16 1080×2400, from the round-2/3 emulator notes): the
  bar at the top (Back, Add, the path, Undo, Revert, Done); the miniature under it; the preview
  buttons in a column at its right, x≈908, y≈380 Home / 506 Workspace / 633 Keyboard (only on a
  Workspace) / 760 Command palette; the strip's chips (Global … Keyboard) at y≈1600 at rest, 1316
  raised; the sheet's handle at y≈1705 at rest, 1421 raised (tap or drag it). A tap on the miniature
  selects the surface under it; Dock rows and items are not targets there.
- The Dock's Layout tab (the Dock as a board): Dock chip › Layout, Settings › Dock layout, or a tap
  on a Dock item. tl16 1080×2400 (office, 12-11): long-press Home ≈540,1200 › Edit; strip chip
  `edit_strip_dock`; Layout tab ≈768,1926 (tap twice if the first lands mid-switch). The board
  stands at y≈460–835 under a Home | Terminal | Display switch; the sheet shows Appearance | Layout and
  the table (tiles), or the selected item's strip (name, "65% × 1", form
  chevron) and form. The Dock's grip is the short bar on the board's top edge (≈540,488): drag it
  up for rows, down to take empty ones away; a tap does nothing. The selected item's corner
  bracket resizes it (`ad swipe 876 706 640 706 900` narrows the shipped Pinned apps). Carry an
  item with `adb shell "input motionevent DOWN x y; sleep 1; input motionevent MOVE ...; input
  motionevent UP ..."` (`ad fingers` did not carry on office). Hold a key then drag: the bar turns
  into the bin; drop there to remove. Back lets go of a selected item, then leaves edit mode.
- A window opens from the Dock's Drawer → Terminal; the Dock's "+" opens a new tiled window, not a
  tab. A window header at rest is one capsule ("Terminal 1 of 1") at about 540,190; a tap opens the
  window card (Tiled / Maximised / Floating / Full screen / Split beside / Split below / …).
- Don't press Back on Home: it leaves to the stock launcher's search.

## Routes learned in the 2026-12-13 pre-release checks (office and local emulators, 1080×2400 at 420 dpi)

- **A fresh install does not take Android's home role**, even after the setup sheet's "Home
  screen": `ad shell cmd package set-home-activity com.termux/.app.TermuxActivity`. The setup
  cards' home card sits below Shizuku, Accessibility and notifications. On a fresh install the
  shell takes about 5 s to draw its prompt.
- **Offline first start:** `ad airplane on` does not cut the network on the Android 16 images; use
  `ad shell cmd connectivity airplane-mode enable`, `svc wifi disable`, `svc data disable`. The
  setup sheet has 7 cards (Continue ≈888,2253); Finish asks for storage, then the "Setup cards"
  sheet's "Open launcher" closes it.
- **Live glass on office:** set `low_memory_preset` and `lazy_mode` false, `fancier_glass` and
  `live_blur` true in the prefs (run-as + sed, before the force-stop), and set a wallpaper through
  the launcher: `launcherctl wallpaper set $HOME/x.png --home` with an absolute path.
- **Home hold menu** (Edit / Widgets / Wallpaper / Float terminal / Settings): hold empty Home
  ~1500 ms where no widget or icon is (≈700,1700 or 900,600 on an empty page) and screenshot at
  once. Tap its rows by coordinates; a text tap can miss.
- **Edit mode's sheet opens on the last page used:** tap Global (116,1600), then Look (183,1926),
  before the Look chips (y≈2134), or the taps land on Workspace sliders. A filled dot at a
  slider's right end means detached; tap it to follow Global again. A vertical swipe on a slider
  sets it by x, so scroll the sheet at x≈90.
- **The Switcher** is the top bar's left chip (≈110,199): a tap opens Home / Workspaces / New (not
  in `ui`), a hold opens Overview. Window marks are the top bar's chips, left to right as the
  windows stand. Overview also comes from the Dock palette: the search glyph, type `overview`.
- **The AI page is off on a fresh install:** palette › type `assistant` › Go to Assistant › Turn on.
  Then the sparkle chip is ≈335,199 and the Chats button ≈105,356.
- **The Trmx key** is a flick up-right on Ctrl (`motionevent DOWN 80 2270`, MOVE to 150,2205, hold
  2.5 s for the hint strip); `ad swipe 80 2270 150 2205 150` then a tap on `j` (752,1968) splits.
- **Pane divider:** `motionevent` DOWN at the handle (≈540,1160), then MOVE steps.
- **`launcherctl window open`** on a Workspace tiles into the current window as a split; the Dock's
  "+" (≈68,2173) makes a new window and inherits the focused pane's folder. A Float terminal on
  Home cannot be closed with `launcherctl window close` (not_owned): type `exit` in it.
- **The Dock editor:** a tap on the Dock opens Home › Dock › Layout. Dragging the board's handle
  between the top row and the Dock (≈540,676) up adds a row, down removes an empty one. An item's
  "NN% × N" label shows its steppers. The layout lives in `shared_prefs/dock_layouts.xml` (absent
  means the shipped layouts); pinned apps in `app_launcher_pinned_items_v2` in the main prefs.
- **The A-Z fan:** `motionevent` DOWN on a letter, MOVE slowly, and `zoom` while the finger is
  down; `ad swipe` shows nothing mid-gesture. Starting on the star shows only a back chevron.
- **Terminal engine:** Settings › Workspace › Terminal core (Termux = Standard, libghostty =
  Fast); it applies to new windows with no restart. DA1 on Fast is `?62;4;22;52c`, on Standard
  `?64;1;2;4;6;9;15;18;21;22c`. Reading a terminal reply in a script: `stty -echo -icanon min 0
  time 10; printf QUERY; sleep 1.5; dd bs=512 count=1 | cat -v`. A plain install needs
  `pkg update -y` (≈3 min) before `pkg install` works.
- **Rotation:** `settings put system accelerometer_rotation 0`, `user_rotation 1`; restore
  `accelerometer_rotation 1`.
- `ad launch com.termux` resumes where the launcher was left; `ad home` brings Home.
