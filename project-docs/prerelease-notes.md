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
- Ask the Assistant how the launcher works, or "What did I miss?" to have your notifications summed up
- With an online model, the Assistant can run commands in a terminal and set up a Workspace for you, asking you first
- The top bar holds up to three rows, and Now playing can show a scrolling title and hide while nothing plays
- The cursor can move while it waits: Breathe, Comet, Pixel stack or Echo
- Search finds actions, settings and help by the words you would use, such as "text too small"
- Performance and bug fixes

## New in this drop
<!-- Only what this drop adds over the one before it; replace the whole list at every drop. -->
What pre.8 to pre.14 brought is still here unless a line below says otherwise, summed up under Experimental.

Coming from v1.3.0 or pre.7: the first start opens setup, and every Dock, the look and the layout start fresh; your wallpaper, Home pages, widgets, pinned apps and files stay.

### Please try
- The Assistant with an online model of your own (Settings › AI features › Online model): ask it to run something, or to make you a dashboard. It asks before it runs a command. Tell us on Discord or in an issue which service and model you used, and what went wrong.

### New
The Assistant and AI
- The Assistant answers questions about the launcher with a model on your phone too, instead of saying it can only change settings. This works best in English.
- Ask "What did I miss?", or tap Summarise on a new chat, and the Assistant sums up your new notifications. An online model gets them only if you allow it.
- An online model can run commands for you in a terminal of its own. It asks before each one, or once for the whole chat if you choose that, and you see it work on the AI page.
- Ask an online model for a dashboard and it sets up a Workspace with the programs you want.
- Share an open terminal with the Assistant from the message box: it reads what the terminal shows, and asks before it types there. It needs an online model that can run commands.
- Online model takes servers that speak Anthropic Messages too, such as Claude with your own key, and finds the format by itself.
- The Assistant also answers with online models that can't use tools.

The Dock and Home
- The top bar can hold up to three rows. Tap the + under it in Edit Dock to add one.
- Now playing can show the cover and a slowly scrolling title in one row, with sound bars behind it if you turn them on. Hold it to play or pause. One you already have keeps its buttons until you pick Scrolling title on its card in Edit Dock.
- Now playing can hide when nothing plays, and your apps or the item beside it take its room.
- The Notifications widget can have its own icon pack, from its card in edit mode.

The terminal and search
- The cursor can move while it waits: Breathe, Comet, Pixel stack or Echo, in edit mode under Workspace, Terminal.
- The cursor can show when a command runs, finishes or fails: Settings › Workspace › Command status on the cursor. Bash and zsh need one line from the guide first.
- The command palette's search finds actions, settings and help by the words you would use, such as "side by side" or "text too small".

The app drawer
- Two new categories, Devices & Home and Personalisation. A drawer you already have is offered them, with every move shown first.
- The drawer puts about 2,000 more apps into categories by itself, without a model.

### Changes
- AI settings are one page: choose an online or a local model, and see where the Assistant, dictation and the other features run.
- The AI page is one sheet of dots with a small, calm face, and answers are easier to read, with no box around them.
- With the keyboard down, a small keyboard with an arrow shows where to tap to bring it back, in place of the thin dash.
- The command palette, the drawer's category tiles and its Suggestions follow what you use now; opening an old favourite once no longer puts it first.
- Terminal no longer takes a place in the command palette's tiles, the drawer's Suggestions or Frequent apps, leaving room for the apps you go to from it.
- A saved AI key stays with the server it was saved for. Changing the address to another server asks first and removes the old key.
- Getting around explains each move in words. Its recorded clips are gone, which makes the app about 4 MB smaller.
- "Clean up dictation" in Settings › Keyboard & input › Dictation is now called Tidy dictation, as everywhere else.

### Fixes
The terminal and Workspaces
- When your chosen shell cannot start, its pane stays open with the reason, and Enter opens Bash.
- A font you pick in Termux:Styling now shows in the terminal.
- Colour schemes that set no background, such as Gnometerm, Rydgel and Termux:Styling's Default, now colour the Dock, bars and keyboard too.
- A blinking cursor blinks in every pane you type in, not only the first, and goes back to the bar or underline you chose after a program that changed it.
- The handles between panes are the same size everywhere, each centred between the two panes it stands between.
- The glow round the pane you type in goes all the way round, instead of peeking out at the corners.
- CRT (Material colours) glows white with a black and white colour scheme, instead of cyan or pink, and on a light scheme the lamps that mark the pane and Workspace in use stand out.

Home, the Dock and the drawer
- The app drawer stays open when you turn the phone, with your search still in it.
- An opened category in the drawer no longer hides its apps behind the search bar.
- Suggest categories no longer lists the AI category twice on a drawer that does not have it yet.
- The drawer's category dialogs show every app and button, also in longer languages, with large text and after you turn the phone.
- The Notifications and Media widgets, the media panel, the Dock's notifications and the notification history use your icon pack.
- The sound bars in the media panel are taller and follow the music.
- In Full screen the Docked top bar uses the space beside the camera, with no empty strip above it.
- In Full screen with three-button navigation, there is no empty space under the place that brings the keyboard back.
- With three-button navigation, the buttons of a notice card no longer sit under the system's.
- The glass shows its lit edges again on Android 13.

