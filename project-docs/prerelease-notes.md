<!--
Rolling notes for the pre-release channel (vX.Y.Z-pre.N, and the same with nix-, vaj- or trmx- in front):
everything the channel carries beyond the latest stable release, one file for all four editions.
This whole file is the body of every drop (HTML comments do not render on GitHub), so it restates
the full list each time; when a stable ships, the lines that shipped move into that release's notes
and leave this file. docs/agents/releasing.md, "The pre-release channel", has the rules; the voice is the
release-notes voice (one line per item, what you can now do, no mechanism).
-->
# Pre-release channel

Latest stable: v1.3.0.

## Highlights
<!-- The whole Discord post: at most five short lines on what users will notice in this drop, in plain
words, then "Performance and bug fixes" when the drop has changes or fixes. Replace at every drop;
fact-checked with the rest. -->
- Swipe on the Dock and the screen moves with your finger: up and down between Home and your Workspaces, sideways between windows
- Edit Dock is simpler: drag things where you want them, and make app icons as big as your screen has room for
- The app speaks Portuguese, French, Russian, Spanish and German
- New Trmx edition: runs beside the Termux app, with Termux's own packages
- Linux app users: please try Wayland Display and tell us how it goes
- Performance and bug fixes

## New in this drop
<!-- Only what this drop adds over the one before it; replace the whole list at every drop. -->
What pre.8 to pre.12 brought is still here unless a line below says otherwise, summed up under Experimental.

Coming from v1.3.0 or pre.7: the first start opens setup, and every Dock, the look and the layout start fresh; your wallpaper, Home pages, widgets, pinned apps and files stay.

### Please try
- Linux apps on Wayland Display: choose Wayland in Settings › Workspace › Linux apps › Display server (Android 10 and later). Each app opens in its own window and uses less battery. It is meant to become the default for new installs, so tell us on Discord or in an issue what works and what breaks. You can switch back to X11 any time.

### New
- Swipe on the Dock and the screen moves with your finger: up and down between Home and your Workspaces, sideways between windows. The Dock's top row and a pane's title bar take the same swipes.
- To carry a pane, press its title bar for a moment, then drag. Over an empty Workspace or past the last window it settles by itself, full size.
- Edit Dock is a simpler page: the Dock stays at the bottom and everything it can hold is in one list above it. Drag items straight away, see them as they will look, drop one between rows for a new row, pull its top edge to make it taller, and undo anything.
- Icon size makes the Dock's app icons as big as your screen has room for. It replaces Rows of apps.
- Hold a Dock button to see what it does, with small pictures for Fit panes, Auto tile and others; turn the cards off with Button hints in Settings › Gestures. Button names in Settings › Keyboard & input shows a name under each icon.
- Frequent apps is a Dock item of its own: the apps you open most, all or only Linux ones. It replaces the "Frequent apps in dock" switch; if you had that on, add the item in Edit Dock.
- Choose the Dock's size in landscape.
- The app is translated into Portuguese, French, Russian, Spanish and German, and follows your phone's language.
- Setup is shorter: short films of what Trmx does, a few questions, a review of your choices, then a short practice on the launcher itself. If something fails or you leave halfway, it says what is missing and lets you finish. Settings › System has Run setup again, and About & help › Getting around starts the practice again.
- New installs start with a ready Dock and a Home with the date, the weather or a clock, and a floating terminal. Your own stay as they are.
- Make your own app drawer categories, rename or delete them, and let AI fill them with matching apps. Suggest categories asks an online model, or any AI chat, for ones that fit your apps. The drawer sorts far more apps correctly by itself.
- Drop a widget on the bin to remove it, with Undo.
- The Clock widget has a Bauhaus face, and the Calendar widget has new designs: a plain month, a month of dots or a big date at 2×2; five weeks, an almanac or your day at 4×2; this week at 4×1.
- The Terminal widget can be Bare, with or without a thin outline, and can have its own screen effect.
- Overview changes the order of Home pages and Workspaces: hold one and drag it. Its + after the last Home page adds one, and a cup marks the terminal that keeps the phone awake with `termux-wake-lock`. Pinching on Home opens it.
- Screen effects are rebuilt (Android 13 and later): a CRT makes each pane an old television's screen that switches on and off as it opens and closes, and the Dock, bars and keyboard its case. Effect strength and Screen curve have sliders.
- Any font draws properly in the terminal: symbols, emoji and Chinese, Japanese and Korean text keep their shape. Two new fonts, DotMatrix Code and its Condensed width, and one switch to join symbols like -> and !=.
- Change the terminal's font size in Settings, with a sample at its real size.
- Starship, Herdr, Helix and bat follow your terminal's colour scheme too.
- Settings › System › Effects sets the glass, wallpaper and terminal effects together: Low memory, Balanced or Full. Default home app is there too.
- Set up Linux apps says about how much your picks download, picks up where it stopped, and also offers a text editor, an image viewer and a PDF viewer. You can pick Linux apps during setup too.
- With Wayland Display, One Linux app at a time in Settings › Workspace › Linux apps opens each Linux app full size. It is on for new installs only.
- Opening a Linux app or desktop you installed yourself offers the parts it still needs.
- Four new wallpapers: Ridge, Dusk, Dune and Carbon.
- Scripts and coding agents can go to a place, open a screen or run most command palette actions with `launcherctl action`.

