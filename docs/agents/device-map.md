# Device map

How a test agent reaches each part of the launcher over adb. Commands use the `ad` tool of the
android-control skill; plain `adb -s <serial>` works the same. Coordinates are for the emulator
(tl16, 1080x2400 at 420 dpi) unless noted and drift between builds: prefer `ad find <text>` or an id,
and screenshot before tapping a coordinate. Fix what turns out wrong.

Sections: The app · Running commands inside the app · Places · The app drawer's search (pong) · Device quirks. Jump to the one you need.

## The app

- Package `com.termux` on the Termux edition (`com.termux.launcher.nix`, `io.vaj.tl` on the others).
  Main activity `.app.TermuxActivity`, also the HOME activity.
- Emulator build: `gradle-slot :app:assembleDebug`, install
  `app/build/outputs/apk/debug/termux-app_apt-android-7-debug_x86_64.apk` (`ad install` keeps data;
  `ad install <apk> --fresh`, flag after the path, for a first run). One debug build installs over
  another. `scripts/app-driver.sh` (its header lists the commands) installs, gets past the first run and
  opens the main screens; use it before driving those by hand. Pong build tiers are in [building.md](building.md).
- The launcher becomes home after an install, but a fresh install may not take the role:
  `ad shell cmd package set-home-activity com.termux/.app.TermuxActivity`. Before handing the emulator
  over: `... set-home-activity com.google.android.apps.nexuslauncher/.NexusLauncherActivity`.
- `am force-stop com.termux` on the emulator is back within about 3 s (it is the default home); a cold
  start needs the stock home set first. Edit prefs **before** a force-stop (AGENTS.md).
- Leases: `ad lease status` shows only time left; the true age is the `since=` epoch in
  `~/.local/state/ad/leases/<slot>`. Never take a lease over; ask the holding session.