Settings and help
- Fix beside Files and media in Settings opens Android's permission page.
- Exported settings keep Dock rows two lines tall and the top bar of every Dock.
- Settings rows that are off no longer show a white arrow.
- Help's status bar icons can be read in light mode.
- Search result names in the command palette are no longer cut off when there is room for them.

## Experimental
<!-- What is on pre and not yet in a stable, one line each; name the pull request or branch it came from,
and end the line with its status in an HTML comment: ready, stays: P2, P6 (the checks still failing)
or drop: reason (docs/agents/releasing.md, "Promoting from pre to a stable"). -->
These may change or be dropped before they reach a stable release.

- **New in v2.0.0-pre.15**:
  - The Assistant as a guide to the launcher, with notification summaries (ADR 0076, fix/assistant-help-on-device, feat/assistant-missed). <!-- stays: P1, P2 -->
  - The Assistant's own terminal, the Workspaces it sets up and sharing a terminal with it (ADR 0075, feat/assistant-terminal, feat/assistant-workspaces, feat/assistant-shared-terminal). <!-- stays: P1, P2 -->
  - One AI features page, with Anthropic Messages servers (feat/ai-features-page). <!-- stays: P1, P2 -->
  - Up to three rows in the top bar, and a Now playing item with a scrolling title that can hide (feat/top-bar-rows-and-player). <!-- stays: P1, P2 -->
  - Cursor animations and Command status on the cursor (feat/cursor-animations). <!-- stays: P1, P2 -->
  - Search by plain words (feat/palette-search-phrases). <!-- stays: P1, P2 -->
  - Devices & Home and Personalisation in the drawer, and ranking by present use (feat/drawer-category-split, fix/drawer-usage-fade). <!-- stays: P1, P2 -->
  - The small keyboard that marks where the keyboard waits (feat/keyboard-mark). <!-- stays: P1, P2 -->
- **New in v2.0.0-pre.14**:
  - Wayland Display as the default for new installs from Android 13 up (feat/pre14-ready). <!-- stays: P1, P2 -->
  - Late Linux windows that leave you where you are (fix/linux-window-opens). <!-- stays: P1, P2 -->
  - Holding the Dock for Overview, and picking an app up from the drawer's search (feat/dock-hold-overview, feat/drawer-search-pickup). <!-- stays: P1, P2 -->
  - Programs from tlstore by name in every terminal (feat/local-bin-and-apk-names). <!-- stays: P1, P2 -->
  - The command palette and the keyboard's Opacity under a CRT (fix/palette-tint-crt-keyboard). <!-- stays: P1, P2 -->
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
- Trmx: the Termux edition's features and Termux's own packages, under its own name (`io.trmx.tl`), so it runs beside the Termux app. For 64-bit phones (arm64-v8a and x86_64). Take the `_trmx_` APK from the trmx-v2.0.0-pre.15 release, or in Obtainium turn on Include prereleases and filter APKs by `_trmx_`.
- Trmx: most guides and scripts written for Termux work as they are. A script that names Termux's own folder runs as Termux and says so; if a command fails over it, tap Made for Termux to run it again. [Following a Termux guide](https://github.com/PickleHik3/termux-launcher/blob/trmx-edition/docs/en/Termux_Guides.md) has the details.
- Trmx: it has add-ons of its own now: [Termux:API](https://github.com/PickleHik3/termux-api/releases?q=trmx&expanded=true), [Termux:Styling](https://github.com/PickleHik3/termux-styling/releases?q=trmx&expanded=true) and [Termux:Boot](https://github.com/PickleHik3/termux-boot/releases?q=trmx&expanded=true). Take the newest `trmx` release of each; Termux:API needs this drop or a later one.
- Trmx: commands that open apps or talk to the launcher, such as `am start` and `termux-reload-settings`, work now.
- Trmx: its icon has a small x above the roof, so you can tell it from the Termux edition.
- Trmx: Termux:Widget cannot talk to it yet, a Termux backup cannot be restored into it, and `pacman` is not supported.
- Trmx: the store does not have Claude Code, Codex, opencode, dawn, fastfetch or terminal-browser for it yet, nor the sound and graphics add-ons for Linux apps.
- Nix: setup does not offer Linux apps; add them with nix. New installs keep opening them on X11 Display.
- Nix: the extra, experimental build nix-v2.0.0-pre.8.dns is still the pre.8 build and has none of the fixes since. It makes /etc/resolv.conf follow Android's active-network DNS on a newer Nix base (#229). It is untested and only takes effect on a fresh install, which erases the Nix store and home: back up first. Everyone else takes nix-v2.0.0-pre.15.
- VAJ: new installs keep opening Linux apps on X11 Display.
- Nix and VAJ: a card introduces the Trmx edition, once. Both editions retire with version 2.0 and get no updates after that; [Moving to the Trmx edition](https://github.com/PickleHik3/termux-launcher/blob/v2.0.0-pre.15/docs/en/Moving_To_Trmx.md) says how to take your settings and files along.