### Changes
- "Mouse mode" is now Trackpad everywhere: one mouse pointer over all your panes and Linux apps, moved by your finger. To drag inside a program such as vim or tmux without it, hold for a moment first.
- Resizing a pane takes the space from the pane beside it, so every pane stays in view. Turn off Fit panes in a Workspace's menu to push panes off the screen's edge as before.
- Holding the Dock no longer opens Overview: tap the Workspace number, or add the Overview button to your Dock.
- Holding a finger on a pane's edge no longer moves to the next pane: swipe on the Dock instead.
- Full screen fills the screen to its edges, around the camera, and panes slide into it and back.
- The permanent notification is gone unless Use as is Terminal only: it shows while a program runs in a terminal and the launcher is out of sight, or while `termux-wake-lock` is on.
- Linux apps draw in software until a graphics driver has passed the benchmark on your phone; a driver you already use stays. If the phone freezes while a driver is at work, the launcher stops using it and tells you.
- On Android 9 and older, Linux apps always open on X11 Display.
- Search no longer runs a word it cannot find: tap Run “…” in the shell, or start with ! to run a command.
- Search scrollback opens in the Dock's place, with more of the terminal in view above it, and starts at the newest match.
- Short messages, and what a Dock button switched on or off, show in one place under the status bar.
- Voice typing is called Dictation everywhere, and offers its download the first time you use it, as Read aloud does.
- "Terminal Home screen" in Use as is now "Terminal first".
- In edit mode, screen effects are under Workspace › Look, "Dim other windows" is "Dim other panes" and "Padding" is "Gap between panes". Overview adds, moves, renames and removes Home pages instead of edit mode's pinch.
- Each Settings page is titled like the row that opens it, a pencil marks the rows that open an editor, and a search result for one of edit mode's controls opens right at it.
- The Live windows while swiping switch, which did nothing any more, is gone.
- Swiping, dragging, opening the app drawer and moving between Home and a Workspace drop fewer frames, Overview opens faster, and long scrollback searches and Quick select open at once.
- Linux apps and desktops use less power, on Wayland Display and X11 Display.
- The launcher no longer uses more memory each time its theme, wallpaper or settings reload.

### Fixes
Crashes and freezes
- Typing in the command palette no longer crashes the launcher when an accessibility service, such as a password manager or a screen reader, is on.
- Closing a terminal as the theme or text size changes, reloading the theme after a pinch on the Display, or a pane with hundreds of Sixel or iTerm pictures no longer closes the launcher.
- The launcher no longer closes itself on start when its theme differs from the phone's light or dark setting, and no longer freezes now and then when its look reloads with a Display open.
- A program that sets side margins or restyles part of the terminal can no longer crash the launcher.
- On Android 8, opening a model picker or an AI answer with code in it no longer closes the app.

