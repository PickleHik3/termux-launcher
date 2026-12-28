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
- With an online model the Assistant now works like a coding agent: it reads and changes files, runs commands, and asks before it changes files of yours
- The app drawer, search and menus follow the Dock's opacity and blur
- Search shows results and your most-used apps in two columns, with two of your contacts on top before you type
- The CRT effect has three control styles for the Dock, keyboard and search, and TFT and Starfield have looks of their own
- A shorter terminal welcome, with a logo that draws itself
- Performance and bug fixes

## New in this drop
<!-- Only what this drop adds over the one before it; replace the whole list at every drop. -->
What pre.8 to pre.15 brought is still here unless a line below says otherwise, summed up under Experimental.

Coming from v1.3.0 or pre.7: the first start opens setup, and every Dock, the look and the layout start fresh; your wallpaper, Home pages, widgets, pinned apps and files stay.

### Please try
- The Assistant with an online model of your own (Settings › AI features › Online model): give it a small job in your files, such as fixing a script. It no longer asks before every command. It asks before it changes your files or settings; Settings › AI features › Ask before makes it ask more or less often. Tell us on Discord or in an issue which service and model you used, and what went wrong.

### New
The Assistant
- An online model that can use tools works like a coding agent: it reads, searches and changes files, runs commands and changes settings. It reads files without asking, and asks before it changes or deletes files of yours or changes a setting. It can't look inside scripts other than shell and Python, so keep a backup of what matters.
- The Assistant answers up to four chats at the same time with an online model. A question that has to wait says what it waits for.
- The Chats list keeps the 15 newest; older ones are under History, where the trash can deletes them all at once. Hold a chat to select several and delete them together.
- Hide terminal keeps the Assistant's terminal closed while it works; the chat then shows the last lines.
- Settings for an online model's answers in Settings › AI features: Ask before, your own Instructions, Moods on the face, Temperature, Thinking, Context window and Summarise long chats.

The Dock, Home and search
- Search shows results and your most-used apps in two columns. Before you type, apps already in the Dock, or on Home when you search from there, give way to others, and the top line is two people: contacts you opened from search lately, then your starred ones. That line needs access to your contacts.
- Drop Frequent apps onto your pinned apps in Edit Dock to make them an extra page there.
- Floating terminals on Home move up over the keyboard while you type, and back when it closes.

The terminal and Workspaces
- On a Workspace, the CRT effect has three control styles, Graphite, Ink and Stone, for the Dock, keyboard and search. TFT and Starfield each bring their own. Pick the effect and its style in edit mode under Workspace, Look, which now starts with the screen effect.
- With a CRT effect, a new pane starts black, with a bright line that opens into the picture. A Terminal widget with CRT as its own Screen effect and Outline on gets the same solid case as your panes.
- The terminal's welcome is two short sentences, and its logo draws itself in the first terminals you open in a window.
- With Fit panes off, panes side by side can be pushed off the side of the screen too, as they can be up and down.
- In landscape, panes, a Docked Dock and a Docked keyboard reach the edge of the screen on the camera's side, with their text and buttons clear of the camera.
- With Display server set to Wayland, a Linux app can fill the screen when it asks to, from a video's full screen button or as a game starts. Back ends it.

tlstore
- The skills that teach a coding agent, such as Claude Code or Codex, how to use this launcher are an item of their own, in every edition: `tlstore install launcher-skill`.