- Owed checks: `project-docs/device-checks.md` (agent-drivable) and `project-docs/developer-checks.md`
  (the developer's hand; never worked by an agent).
- A fresh install opens the first-launch flow at once, before the terminal is downloaded: Welcome
  (the films), Use as, Terminal text, AI, Review (Appearance, Dock, Linux apps and Home extras open over
  it). The bottom button goes on. Practice then starts by itself on the launcher, with windows of its
  own (`setup/practice/`); **End practice** on its card ends it.
  A pill at the top shows the state of the terminal. The Dock is in the `ui` tree underneath, so
  `control_bar` does not mean the flow is over; tips follow it one after another. `app-driver.sh
  ready` clears all of it. The whole
  flow opens again from Settings > System > Run setup again, or
  `am start -n com.termux/.app.TermuxActivity --ez com.termux.app.extra.RERUN_SETUP true`; Back on
  its first step then leaves it. The setup cards sheet reopens only for a never-shown card; one card
  with `--ez com.termux.app.extra.SHOW_SETUP_CARDS true --es com.termux.app.extra.SETUP_CARD_ID ai`.
  A cold start shows about 3 s of splash: poll `ui` before tapping.

## Running commands inside the app

Debug builds allow `run-as`. With this prelude `ad runas` runs anything in the terminal's own
environment and prints the output, with no typing into the terminal:

```bash
export AD_RUNAS_PRELUDE='P=/data/data/com.termux/files; export HOME=$P/home PREFIX=$P/usr TMPDIR=$P/usr/tmp PATH=$P/usr/bin:/system/bin LD_PRELOAD=$P/usr/lib/libtermux-exec-ld-preload.so TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=disable; cd $HOME'
ad -s emu runas com.termux 'launcherctl pane list'
```

Export the prelude in every bash call (a new call loses it and `launcherctl` reports "inaccessible",
as it does while no window exists).

- `launcherctl` (`--help`, `docs/en/LauncherCtl.md`) drives the live UI: `pane open|resize|close`,
  `window open|focus|close`, `keyboard show|hide`, `wallpaper set FILE`, `launch <app>`, `notify`,
  `toast`, `clipboard copy|paste`, `motion-log dump`. `keyboard hide` can answer "inaccessible" right
  after an editor closes; retry. `keyboard show` pins the keyboard.
- To run a command in the UI, open your own pane: `id=$(launcherctl pane open --print-id --no-focus)`,
  `launcherctl pane write "$id" --enter 'cmd'`, `launcherctl pane read "$id" --lines 20`, Ctrl-C with
  `launcherctl pane write "$id" "$(printf '\003')"`. `pane write`/`read` refuse panes you did not
  open (`not_owned`); `pane wait` caps at 300000 ms. Each `ad runas` is a new shell: keep the id in a
  file. Windows opened this way cannot be closed from another `ad runas` call and pile up until the
  app is cleared; a Float terminal on Home is closed by typing `exit` in it.
- Typing into the user's own pane: `ad type` one word at a time with `ad key SPACE`; the first
  characters are often lost. `adb input text` does not reach the palette field or X apps.
- Clipboard: `ad shell cmd clipboard` cannot read it; use `launcherctl clipboard paste` under runas.
- Wallpaper: push a PNG to `/data/local/tmp`, `chmod 644`, then
  `ad runas com.termux 'cp /data/local/tmp/x.png $HOME/x.png; launcherctl wallpaper set $HOME/x.png'`
  (an `/sdcard` path is refused; add `--home` for the home screen). There is no unset. Glass depth and
  Living-glass rows are disabled until a launcher wallpaper is set. A picture one screen wide cannot
  pan: a parallax check needs a wider one (2160 px).
- Prefs: `shared_prefs/com.termux_preferences.xml` (also `layouts.xml`, `dock_layouts.xml`,
  `launcher_widget_repository.xml`). A prefs file the app reads half-written is reset silently, pins
  and all, and its neighbours are rewritten with it. As the home screen the app comes back the moment
  it is stopped, so never write a prefs file after `ad stop`. Edit while the app runs, through `ad runas`:
  1. Copy every `shared_prefs/*.xml` aside first (one file is not enough to undo a reset).
  2. Write the edited file to a temp file inside `shared_prefs/`, check it, then `mv` it over the real
     one. A rename is atomic: no reader ever sees half a file.
  3. `ad stop com.termux` at once, before the app saves its own copy over yours; it comes back
     reading the new file. Check the result.

  An `&` in a sed replacement is "the match": escape it.
- Linux apps: `launcherctl linux-apps` lists ids and names, `launcherctl linux-app open <id>` opens one
  as a drawer tap would. Do not search for them in the drawer (see its search below).

## Places

| Place | How to get there | Notes |
|---|---|---|
| Settings | `ad shell am start -n com.termux/.app.activities.SettingsActivity` | Root: Edit, Home, Gestures, Workspace, AI features, Keyboard & input, System. Reopens on its last page: Back to the root before searching; the search icon (about 964,240) must be tapped before `settings_search_input` exists. Navigate up from a top-level page leaves Settings. Dialogs (Use as, Animation speed, Terminal effect) are not in `ad ui`. `am start` brings an existing task forward, maybe on a sub-page |
| Edit mode (Appearance) | `app-driver.sh edit workspace Shape` (card, then page; both optional). By hand: Ctrl+Alt+, (`input keycombination 113 57 55`, tap the terminal first), or palette > type `edit` > Edit mode, or long-press Home ~540,1200 > Edit. A named card: `am start -n com.termux/.app.TermuxActivity --ez com.termux.app.extra.DOCK_TUNING true --es com.termux.app.extra.DOCK_TUNING_SECTION home\|dock\|status\|keyboard\|terminal\|workspace` | Bar on top (Back, Add, path, Undo, Revert, Done), miniature under it, sheet below with chips Global / Wallpaper / Home / Dock / Workspace / Keyboard (`edit_strip_dock`). The sheet opens on the last page used: tap the chip, then the page, before the controls. A filled dot at a slider's right end means detached; tap to follow Global again. Sliders are vertical and fill from the bottom; a drag must start inside the slider; a vertical swipe sets by x, so scroll the sheet at x about 90. Values are not in `ui`: read the label from a screenshot or `zoom`. Corners slider y about 956 on Global. Theme or font-scale change closes the editor with edits kept. Edit mode drops the in-app keyboard: `launcherctl keyboard show` after |
| First run offline | Cut the network before the first launch (airplane mode alone does not: see Device quirks), then the "Terminal not ready" pill opens the message with Try again | A first run downloads the bootstrap; nothing opens by itself |
| Trmx edition | The same activities under `io.trmx.tl`, by their full `com.termux` class names (`/.app.X` finds nothing): `ad shell am start -n io.trmx.tl/com.termux.app.TermuxActivity`. Styling has no icon: from its terminal, `am start -n io.trmx.tl.styling/com.termux.styling.TermuxStyleActivity` | The first run rewrites the bootstrap on the phone (about 15 s on a Snapdragon 855). Open Termux:Boot once; it then runs `~/.termux/boot` a minute or so after a restart |
| Edit Dock | Edit mode > Dock chip > Edit Dock row, Settings > Keyboard & input > Dock layout, or tap a Dock item | The Dock at the bottom of the page, the list above it, Home / Terminal / Display in the bar. A drag carries at once (`ad swipe X1 Y1 X2 Y2 900`): over the Dock makes a row, onto the sheet removes. A tap picks (card in the sheet), the same tap again lets go; a tap on the + under the top bar makes an empty row there, any other + needs something picked first; drag the bars at a picked item's sides or top edge to size it. A tile needs a hold first (one `motionevent` call: DOWN, `sleep 1`, MOVE, UP). Layout lives in `dock_layouts.xml` (absent = shipped) |
| Dock style, pins and the Pinned apps switches | There is one Pinned apps design (Glass tray); the layout store ignores any stored `dock_design`. `app_launcher_dock_style` is `docked` or `floating`, absent by default. Reflection and Background are lines `bar.<home\|terminal\|linux_apps>.reflection = off` and `.outline = off` in a Dock layout's text (absent = on). Pins: `app_launcher_pinned_items_v2` | A fresh emulator has only Terminal pinned: seed activities from `cmd package query-activities --brief`. Reflections are faint at rest: judge from a `zoom` crop |
| Home | `ad home`, or `ad launch com.termux` (resumes where left). `ad home` over a window may need two presses | 4x5 grid at 420 dpi, first cell about 143,383. Do not press Back on Home: it leaves to the stock launcher's search |
| Home's hold menu | Touch and hold an empty area of Home ~1.4 s (`ad swipe 540 1200 540 1200 1400`; where no widget or icon is) | Edit, Widgets (the Add widget sheet), Wallpaper, Float terminal, Settings; `ad tap` finds each by its text. On a full page it opens only from the gap above the page dots (about 540,2030), elsewhere a hold enters edit mode |
| Overview | `ad tap` on the top bar's left chip in a Workspace (about 56,167 on a fresh emulator), or a 900 ms hold on an empty area of the Dock (about 1019,2165) | Home's pages ("Page 1 in Home") with a "+" ("Add a page") after the last, then a row per Workspace ("Go to Workspace 1"), all in `ui`. Hold for the menu (Set as home, Rename, Remove; Rename, Close), hold and move on to carry it to another place: one `motionevent` call, with 4 s of hold where the emulator draws glass slowly. The chips beside the left one are the windows, in order |
| Page swipes | The Terminal page exists only while a terminal window is open (a cleared app set up as "Home screen" has none: open one with `launcherctl window open -- bash` or the Dock's "+" first). Home to a Workspace: up on the Dock (`input swipe 160 2060 160 1680 300`), and back: down on it (`input swipe 160 1600 160 2000 300` with the keyboard up, 1080x2400). Between pages side by side: one shell call, `ad adb shell 'input motionevent DOWN 900 1500; for x in 800 700 600 500 400 300 200 150; do input motionevent MOVE $x 1500; done; input motionevent UP 150 1500'`; reverse the x values to go back. An Assistant page between needs two | Split over several `ad` calls it becomes a long-press that selects text (tap empty terminal space to clear). Starts at x <= 100 or >= 1000 do not take. Window to Home with the keyboard up: the house key in the extra-keys row |
| Command palette | Home: `ad tap Search` (the Dock's glyph). From a window: keyboard up, then `input swipe 540 2250 540 1950 400` on the space bar | Type to filter, `ad key DPAD_UP` selects the line above. `ad type` reaches it only when opened from the Dock's Search field; otherwise tap the in-app keys (rows at y about 1826 / 1968 / 2081; symbols are corner flicks, `>` is an up-right flick on v). A tap outside closes it; Back may not. Entries: App drawer, Display, Overview (type `overview`), Assistant, Edit mode, Keyboard on/off |
| App drawer | `app-driver.sh drawer`. By hand: on Home `ad swipe 540 1700 540 900 700`; in a Workspace up and down belong to the pane, so swipe up from the Dock. Verify with `ad find app_drawer_host`; `ad back` closes it (if it stays open, `ad home` then `am start -n com.termux/.app.TermuxActivity`) | Ids `app_drawer_host`, `app_drawer_glass`. A swipe on the dock's A-Z letters scrubs that letter's apps into the dock and does not open the drawer. "Open keyboard automatically" is `app_launcher_drawer_search_on_open`, default off |
| Dock icons and pins | **Edit Dock**, at the foot of a held button's hint or a held app's menu, opens the Dock editor (an empty spot's hold is Overview); hold a pinned icon for Change icon / Uninstall / Unpin / New float here; hold the keyboard's frame margin, or the margin beside letters standing on a side, for Edit/Hide. Letters go on a side with `launcherctl config set bar.home.row.2.show "'left, every page'"` (or `right`) | Popups and dialogs are not in `ad ui`: screenshot. `ad long` can launch the app or close the popup: use `input motionevent DOWN x y`, hold 1.2-1.5 s, UP in one call (an App menu opens on release: `input swipe X Y X Y 4000`, screenshot 3 s later; dismiss with Back, never a tap). Pin editor rows shift after each removal; space taps about 1.5 s. The Terminal entry's tap opens a Home float, hold > New window opens a window. The Dock's "+" (about 68,2173) makes a new window, inheriting the focused pane's folder |
| Windows and panes | `launcherctl pane open` / `window open -- CMD` (a command is required) on a Workspace tiles a split; the Dock's grid glyph also opens a split. A pane opened with `pane open` can be closed from a script (`pane close`); `action run pane.close_focused` is refused there (`needs_user`). A window header at rest is one capsule ("Terminal 1 of 1", about 540,190); a tap opens its card (Tiled / Maximised / Floating / Full screen / Split beside / Split below) | Pane divider: `motionevent` DOWN at the handle (about 540,1160), MOVE. A float's bottom-right 28 dp is its resize grip: start page swipes clear of it. Float title bar: minimise 725,456, maximise 830,456, close 935,456. Close a window by chip: tap the selected chip, then its x |
| Sessions drawer | The session number box (about 80,176), or the list key at about 990,1700 in the key row | Saved sessions tab by text, then the row, then Add to current / Replace. Saved files `~/.termux/workspaces/<name>.json` (the `name` field must equal the file name). After it closes, tap the terminal before typing |
| Widgets | Home's hold menu > Widgets; edit mode from Edit widgets or a widget hold | The picker has no tap-to-place: hold the row (`motionevent DOWN`, 1.5 s), MOVE to a free cell, UP; its search field is about 540,556. Dismiss by a held drag from the handle (a fast swipe leaves it half open). Overlapping cells make the app refuse the whole wall (tag `LauncherWidgets`), so seed `launcher_widget_repository.xml` after a force-stop and check. Notification access for the Notifications/Media widgets: `cmd notification allow_listener com.termux/com.termux.launcherctl.LauncherCtlNotificationListener`. Tasks widget reads `~/notes/tasks.md` (`- [ ] text @today`), Notes reads `~/notes/scratch.md`. Calendar rows: `content insert --uri content://com.android.calendar/events --bind calendar_id:i:1 ...` |
| Folders | Edit mode on Home, drop an icon on another (DOWN, 1.0 s hold, MOVE, UP) | Prefs `app_launcher_home_folder_density\|capacity`, `app_launcher_home_icon_scale`, `app_launcher_home_label_size\|two_lines\|shadow` |
| Icon packs | Settings > Home > Icon pack, or hold a dock icon > Change dock icon | Tap tiles by label |
| Terminal engine | Settings > Workspace > Terminal core (Termux = Standard, libghostty = Fast); applies to new windows | DA1 on Fast is `?62;4;22;52c`, Standard `?64;1;2;4;6;9;15;18;21;22c`. Read a reply with `stty -echo -icanon min 0 time 10; printf QUERY; sleep 1.5; dd bs=512 count=1 \| cat -v`. A plain install needs `pkg update -y` (about 3 min) first |
| AI models | Settings > AI features > Local model. The Assistant page is one swipe left of Home; off on a fresh install (palette > `assistant` > Go to Assistant > Turn on) | Export/Import use the system folder picker. AI features > Online model is a secure window: its screenshots are black, read it with `ad ui`. `emu` keeps Gemma E2B: an Assistant send fails `autoload_preflight_not_clean` until `tai load --cpu`, and again after `tai unload`. No `tai chat`: curl `/v1/chat/completions` (endpoint and token in `~/.launcherctl/`). The GPU probe cache `files/tai/gpu-probe.json` can be deleted to probe again. The Assistant's agent (ADR 0078) without a real model: `scripts/assistant-fake-model.py 8765 /tmp/requests.jsonl` on this machine, then in `shared_prefs/termux_ai.xml` `tai_remote_base_url` = `http://<this machine's Tailscale address>:8765/v1` (it reaches a remote slot too, with no `adb reverse`), `tai_remote_model` = `fake-agent`, `tai_remote_routing` = `prefer_remote`, `tai_remote_consent_shown` = true, before a force-stop. Its first word picks the script (check, slow, colour, long, spawn, delete, overwrite, script, setting, terminal); every request lands in the jsonl. `overwrite` asks only when `~/agent-notes.txt` is already there and not the chat's own; `long` ends with the chat being summed up. A question's buttons are `Run` / `Don’t run` or `Change` / `Don’t change` (curly apostrophe) and `Allow for this chat`. When it asks: Settings > AI features > Ask before. What an online model is told: Instructions and Moods on the face, under it |
| Backup & restore | Settings > System > Backup & restore | Export uses the system Save picker (Save about 927,2273) |
| Display (X11) | Palette > Display, or `launcherctl launch mousepad\|chromium\|xeyes` (about 20 s; `launcherctl launch Display` answers 500) | First run needs `xkeyboard-config` from x11-repo: the window's `x11_pane_install` button (a terminal that closes itself after about 90 s), or `apt install -y x11-repo && apt update && apt install -y xkeyboard-config`. "No display is running": `ad tap "Start display"`, about 15 s until `x11_display_view`. Controls from a hold on the display window (about 1030,262); Stop is power at 604,285 then confirm. Stop by `kill <termux-x11 pid>`, never `pkill -f` a pattern in your own command line (it kills your shell); `ps -o` fails, read `/proc/*/cmdline`. No X client or proot-distro on the emulator. Drawer apps get fcitx5 from the launcher; one started by hand needs `GTK_IM_MODULE=fcitx XMODIFIERS=@im=fcitx DBUS_SESSION_BUS_ADDRESS=unix:path=$PREFIX/tmp/termux-x11-im-bus-0`. `ad type` never reaches X apps; in-app keyboard taps do. The launcher rewrites the `termux-x11*` scripts once after each install. Graphics benchmark: last row of Settings > Workspace > Set up Linux apps; its toast shows on the launcher after Settings closes, so `ad frames 6 <dir> -- tap "Run benchmark"` |
| Voice pill | Needs a microphone: pong only | With no speech model the dictate action opens Google's dictation dialog |

Motion invariants: with Settings > System > Diagnostics > Motion log on, drive the page changes, then
`project-docs/verification/motion-invariants.sh <serial>` exits 1 and lists any `INVARIANT` line;
`launcherctl motion-log dump` carries the count as `"invariants"`.

## The app drawer's search (pong)

Check runs opened unrelated apps on the developer's phone from here: the results list collapses to
the category grid the moment the search text is empty, and a queued tap lands on whatever icon is
under it.

- Leave the search with Home; change the text by going Home and typing again.
- One tap at a time, re-reading the screen before each tap on a result.
- Tap only a row whose subtitle says "Linux apps": the first row with the same name is usually the
  Android app.
- `ad type` does not reach the field: tap the in-app keyboard (q row y about 1783, a row 1928, z row
  2081 at 1080x2412).

## Device quirks

This list is for Android, the emulator and other apps. A quirk of our own app is a bug: fix it or
file it, and link the issue here.

- Judge how a motion looks on `office` or `omen`, which have a GPU (`app-driver.sh film`; `emu` and
  `emu2` render on the CPU), and frame times only on pong. Injected swipes release with zero velocity
  (use 600-800 ms for page drags; read the end state, not the fling).
  `input swipe` waits for each event, so a busy emulator skips moves: a short corner swipe on the keyboard
  then types the key itself. Make it 230 px or longer.
- `ad ui` does not see dialogs or popups, can be empty right after a launch, and truncates terminal
  text (read it from a `zoom` crop or run the command through `ad runas`). `ad shot` can return a
  stale frame; `adb exec-out screencap -p` is reliable. Dock crop: `ad zoom 0,1455,1080,1650`.
- `ad logcat com.termux` prints the last 300 lines and ends (`--out FILE` for all, `--follow` to stream);
  a crash is `ad crash`. `ad -s emu stop PKG` force-stops a package.
- `app-driver.sh in side dark buttons -- CMD` turns the screen, sets dark and three-button navigation
  (gesture navigation's back edge eats touches at x < 30), then puts each back. By hand, write
  `accelerometer_rotation` before `user_rotation`: written last, a 1 is a 0 again within 0.3 s.
  Two-pane Settings: `wm size 1600x2560` + `wm density 320`.
- Swipes near the dock toggle the Ctrl/Alt/Fn latches and the F-key layer; a force-stop clears them.
- `gradle-slot :app:connectedDebugAndroidTest` installs its own copy and **uninstalls it when the run
  ends**: the launcher's data is gone and the next `ad install` is a first run. Run device checks
  first.
- Chrome first run: "Use without an account" about 540,2005, then More, Got it. Tapping Calendar starts
  a Google sign-in: force-stop `com.google.android.calendar` and `com.google.android.gms`.
- A contact with a photo: grant `com.termux` READ_CONTACTS, `content insert` into
  `content://com.android.contacts/raw_contacts` and `/data`, push a PNG to `/sdcard/Pictures`,
  broadcast MEDIA_SCANNER_SCAN_FILE, then `am start -a android.intent.action.EDIT -d
  content://com.android.contacts/contacts/lookup/<key>/<id>` > Add picture > Gallery > Save.
- Battery saver: `dumpsys battery unplug; dumpsys battery set status 3; cmd power set-mode 1` (reset
  with `cmd power set-mode 0; dumpsys battery reset`).
- Offline first start: `ad airplane on` does not cut the network on the Android 16 images; use
  `cmd connectivity airplane-mode enable`, `svc wifi disable`, `svc data disable`.
- Live glass on the emulator: `launcherctl config set battery.effects full` (or Settings › System ›
  Effects › Full), and set a wallpaper through the launcher.
- Pong is often asleep (`dumpsys power | grep mWakefulness`): check before taking a lease and report
  it rather than waking it. The developer's own terminal is usually in front on a tablet: never type
  into it.
- The F-Droid site can be blocked; `mirror.cyberbits.eu/fdroid/repo/` serves the same APKs.
- `-s emulator-5554` does not resolve until the emulator is up: `ad -s emu emu start`. Renderer: `-gpu auto` crashes qemu in libEGL; the drop-in
  `~/.config/systemd/user/android-emulator.service.d/gpu.conf` uses `-gpu swangle -feature -Vulkan`.
  A cold boot needs the quickboot snapshot (`~/.android/avd/tl16.avd/snapshots`) moved aside.
- A release build for the emulator: `scripts/dev-install.sh` keeps arm64 libs only and is for pong.
  For the emulator zipalign the universal release APK, sign it with `app/testkey_untrusted.jks`
  (alias `alias`, password in dev-install.sh), then `adb install -r --no-incremental`; unsigned fails
  with INSTALL_PARSE_FAILED_NO_CERTIFICATES.
- Never `pkill -f` a pattern that appears in your own command line.