Home and the Dock
- A locked Home can be unlocked again: hold an empty spot and tap Unlock Home, or use Lock Home layout in Settings › Home (#550).
- Pinned apps no longer disappear from the Dock after you change drawer categories or pick an icon pack.
- An updated app's new icon shows right away on the Dock, in the drawer and in notifications, and so does a new icon pack or an icon you choose on the Dock.
- Changing Android's Display size no longer leaves the Dock and widgets at their old sizes, and app icons stay sharp.
- The Dock no longer hops as you move between Home and a Workspace, and its lit buttons stay readable on a dark wallpaper in the light theme.
- With the phone sideways, a Dock too short for its buttons scrolls, Home's page buttons no longer cover your apps, and the top bar no longer covers the Dock's first button.
- The A-Z letters on Home's left side show a letter's apps beside your finger, as on the right.
- Undo in edit mode no longer costs your other Home pages their name or Look, or puts a widget on the wrong page.
- A widget no longer stays the wrong size after you change the Margin and undo it, and changing Margin moves widgets right away.

Workspaces and panes
- Panes move with the keyboard as it opens and closes, and no longer cover one another.
- A physical keyboard keeps typing in a window after you float it or put it back.
- Terminals side by side no longer change size the first time you go from Home to a Workspace.
- Turning the phone no longer cuts off the glow round the pane in use.

Terminal
- Sixel pictures appear much faster in the Standard engine and no longer blank the text beside them.
- Flags stay whole at the end of a line and when a pane changes width, and family emoji and emoji with skin tones stay whole in text drawn larger or smaller.
- Making a pane wider no longer loses the last character of a full row, and changing its size with blank lines on screen no longer moves the cursor to the wrong line.
- Copying from a long session no longer joins lines that were separate, and links keep working in sessions with thousands of them.
- Terminals follow the phone back from dark to light, and the terminal's colours follow a wallpaper that changed while the launcher was closed.
- A new font or contrast setting shows in terminals that are already open.
- A program that asks to read the clipboard gets its question shown again.
- Tapping a notification from a terminal goes to that terminal, on whichever Workspace it is.
- `launcherctl` no longer fails on long texts, such as a big `git diff` for `pane write`; `clipboard copy` keeps the first 100 KB.

Linux apps
- Text copied in an Android app can be pasted in a Linux app again.
- An X11 display no longer freezes after you leave the launcher and come back.
- On Wayland Display, the screen stays on while a video plays in a Linux app.
- On Wayland Display, opening a Linux app that is already open goes to its window.
- Sound no longer stops working after a pause when you installed your desktop yourself.
- Updating Termux's packages no longer turns off graphics acceleration, once the graphics add-on is updated.

Keyboard, AI and the rest
- Dictated text goes into the terminal in front of you again, instead of only being copied.
- Holding the edge of the keyboard to open its menu no longer types the letter beside it.
- Pausing a model download while its file is being checked no longer downloads it all again.
- A settings file exported from an older pre-release applies again, even if it names a setting that is gone.
- Turning on the Motion log no longer crashes the launcher on Android 8 and 9.

## Experimental
<!-- What is on pre and not yet in a stable, one line each; name the pull request or branch it came from,
and end the line with its status in an HTML comment: ready, stays: P2, P6 (the checks still failing)
or drop: reason (docs/agents/releasing.md, "Promoting from pre to a stable"). -->
These may change or be dropped before they reach a stable release.

- **New in v2.0.0-pre.13**:
  - The Dock as the way you move, with the screen under your finger (ADR 0073, feat/dock-drag, feat/pane-resize-and-carry). <!-- stays: P1, P2 -->
  - The simpler Edit Dock, Icon size to the screen's room, button hints and Frequent apps (feat/edit-dock-redesign, feat/dock-icon-size, feat/dock-hints, feat/frequent-apps-item). <!-- stays: P1, P2 -->
  - Portuguese, French, Russian, Spanish and German (feat/translations-pt-fr-ru, feat/translations-es-de). <!-- stays: P1 -->
  - The new setup with films, a review and practice on the launcher itself (feat/first-launch-shows-the-app, feat/first-launch-films, feat/setup-recovery). <!-- stays: P1, P2 -->
  - Resizing that trades space between panes, with Fit panes to turn it off (ADR 0069, feat/pane-trade-space). <!-- stays: P1, P2 -->
  - The rebuilt screen effects (ADRs 0070 and 0074, feat/crt-effect-rebuild). <!-- stays: P1, P2 -->
  - Effects as one choice: Low memory, Balanced or Full (ADR 0071, feat/effects-preset). <!-- stays: P1, P2 -->
  - Graphics drivers used only once this phone has tested them (ADR 0072, feat/graphics-driver-guard). <!-- stays: P1, P2 -->
  - Your own drawer categories and Suggest categories (feat/drawer-categories-natural, feat/drawer-category-rules). <!-- stays: P1, P2 -->
  - Any font fitted to the terminal's cells (ADR 0068, feat/font-fit). <!-- stays: P1, P2 -->
  - The Trmx edition, which runs Termux's own packages under its own name (trmx-edition). <!-- stays: P1, P2 -->
- **New in v2.0.0-pre.12**:
  - Shader wallpapers that rest, with knobs and sharing (ADR 0066, feat/wallpaper-rest-wake, feat/wallpaper-knobs, feat/wallpaper-import). <!-- stays: P1, P2; also ships feat/wallpaper-gallery, a Gallery row hidden until the hosted gallery lists a scene the app does not ship -->
  - Any widget behind a depth photo's subject, and Choose what is in front (feat/depth-widget, feat/depth-redesign). <!-- stays: P1, P2 -->
  - Glass that goes live only where something is beneath it, and stored glass that glides with the page (ADR 0067, feat/glass-route-policy, fix/stored-glide). <!-- stays: P1, P2 -->
  - The launcher's own memory pressure and store sizing (feat/memory-budget). <!-- stays: P1, P2 -->
  - Keyboard keys that hold any Dock action (feat/keyboard-key-actions). <!-- stays: P1, P2 -->
- **New in v2.0.0-pre.11**:
  - Bare on every widget but the Terminal (fix/widget-bare-everywhere). <!-- stays: P1, P2 -->
- **New in v2.0.0-pre.10**:
  - Full screen and the top bar beside the camera (feat/full-screen-switch). <!-- stays: P1, P2 -->
  - A single window without a frame (feat/bare-single-window). <!-- stays: P1, P2 -->
  - Fold panes into tabs as a switch, with the keyboard up or down (feat/fold-mode-capsules, feat/shape-card-fold-tabs). <!-- stays: P1, P2 -->
  - The Overview trash can and Fit panes (feat/overview-trash, feat/switch-tap-fit-panes). <!-- stays: P1, P2 -->
  - Programs and agent conversations coming back with a saved Workspace (feat/saved-workspace-resume). <!-- stays: P1, P2 -->
  - One Dock design and the reworked Dock layout editor (ADR 0057, feat/retire-dock-designs, feat/dock-layout-card-refine). <!-- stays: P1, P2 -->
  - The command palette in one row, in the Dock's place (feat/palette-float, feat/palette-takes-dock). <!-- stays: P1, P2 -->
  - Linux windows on their own layer, GPU buffers without a copy and the less-battery mark (ADRs 0058 to 0062). <!-- stays: P1, P2 -->
  - Set up Linux apps choosing the display and checking graphics on the home screen (feat/setup-fast-path). <!-- stays: P1, P2 -->
  - Middle-click paste and pointer shapes in Linux apps (feat/wayland-primary-cursor). <!-- stays: P1, P2 -->
- **New in v2.0.0-pre.9**:
  - A built-in widget's own Opacity on its card in edit mode (feat/editor-widget-glass). <!-- stays: P1, P2 -->
  - Search apps from the terminal, the switch for the search prefix (feat/search-prefix-switch). <!-- stays: P1, P2 -->
  - Recent exits in Export logs (feat/export-hang-records). <!-- stays: P1, P2 -->
  - Home's own Wallpaper tint (feat/home-wallpaper-tint). <!-- stays: P1, P2 -->
  - Key corners on the Keyboard card (feat/keyboard-key-corners). <!-- stays: P1, P2 -->
  - Glass and Motion groups under Settings › System, with what three of the switches give up (feat/glass-memory-performance-page). <!-- stays: P1, P2 -->
  - Edit mode sliders that time themselves on each phone (perf/edit-slider-self-timing). <!-- stays: P1, P2 -->
- **New in v2.0.0-pre.8**:
  - The first-launch guide: showcase, Layout, First time setup, Permissions, Getting around and the Look step (#511, feat/first-launch). <!-- stays: P1, P2, P8 -->
  - Trmx, the one desktop: Workspaces, windows and panes with Auto layout, tab groups, Floats, Overview, saved Workspaces and the Trmx key (ADRs 0037, 0045, 0050, 0054). <!-- stays: P1, P2 -->
  - The Dock's three layouts, the board and table, status items, A–Z, groups and the top row, arranged in edit mode (ADR 0051, 0052). <!-- stays: P1, P2 -->
  - One edit mode with a live miniature, cards and one Undo (ADR 0052, 0053). <!-- stays: P1, P2 -->
  - Depth effects wallpapers with the clock behind the subject, and the wallpaper framing step (ADR 0044, 0047). <!-- stays: P1, P2 -->
  - Looks: Clear, Frosted, Tinted, Solid and Prism, with Opacity, Blur and Tint under each (ADR 0031, 0033). <!-- stays: P1, P2 -->
  - Linux windows under Wayland, the desktops page, Android's DNS and the Display place (linux-windows-wayland, desktops, ADR 0055). <!-- stays: P1, P2 -->
  - The AI page with the dot face, setting-change cards and the free online assistant (ADR 0043). <!-- stays: P1, P2 -->
  - The one palette in the Dock, the drawer capsule and holding a widget to edit it in place. <!-- stays: P1, P2 -->
  - launcherctl config and the settings file (ADR 0041). <!-- stays: P1, P2 -->
  - Saved Workspaces: panes, layout, working directories, Linux apps and each pane's program come back (#431, feat/saved-workspace-resume). <!-- stays: P1, P2 -->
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
<!-- Only what is exclusive to the Nix, VAJ or Trmx build of this drop; say so when nothing is. -->
- Trmx, new in this drop: the Termux edition's features and Termux's own packages, under its own name (`io.trmx.tl`), so it runs beside the Termux app. For 64-bit phones (arm64-v8a and x86_64). Take the `_trmx_` APK from the trmx-v2.0.0-pre.13 release, or in Obtainium turn on Include prereleases and filter APKs by `_trmx_`.
- Trmx: most guides and scripts written for Termux work as they are. A script that names Termux's own folder runs as Termux and says so; if a command fails over it, tap Made for Termux to run it again. [Following a Termux guide](https://github.com/PickleHik3/termux-launcher/blob/trmx-edition/docs/en/Termux_Guides.md) has the details.
- Trmx: Termux:API, Termux:Boot and Termux:Widget cannot talk to it yet, a Termux backup cannot be restored into it, and `pacman` is not supported.
- Trmx: the store does not have Claude Code, Codex, opencode, dawn, fastfetch or terminal-browser for it yet, nor the sound and graphics add-ons for Linux apps.
- Nix: setup does not offer Linux apps; add them with nix.
- Nix: the extra, experimental build nix-v2.0.0-pre.8.dns is still the pre.8 build and has none of this drop's fixes. It makes /etc/resolv.conf follow Android's active-network DNS on a newer Nix base (#229). It is untested and only takes effect on a fresh install, which erases the Nix store and home: back up first. Everyone else takes nix-v2.0.0-pre.13.
- VAJ: nothing exclusive in this drop.