### Changes
- The app drawer, search and menus follow the Dock's opacity and blur, so a solid Dock opens a solid drawer. While see-through they always keep some blur, so text stays readable. The drawer has the same fine edge as the Dock.
- If you already use a screen effect, your Dock, keyboard and search look different on a Workspace: a CRT starts in Graphite instead of your theme's colours, and TFT and Starfield have their own look instead of glass.
- Terminal, Assistant and Display are no longer listed in the app drawer. Add them to the Dock or Home from edit mode, or find them in the launcher's search (not the drawer's). Ones you already placed stay.
- Hold an arrow, Backspace or Page up on the Dock and it repeats at once; hold Ctrl or Alt and it stays on. Only the launcher's own buttons, such as Fit panes, still show what they do.
- The app icon has a small x above the roof, the same in the Termux and Trmx editions, and so has the logo in the terminal's welcome.
- What the Assistant did stands in the chat as quiet lines. Tap one to see the whole command and what it printed.
- With a model on the phone, the Assistant's face shows what it is doing: thinking, answering or done.
- In edit mode the card follows your finger as you drag it up or down, and the same drag goes on to scroll its settings.
- The border between panes has one handle, at its middle.
- In AI features, Dawn notes is now called Search by meaning.
- The CRT, TFT and Starfield effects take less graphics work while you type and scroll.
- The user guide, which the Assistant answers from, is corrected throughout. It shows how to back up and restore your home folder as well as your packages.
- `launcherctl look` no longer sets the opacity, blur, tint, colour, grain, rim or edge of all glass at once, nor the Dock's and keyboard's look, and says what to use instead. A tint or colour you set with it no longer shows: use `launcherctl config set look.tint` for the colour, and `look.custom.tint` for the strength while Custom is your Look. Grain and Edge width can be set with `launcherctl config` too.
- Gone, as they no longer did anything in 2.0: Keyboard behaviour in the display's settings, with its button on the display's touchpad, and the "Pinned notifications" setup card. The A–Z letters' Pull tab is gone too; where it was still saved, the letters stand as a column on Home's side.

### Fixes
The Assistant and AI
- When an online service refuses a request, the Assistant shows the reason it gave.
- Asked to change the Look, the Assistant shows you where it is in Settings instead of changing it, so your own opacity and blur values are not lost.
- Undo on an Assistant change puts the Dock, keyboard or windows back to following the Look, if they did before.
- Tidy dictation keeps your words on the phone when you picked a local model, also when there is no room for it in memory.
- Sorting apps into categories with an online model says Online model, not On this device.
- Settings and setup say correctly what the accessibility service and notification access are used for.

Home, the Dock and the drawer
- Home no longer brings the keyboard up on every visit if you had set it to stay on in an early pre-release, and your widgets get that room back.
- The app drawer is blurred the first time it opens after a restart, and app names in it stay readable on clear glass.
- App buttons on the Dock no longer lose their icon after you come back to Home.
- In Edit Dock, the app list under App… scrolls on every screen, and an app button shows the app's name instead of its package.
- The Terminal, Assistant and Display icons are easy to see in light mode, and so is the call button beside a contact in search.
- A quick flick over search results no longer opens the app under your finger.
- When Now playing hides or comes back, the item beside it grows or shrinks smoothly.
- One Undo in edit mode brings your look back after you move its Opacity, Blur or Tint.
- A Terminal widget's glass is as see-through as your other widgets'.
- Tap a floating terminal behind another to bring it to the front. One pinned from Home stays where it is when you go to a Workspace.

The terminal and Workspaces
- Closing the keyboard no longer flashes bare wallpaper above or beside the Dock, and panes stay with the Dock after you change its rows or style.
- Closing a terminal beside a Linux app no longer flashes the bare wallpaper.
- Panes pushed out of view no longer flash above the top bar or turn sharp at the edges as you move between them, and the handles between panes no longer blink.
- A full-screen pane no longer leaves an empty strip at the bottom after the phone switches between light and dark.
- With a CRT effect, a closing pane goes black, with only the bright line left before it goes.
- The keyboard wears a screen effect's look, or a Linux app's colours, also with a few keys painted in colours of your own.
- The floating keyboard's resize corner stays easy to see when the keyboard takes on other colours.

Accessibility and TV
- With a screen reader, the Dock's arrow keys say their names, and the app's messages, such as Undo, can be tapped.
- On Android TV the app's tile shows its own icon and name.

## Experimental
<!-- What is on pre and not yet in a stable, one line each; name the pull request or branch it came from,
and end the line with its status in an HTML comment: ready, stays: P2, P6 (the checks still failing)
or drop: reason (docs/agents/releasing.md, "Promoting from pre to a stable"). -->
These may change or be dropped before they reach a stable release.

