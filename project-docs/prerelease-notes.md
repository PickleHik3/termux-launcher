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

## New in this drop
<!-- Only what this drop adds over the one before it; replace the whole list at every drop. -->
A fix drop for v2.0.0-pre.8. Everything that drop brought is still here, summed up under Experimental below.

Coming from v1.3.0 or pre.7: the first start opens the first-launch guide, whose last step replaces your look, and every Dock and the look and layout start fresh; your wallpaper, Home pages, widgets, pinned apps and files stay.

### New
- Settings › Workspace › Search has a switch, Search apps from the terminal: turn it off and typing the prefix in the terminal no longer starts app search.
- Tapping a built-in widget in edit mode raises its card with that widget's own Opacity; picking a Look for everything puts it back to the Look's.
- Home has a Wallpaper tint of its own: a slider on the Home card's Layout tab in edit mode tones down a bright wallpaper behind Home's pages and the AI page. It starts at 0, so nothing changes until you move it.
- Key corners is back on the Keyboard card in edit mode, under Key spacing: the keys follow Global's Corner radius until you move it, and its marker puts them back.
- In Settings › System, the Battery & performance rows now sit under Glass (Glass refraction, Live blur) and Motion (Live windows while swiping, Animation speed), and those three switches say what you get with them on and what you give up with them off.
- Export logs ends with Recent exits: the last times the launcher stopped, and after a freeze, what it was doing (Android 11 and later). Send it with a report of a hang.

### Changes
- A correction to the pre.8 notes: a saved Workspace returns with its panes, layout, working directories and Linux apps, and each terminal pane opens as a fresh shell in its folder. It does not bring Claude, Codex or OpenCode back: start the agent there again, and pick up an earlier conversation with its own command, for example `claude --resume`.
- `launcherctl pane open` splits the focused pane on a Workspace and opens a new window from Home; it now ignores a direction, size or `--from`, since the desktop places the new pane itself. The old `workspace.save` and `workspace.load` actions answer "Not available", and a keyboard key already placed for one shows greyed.

### Fixes
- A shell started by a plug-in or a script opens as a pane you can see, focused or quiet as it asked.
- Drawer layout works again: Default, Vertical, Pages and Categories each open as chosen. An install that began on a 1.x stable or a pre-release before pre.6 and never chose a layout opens as Vertical, as it did before pre.8; pick Default in Settings for the two-section drawer.
- Bottom search bar decides again where the drawer's search bar stands. It starts at the bottom for everyone once on this drop; turn it off to move the bar to the top.
- The Android keyboard no longer comes up by itself after the app drawer closes or after a return from Settings, on a Home page that has a Terminal widget, and no longer follows you onto a Workspace's terminal.
- Tapping a Terminal widget on Home keeps the keyboard it raised, and what you type reaches its shell; the keyboard used to drop a moment after the tap.
- With Live blur off, a widget's glass follows its Home page through a swipe instead of riding along like a still picture.
- The Low memory preset changes the look again: it puts on plain frosted glass, and turning it off gives your look back.
- Depth effects on the photo already on Home keeps the framing you chose, and a wallpaper set outside the launcher is no longer offered an old original.
- Dark glass takes its colour from your wallpaper again instead of staying navy blue whatever the wallpaper.
- The cursor trail draws again in Workspace windows and floating terminals; it stays inside its pane, flies only across what the two panes show, and does not streak when you change Workspace or Home page or while pages move.
- A–Z on Home shows a letter's apps with the keyboard up.
- Dragging a slider in edit mode no longer stutters on slower phones: where the phone cannot keep up, the glass catches up when your finger pauses.
- The search match in the Dock is ringed round its icon and stays inside the Dock's row.
- Swiping Home with gesture navigation while the app drawer, the palette or another surface is open lands on Home in one go: no flash of bare wallpaper, and a keyboard that was up does not slide down afterwards. With button navigation the Home exit still fades, now at General › Animation speed.

## Experimental
<!-- What is on pre and not yet in a stable, one line each; name the pull request or branch it came from,
and end the line with its status in an HTML comment: ready, stays: P2, P6 (the checks still failing)
or drop: reason (docs/agents/releasing.md, "Promoting from pre to a stable"). -->
These may change or be dropped before they reach a stable release.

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
  - Saved Workspaces: panes, layout, working directories and Linux apps come back; terminal panes open as fresh shells in their folders (#431). <!-- stays: P1, P2 -->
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
- Nix: GUI apps, Coding agents and fastfetch are greyed out in First time setup.
- Nix: the extra, experimental build nix-v2.0.0-pre.8.dns is still the pre.8 build and has none of this drop's fixes. It makes /etc/resolv.conf follow Android's active-network DNS on a newer Nix base (#229). It is untested and only takes effect on a fresh install, which erases the Nix store and home: back up first. Everyone else takes nix-v2.0.0-pre.9.
- VAJ: nothing exclusive in this drop.
