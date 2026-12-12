<!--
Rolling notes for the pre-release channel (vX.Y.Z-pre.N, nix-vX.Y.Z-pre.N, vaj-vX.Y.Z-pre.N):
everything the channel carries beyond the latest stable release, one file for all three editions.
This whole file is the body of every drop (HTML comments do not render on GitHub), so it restates
the full list each time; when a stable ships, the lines that shipped move into that release's notes
and leave this file. docs/agents/releasing.md, "The pre-release channel", has the rules; the voice is the
release-notes voice (one line per item, what you can now do, no mechanism).
-->
# Pre-release channel

Latest stable: v1.3.0.

## New since pre.7
<!-- Only what this drop adds over pre.7; replace the whole list at every drop. -->

### Desktop and windows
- Trmx is the one desktop: Home on top, numbered Workspaces below it (or beside it), each Workspace a row of windows, each window one or more panes. The old Classic pages and its settings are gone.
- Updating from a build with the Classic desktop starts the look and layout fresh (Dock, panes, Appearance); your behaviour settings, wallpaper, Home pages and widgets, pinned apps, AI models and files stay.
- The app is now called Trmx Launcher.
- A pane is one shell or one Linux app, the same kind of tile either way, and every Workspace lays itself out: columns in a row that scrolls sideways, each full, half, a third or two thirds wide, with two panes stackable in a column.
- A new pane splits the one you are in; each Workspace has an Auto tile switch, and with it off every new pane opens as a full-screen window to its right.
- Drop a pane on another's centre to make tabs, or on its edge to place it beside; a frame shows where it will land before you let go, and windows slide into place when you do.
- Every pane has a thin titlebar with its name or tabs and a pill that opens its card: Rename, Close, Tiled, Maximised, Floating or Full screen, split beside or below, Minimise, Pin to all and Send to another Workspace.
- Any pane can float above its Workspace or a Home page; Pin keeps it on every Workspace, and a minimised pane waits as a coloured pill above the Dock on Home.
- Hold a finger still on any edge of a pane, or the gap between two, to step to the neighbouring pane or Workspace; a clear sideways swipe on terminal text moves one window.
- Overview shows the whole stack: hold the Dock to open it, a row per Workspace with a card per window, drag a card to another row to move it or drop it on another card to make tabs, hold a card for its menu, and Go to finds a page by typing (#348, #349, #351, #352, #353, #356).
- Overview's + adds a Home page, a Workspace or the AI page, swiping past Home's first page brings Overview in, and "Home" is chosen there, on any Home page or Workspace 1 (#350, #356).
- Save a Workspace from its menu in Overview and it comes back with its panes, layout and working directories; Linux apps open again, and Claude, Codex and OpenCode panes resume their conversation (#357, #358, #359, #366, #367).
- Workspaces can stand Below Home (the default) or Beside Home, which turns the stack on its side and puts only Workspace 1 next to Home; the wallpaper drifts to match.
- The Dock's four-arrow button flicks to the next pane and a hold on it opens Overview; a tap enters navigation, where one finger slides over the whole stack and a long press carries a pane to a new place.
- Swiping on the Dock moves you through the stack by default and follows your finger the way Home's pages do; Settings › Gestures can turn it off or make it point the way instead.
- The Trmx key (a swipe up-right on Ctrl, or Ctrl+Alt on a hardware keyboard) starts desktop shortcuts, with a strip above the keyboard that lists what each key does.
- Workspace Trackpad mode puts one cursor over every pane, moved by a finger anywhere in the Workspace, with clicks, drags and scrolls going to the pane under it.
- Linux apps' screen has a place of its own among the Workspaces: add it from Overview or the pages view, and it holds the Linux display or the first Linux app you open.
- With the keyboard up the other windows fold into tabs in the Dock, and one switch turns that off so every window just gets shorter (#487).
- The Dock shows a mark per window that draws its own split, and sliding along the marks changes window.
- A stack of tabs gets Move, Rename and Close under the shown tab.
- A mouse or trackpad works on the desktop's edges, gaps, pills, tabs and Floats the way a finger does.
- A screen reader gets actions for moving between windows, resizing gaps and the marks.

### The Dock and its editor
- The Dock is one bar at the bottom of every place, riding on the keyboard: where you are, the pinned apps, status readings and the extra keys are all items in it.
- The Dock has three layouts you arrange yourself: Home, Terminal and Linux apps. The extra keys are now Dock buttons, and everything that was in the old extra-keys editor is here.
- Arrange a layout in edit mode on the live Dock: tap an item to select it, hold to carry it, drag a corner to size it, and pick from a searchable table of everything the Dock can hold, including keys, commands, text and actions.
- Items sit on a grid of rows and columns and can be several cells tall; each shows the richest form its size holds, and Reset this layout puts the default back.
- A row can stand on top under Android's status bar and swap places with a row of the Dock; one-line rows only, and the pinned apps may stand there too.
- Status readings are items you place like keys: the Workspaces reel, window marks, CPU, Memory, GPU, Battery, Weather, Notifications, Clock and Now playing; Switch text size is a button.
- Tapping a status item opens one popover with a tab per reading: CPU and Memory show the last minute and end on More, which lists the busiest apps; Battery estimates time left; Weather shows the next hours.
- Now playing grows into a cover with title, artist, buttons and progress, the Clock item wears any Clock widget face, and Notifications lists who is waiting.
- A–Z is an ordinary Dock item: place it in any row or on Home's side edge, size it, and with few cells it folds its letters and fans the ones near your thumb.
- Group items on one plate and separate them with dividers; a plate wraps its items and follows them, and an empty group or divider goes away by itself.
- A swipe up on a pinned app that shows a notification dot opens Quick reply, typed with the launcher's own keyboard; a hold shows its notifications.
- The first start with this build gives every Dock the new default for how you use the launcher (Home screen or Terminal only), replacing a Dock you had saved.
- Weather pictures are redrawn as a line set and a filled set.

### Home, drawer and palette
- Holding empty Home opens a small menu: Edit, Widgets, Wallpaper, Float terminal and Settings.
- Holding a widget now picks it up where it stands, with handles to size it and a bar with Add widget, grid, settings, bin, Undo, Revert and Done, without entering edit mode.
- One edit mode covers the Dock, widgets, Home pages and the wallpaper: tap the thing you want to change and its card rises within thumb reach, with one bar for Undo, Revert and Done, and Back asks whether to keep your changes.
- Edit mode shows a live miniature of the desktop with a strip of seven things to edit (Global, Wallpaper, Home, Workspace, Dock, Status, Keyboard); pinching in shows every page to reorder or add.
- The drawer is a sheet with one capsule at the bottom: the search field and an Apps and Categories switch, folding to a small pill as you scroll, with the best match nearest the search when it sits at the bottom.
- The command palette is one palette inside the Dock: typed searches give one ranked list with the best match on the search line at the bottom, open windows say which Workspace they are in, and the empty palette shows a glance line and your most-used apps.
- Dock and Home folders can be carried between each other, apps can be picked several at a time, and Hidden apps lists what you have hidden.
- The Flip clock is drawn as glass tiles, and Home's page numbers sit in the Dock beside the house.
- Home's A–Z letters stay over Home's bar after the drawer, editing or a Workspace round trip.

### Wallpaper
- Depth effects turns any photo wallpaper into layers: put a clock behind the subject, tap the picture or use the In front slider to choose what stands in front, tilt the layers with the phone and show them on the lock screen too.
- The Clock card offers eight clock faces, and depth layers you made come back when you choose the photo again.
- Placing a wallpaper has its own framing step: dotted lines show how far the picture reaches beyond Home, for photos, videos, shaders and depth photos alike (#478, #479, #480).
- Pages slide the wallpaper sideways and moving down the stack drifts it a little; Parallax is a switch in the Wallpaper card.
- Wallpaper tint, on the Workspace card, shades the wallpaper between and around windows only; the Dock, bars and keyboard show it through their glass.
- Bundled shaders are now Starfield, Aurora, Caustics and Water, and Starfield also shifts with the swipe; a Starfield effect for pane backgrounds shares its sky with the glass.
- A video or shader that has played once stays as your wallpaper after a restart, and the last eight tried are remembered.

### Glass and looks
- Looks are Clear, Frosted, Tinted, Solid, Prism and Custom, swiped in a filmstrip on the live desktop; Opacity, Blur and Tint sit under every Look, and moving one makes Custom of the one you wear.
- Solid is opaque, a plain window; Prism is clear glass with the deepest bend.
- Glass is a physical slab: edges bend what lies behind them and catch the light of the wallpaper around, and a focused window is lit from beneath its glass.
- Anything that stands over glass blurs what is beneath it in every Look, so text over a window or widget stays readable.
- Thicker glass behind text is an option under Reading in edit mode; off, every Look wears the same numbers on every surface.
- Corners reach 24 dp, windows follow Global's Corners until you set their own, and the top status bar wears them too.
- Menus, popovers and pills wear solid tonal fills with a lit top edge and a soft shadow, and every launcher popup is real glass over what lies beneath it.
- Edit mode's cards and sheets stay readable in every Look.

### Terminal
- Programs that draw pictures with the kitty protocol keep working when the picture is re-sent every frame, when it scrolls into history on the Fast engine, and when the program keeps its files outside the prefix's tmp folder (terminal-browser no longer stays on its first white frame).
- The Fast engine moves to libghostty 1.1.
- Window marks recognise six more agents (Gemini CLI, Cursor, Cline, GitHub Copilot CLI, Droid, Kiro), read more of Claude Code's, Codex's and pi's questions, and see an agent running inside a proot-distro guest.
- The launcher keyboard has Select all, Cut, Copy and Paste on swipes of A, X, C and V (QWERTY layout), and each does what it says in a terminal, a Linux window or a text field.
- A text field in a pane's program raises the launcher keyboard, and a program can raise and lower it itself with launcherctl.
- The cursor trail follows you into another pane after a pause instead of jumping.

### AI page
- The Assistant is a page to the left of Home's first page, turned on in Home's settings or when you first ask for it (off by default).
- A dot face on the page reacts to the conversation, blinking and glancing, and the page's pip on Home shows it in small.
- Ask the Assistant to change a setting and it answers with a card you apply or undo; it also offers to clear old files and "Not now" is remembered.
- A free online assistant works from Settings › AI: get a free key from a listed service, paste it and test it; the key stays on this phone.
- The AI runtime leaves memory a few minutes after a job that keeps no model loaded.

### Linux apps
- Settings › Linux apps › Linux apps open in lets you choose Windows or Single screen: with Windows each Linux app opens as its own window in the row, among your terminals; Single screen keeps the one Linux display. Single screen is still the default.
- A Linux window can be carried by its title bar onto Home as a Float or into a split beside a terminal; it glows when the app asks for attention, Close offers Force close, and a corner hold sets its scale.
- Linux windows take the phone's keyboard in text fields and raise it for them, copy and paste text both ways with Android, keep the screen on while an app plays, and open at the size of their page, full screen when they ask.
- Opening an app that is already open shows its window, and `firefox URL` from a shell reaches the Firefox you already have open.
- A whole Linux desktop opens as one window, and under Windows an XFCE desktop lays out at its scale.
- Settings › Linux apps › Desktops installs XFCE, LXQt, MATE and Plasma with a small terminal showing the install, and removes them from the same page; the set-up guide picks from the same list (#394, #403, #404, #405, #408).
- Each Linux app has a Display row, and apps that open in Windows can run through X11 instead; Chromium opens through X11 by default.
- Linux programs follow Android's active-network DNS, including under Private DNS.
- A distro's app wears its distro's logo in the drawer, and apps show the icon they set while running.
- Settings › Linux apps lists the prefix's Wayland desktops when the build has Windows, and each desktop page has no Graphics row where it does not apply.

### Settings
- Settings is reorganised by place: Edit, Home, Gestures, Workspace, AI features, Keyboard & input and System; Settings opens in its own task, and search shows the current On or Off.
- `launcherctl config` lists, reads, sets, exports and applies every setting, and a settings file is checked line by line before any of it applies.
- The launcher's own Text size is gone: text follows Android's Font size, and an install that had moved it shows its text at the usual size.
- Display scaling, on the Workspace card's Display tab in edit mode, now scales the Display itself, from 30% to 300%.

### Fixes
- Shizuku started late, the privileged helper, the AI runtime, the notification listener and the terminal service each reconnect instead of staying dead until a restart.
- A dropped icon no longer pushes a widget out of place, Back cancels any carry, and an uninstalled app's icon leaves Home.
- The palette no longer offers to open the launcher itself.
- Leaving a page puts away the keyboard its search, palette or text field raised.

## Since v1.3.0
<!-- Candidates for the developer to confirm: headline items from pre.1 to pre.7 that are still in no stable. -->
- The Fast terminal engine, with kitty graphics, sixel and a fallback if it ever crashes (pre.5).
- Video and shader wallpapers, and a moving wallpaper made from a photo with any AI chat through Send to AI (pre.5 to pre.7).
- Live blur: dock, floating windows, widgets, palette, sheets and menus blur what moves behind them (pre.3, pre.7).
- Shizuku or root as one choice, with force stop, freeze, cache clearing, process control and a lock action (pre.7).
- Status readings in an order you choose, a GPU load stat, and greyed stats that say what they need (pre.7).
- Program status in window marks, terminal notifications and clipboard consent on the Fast engine (pre.6).
- Per-app settings for Linux apps, picture paste, and XFCE on the Termux route (pre.6).
- The CRT screen effects and deck look, plus the first-run setup cards (pre.3).

## Experimental
<!-- What is on pre and not yet in a stable, one line each; name the pull request or branch it came from,
and end the line with its status in an HTML comment: ready, stays: P2, P6 (the checks still failing)
or drop: reason (docs/agents/releasing.md, "Promoting from pre to a stable"). -->
These may change or be dropped before they reach a stable release.

- **New in v2.0.0-pre.8**:
  - Trmx, the one desktop: Workspaces, windows and panes with Auto layout, tab groups, Floats, Overview, saved Workspaces and the Trmx key (ADRs 0037, 0045, 0050, 0054). <!-- stays: P1, P2 -->
  - The Dock's three layouts, the board and table, status items, A–Z, groups and the top row, arranged in edit mode (ADR 0051, 0052). <!-- stays: P1, P2 -->
  - One edit mode with a live miniature, cards and one Undo (ADR 0052, 0053). <!-- stays: P1, P2 -->
  - Depth effects wallpapers with the clock behind the subject, and the wallpaper framing step (ADR 0044, 0047). <!-- stays: P1, P2 -->
  - Looks: Clear, Frosted, Tinted, Solid and Prism, with Opacity, Blur and Tint under each (ADR 0031, 0033). <!-- stays: P1, P2 -->
  - Linux windows under Wayland, the desktops page, Android's DNS and the Display place (linux-windows-wayland, desktops, ADR 0055). <!-- stays: P1, P2 -->
  - The AI page with the dot face, setting-change cards and the free online assistant (ADR 0043). <!-- stays: P1, P2 -->
  - The one palette in the Dock, the drawer capsule and holding a widget to edit it in place. <!-- stays: P1, P2 -->
  - launcherctl config and the settings file (ADR 0041). <!-- stays: P1, P2 -->
  - Saved Workspaces that resume Claude, Codex and OpenCode conversations (#366, #367). <!-- stays: P1, P2 -->
- **New in v2.0.0-pre.7**:
  - Send to AI: make a moving wallpaper from a photo with any AI chat, from a notification. <!-- stays: P1, P2 -->
  - A GPU load stat, and greyed stats that say what they need. <!-- stays: P1, P2 -->
  - One Use choice for Shizuku or root, and root actions from the A–Z strip, app menus, the stats card and `launcherctl`. <!-- stays: P1, P2 -->
  - The palette, sheets and menus in Home's glass. <!-- stays: P1, P2 -->
- Live blur, panels that blur through one shared picture, and glass that bends at the edges (live glass waves 1 to 4, backdrop panels 2b, v2.0.0-pre.3). <!-- stays: P1 -->
- The Fast terminal engine, with kitty graphics, sixel and the crash fallback (libghostty-vt, ADR 0026, v2.0.0-pre.5). <!-- stays: P1 -->
- Video and Shader wallpapers (v2.0.0-pre.5). <!-- stays: P1 -->
- Moving wallpapers from a photo (#277, v2.0.0-pre.6). <!-- stays: P1 -->
- Program status, terminal notifications and Fast-engine clipboard consent (v2.0.0-pre.6). <!-- stays: P1 -->
- Per-app settings for Linux apps, picture paste and XFCE on the Termux route (v2.0.0-pre.6). <!-- stays: P1 -->
- The CRT effect's screen events (agsl effects waves 1 to 8e, v2.0.0-pre.3). <!-- stays: P1 -->
- Terminal text on glass evens out the wallpaper under it, with Even out glass in Settings › Debugging to compare (legibility waves 1 and 2, 2026-10-27). <!-- stays: P1, P2 (pong frame time and split-window resize checks owed) -->
- The Linux display's upstream-parity work: window manager for a shell-started display, auto-start after a killed display, termux-x11-nightly diversion, raising an open app's window (2026-10-27). <!-- stays: P1, P2 -->
- Launcher sound with Linux media controls (2026-10-25). <!-- stays: P1, P2 -->
- Motion log and `launcherctl` look and layout (motion invariants, ADR 0017 and ADR 0020, v2.0.0-pre.3). <!-- stays: P1 -->

<!-- Removed from the pre.7 list by this draft, restore any you disagree with:
 Shipped in a stable: Ask on Discord (#58), Backup & restore (#40), glass press light (#75), glass edge light, launcherctl pane and window verbs (#66), pictures through the terminal clipboard (#61), screenshot paste, touch events, keyboard Layouts, icon size and pinned apps filling the dock (#71), Cursor trail Off, terminal-browser name, the five dictation lines, model memory, Adaptive touch accuracy, Look › Custom controls (#82), the welcome card, Process completed (signal 9), the 32-bit display, why the display can't start, panes resizing while you hold a divider.
 Replaced by Trmx: Transition row, Bare widgets, page swipe, one card sheet and per-screen glass, Peek dock style and page overview, extra keys editor and Auto keyboard (now Dock buttons), Niagara-style A–Z, Use as welcome choice (kept, see Dock), Home widget family and Home/Workspace crossing, Pages as cells, one layout per page kind, Appearance cards overhaul, Beaded A–Z and dock tiles by column, first-run setup cards, Pane borders, Media widget redraw, assistant page and one Workspace for Terminal, Display and Assistant, camera-aware Floating status bar, one look and six cards, page bar and page switcher key, Floating terminals making room for the keyboard, new extra-keys bar, outline icon family, Default drawer and Edit mode, Live dock reorder and pinning from the drawer, status row order and Compact pill, Compact size, Status bar card, Keyboard layouts window bar notes.
-->

## Editions
<!-- Only what is exclusive to the Nix or VAJ build of this drop; say so when nothing is. -->

Nothing exclusive to the Nix or VAJ build in this drop.