- **New in v2.0.0-pre.16**:
  - The Assistant as an agent with an online model: it works in your files and runs commands, asks before it changes what is yours, answers several chats at once, and has History and its own settings (ADR 0078, feat/assistant-agent, feat/assistant-chat-history, feat/assistant-preset-moods). <!-- stays: P1, P2 -->
  - Control styles for the screen effects (ADR 0077, feat/effect-control-styles, perf/effects-pass). <!-- stays: P1, P2 -->
  - The drawer, search and menus in the Dock's opacity and blur (fix/drawer-glass-cohesion). <!-- stays: P1, P2 -->
  - Search in two columns, with people on top (feat/palette-two-columns). <!-- stays: P1, P2 -->
  - Frequent apps as a page of the pinned apps (feat/dock-frequent-page). <!-- stays: P1, P2 -->
  - Linux apps that fill the screen when they ask to (feat/linux-app-full-screen). <!-- stays: P1, P2 -->
  - Panes, Dock and keyboard to the screen's edge beside the camera in landscape (feat/panes-under-side-camera). <!-- stays: P1, P2 -->
  - Panes pushed off the side with Fit panes off (feat/sideways-push-prototype). <!-- stays: P1, P2 -->
  - Floating terminals over the keyboard on Home (feat/home-float-over-keyboard). <!-- stays: P1, P2 -->
  - The welcome's logo that draws itself (feat/welcome-logo-motion). <!-- stays: P1, P2 -->
  - Terminal, Assistant and Display out of the app drawer (feat/drawer-without-own-entries). <!-- stays: P1, P2 -->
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
- Trmx: the Termux edition's features and Termux's own packages, under its own name (`io.trmx.tl`), so it runs beside the Termux app. For 64-bit phones (arm64-v8a and x86_64). Take the `_trmx_` APK from the trmx-v2.0.0-pre.16 release, or in Obtainium turn on Include prereleases and filter APKs by `_trmx_`.
- Trmx: most guides and scripts written for Termux work as they are. A script that names Termux's own folder runs as Termux and says so; if a command fails over it, tap Made for Termux to run it again. [Following a Termux guide](https://github.com/PickleHik3/termux-launcher/blob/trmx-edition/docs/en/Termux_Guides.md) has the details.
- Trmx: it has add-ons of its own: [Termux:API](https://github.com/PickleHik3/termux-api/releases?q=trmx&expanded=true), [Termux:Styling](https://github.com/PickleHik3/termux-styling/releases?q=trmx&expanded=true) and [Termux:Boot](https://github.com/PickleHik3/termux-boot/releases?q=trmx&expanded=true). Take the newest `trmx` release of each; Termux:API needs 2.0.0-pre.15 or a later drop.
- Trmx: commands that open apps or talk to the launcher, such as `am start` and `termux-reload-settings`, work.
- Trmx: Termux:Widget cannot talk to it yet, a Termux backup cannot be restored into it, and `pacman` is not supported.
- Trmx: the store does not have Claude Code, Codex, opencode, dawn, fastfetch or terminal-browser for it yet, nor the sound and graphics add-ons for Linux apps.
- Nix: setup does not offer Linux apps; add them with nix. New installs keep opening them on X11 Display.
- Nix: the extra, experimental build nix-v2.0.0-pre.8.dns is still the pre.8 build and has none of the fixes since. It makes /etc/resolv.conf follow Android's active-network DNS on a newer Nix base (#229). It is untested and only takes effect on a fresh install, which erases the Nix store and home: back up first. Everyone else takes nix-v2.0.0-pre.16.
- VAJ: new installs keep opening Linux apps on X11 Display.
- Nix and VAJ: a card introduces the Trmx edition, once. Both editions retire with version 2.0 and get no updates after that; [Moving to the Trmx edition](https://github.com/PickleHik3/termux-launcher/blob/v2.0.0-pre.16/docs/en/Moving_To_Trmx.md) says how to take your settings and files along.
