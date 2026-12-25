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
- Shader wallpapers play when you use the phone and rest otherwise, so they barely use battery; new built-ins come with Speed and Intensity sliders
- Choose what stands in front of a depth photo, and put any widget behind it
- Set how big the Dock's app icons are and how far apart they stand
- Put Dock actions on keyboard keys
- The app is now called Trmx Launcher, and Minimal mode and the Depth, Fade and Stack page transitions are gone
- Performance and bug fixes

## New in this drop
<!-- Only what this drop adds over the one before it; replace the whole list at every drop. -->
Everything pre.11, pre.10, pre.9 and pre.8 brought is still here, summed up under Experimental below.

Coming from v1.3.0 or pre.7: the first start opens the first-launch guide, whose last step replaces your look, and every Dock and the look and layout start fresh; your wallpaper, Home pages, widgets, pinned apps and files stay.

### New
- Shader wallpapers now rest between wakes and play when you unlock, slide pages, switch windows or touch Home, so they barely use battery; Keep moving in the shader editor plays one all the time.
- Shader wallpapers get Speed, Intensity and Colours, plus sliders for any knobs the shader offers.
- Built-in shader wallpapers are now Sea Lanterns, Slow Burn (a lava lamp in your theme's colours), Starfield and Storm District; Aurora, Caustics and Water leave the list, and copies you saved keep working.
- Share a shader wallpaper as a file, and add one someone sent you from Files or the shader editor.
- Put any widget behind the subject of a depth photo; a clock you set there before is now the Clock widget, as it was.
- Choose what is in front of a depth photo: tap things in or out of the front, with Undo and Start over. Only your photo's main subject starts in front, so floating specks stay behind.
- Put any Dock action on a keyboard key's tap or swipes from edit mode.
- Set how big the Dock's app icons are and how far apart they stand in the Apps item's card; once Apps is 2 rows tall, turn off Rows of apps there for one row of bigger icons.
- Copy, cut, paste, select all and undo now work from a hardware keyboard in the launcher's text fields.
- With High contrast text on in Android, text and the glass behind it stay at their clearest (#518).

### Changes
- With Live blur on and a still wallpaper, glass uses less power: it shows the stored blur wherever nothing else is behind it, and blurs live over windows and moving wallpapers.
- Glass over a depth wallpaper arrives with the page after a swipe, with Live blur on or off, and going back to a Home page shows its glass at once.
- Workspaces draw with less work under a moving wallpaper, and glass redraws with less memory churn when the wallpaper or its look changes.
- The launcher frees memory on its own when the phone runs low on Android 14 and later, and holds less for a few days after the system had to close it. Animated images in the terminal pause where they are when memory runs low, instead of jumping back to their first frame.
- Pages always slide; the Depth, Fade and Stack page transitions are gone.
- Minimal mode is gone; for a plain terminal use Full screen and Title bar position Off.
- The separate Layered photo screen is gone: make and tune Depth effects in edit mode.
- The floating key pill on Home is gone; put those keys on the Dock. The layout editor no longer offers an Extra keys bar, and the "Toggle dock" and "Page switcher" actions, which did nothing any more, are gone, as are the Page switcher key and Page indicator setup cards.
- The Dock's Pinned apps item is now called Apps, and the app calls itself Trmx Launcher everywhere, including the terminal's welcome banner.
- Tapping a Home page in the Dock slides to it, as a swipe does; pinning an app or adding it to Home from its menu shows it landing there.
- Under Prism, the app drawer, menus and the Floating keyboard have a light grain, as the sheets do.
- The window title over the Dock's marks stays readable over busy pages in every Look.
- Empty Home pages no longer show "Long-press to add widgets".

### Fixes
- Terminals in a Workspace no longer resize when you go Home and back, and the Dock no longer stays dark at the end of the slide back to Home.
- Live glass now blurs a Linux window beneath it instead of showing it sharp.
- The command palette no longer crashes on open when a contact you call often shows as a tile.
- If you have not chosen a keyboard layout, your own ~/.termux/keyboard/layout.xml is used, after an upgrade from 1.x or from an earlier pre-release (#513).
- Depth effects keeps the crop you set, and your clock, Tilt and Lock screen, when you set a new photo.
- A new terminal window's card in Overview shows its prompt instead of a blank tile (#515).
- Closing the keyboard over your windows no longer leaves a gap under them while it slides away.
- Pressing Back twice to close the app drawer no longer flashes a dark block over the home screen.
- Pressing Home from another Home page no longer slides the page dots after the page has already changed.
- The keyboard under the app drawer is as frosted as the drawer, whatever its own Blur, and keeps its rim along the bottom.
- Edit mode's preview no longer opens apps or the app drawer when you tap or swipe in it.
- The shader editor scrolls in edit mode's Wallpaper card, so Frame rate and the settings under it can be reached.
- The A-Z letters stay in place while you touch them, and with the A-Z row under your pinned apps, holding a letter shows its apps right in the pinned row.
- Adding an app to a folder no longer makes the app drawer's icons flash.

## Experimental
<!-- What is on pre and not yet in a stable, one line each; name the pull request or branch it came from,
and end the line with its status in an HTML comment: ready, stays: P2, P6 (the checks still failing)
or drop: reason (docs/agents/releasing.md, "Promoting from pre to a stable"). -->
These may change or be dropped before they reach a stable release.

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
- Nix: GUI apps, Coding agents and fastfetch are greyed out in First time setup.
- Nix: the extra, experimental build nix-v2.0.0-pre.8.dns is still the pre.8 build and has none of this drop's fixes. It makes /etc/resolv.conf follow Android's active-network DNS on a newer Nix base (#229). It is untested and only takes effect on a fresh install, which erases the Nix store and home: back up first. Everyone else takes nix-v2.0.0-pre.12.
- VAJ: nothing exclusive in this drop.
