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
Everything pre.9 and pre.8 brought is still here, summed up under Experimental below.

Coming from v1.3.0 or pre.7: the first start opens the first-launch guide, whose last step replaces your look, and every Dock and the look and layout start fresh; your wallpaper, Home pages, widgets, pinned apps and files stay.

### New
- Full screen is back, on edit mode's Global card: it hides Android's bars, and in the Floating style the top bar moves up beside the camera.
- A single window now fills the screen without a border, its look running to every edge; turn on Frame a single pane in Edit mode › Workspace › Shape to keep the frame, and set Title bar position to Off to hide title bars.
- Fit panes, a new key for the extra keys bar, scales every pane pushed off the screen back inside its window.
- Drag a card onto the trash can in Overview to close it.
- The Dock's layout is easier to arrange: Launcher comes before Windows and panes, pick a section with its chip, an item shows its card alone, and App… finds any app by name with Linux and the launcher's own apps marked.
- Turn the pinned apps' reflection and outline on or off in the Dock's layout.
- Dock folders show their first three apps fanned out.
- The command palette takes the Dock's place while open, standing on the keyboard, and shows its results in one compact row you scroll sideways.
- Set up Linux apps lets you choose Wayland Display, which uses less battery, and checks your graphics on the home screen after Done.
- After switching between X11 and Wayland, the launcher offers to install whatever the new display still needs.
- Graphics acceleration marks the way that uses less battery on your phone, at the same smoothness, once the benchmark has proved it.
- Per-app settings shows which settings you changed for each app, including where it opens.
- Under Wayland Display, select text in a Linux app and middle-click to paste it into another; with a mouse, Linux apps show a text cursor over text, resize arrows at their edges and a hand over links.

### Changes
- Unlike pre.9, a saved Workspace and a launcher restart start each terminal pane's program again, and Claude Code, Codex and OpenCode come back in their conversation once resume is set up (Save offers it).
- Opening a saved Workspace that is already open takes you to it instead of opening a second copy.
- Panes no longer fold into tabs when the keyboard comes up unless you turn on Fold panes into tabs on the Workspace's Shape card; with it on they fold with the keyboard up or down, the others as tabs above the Dock.
- Under Wayland Display, Run benchmark on the Graphics acceleration page runs on your home screen, so Linux apps in windows get the fastest graphics instead of falling back to software.
- The Dock has one design for its pinned apps: Peek glass, Lens beads and Wall strip are gone.
- The top bar is slimmer, and the place chip beside your pinned apps is the same height as them.
- The keyboard's handle is a thin line in its top edge, so the Dock sits closer to the keys and a floating keyboard is shorter.
- Under Wayland Display on Android 12 and later, Linux apps run smoother and leave the launcher free while they animate; apps that draw with the GPU show straight on screen and use less power, and Firefox and GTK windows cost the launcher less.
- Menus, sheets and floating windows soften what is behind them in every Look and stand clearly above what they open over; "Thicker glass behind text" now only makes glass more solid.
- Text on menus, pop-ups, cards, the command palette and title bars stays readable over any wallpaper and with every Look, Prism included, and follows Contrast.
- Closing a running window, killing a process or running a palette action asks on a small card instead of covering the screen.
- The Workspace card is now in Look, Shape, Terminal and Display tabs, like Global, and dims the settings a single window does not use.
- Overview follows your corner radius, and Overview and sheets over Home blur your widgets behind them.
- Under Prism the app drawer, its search field and the keyboard wear clear glass.
- With search at the top, the search field and Apps/Categories sit in one row, as at the bottom.
- The highlighted search result spans the whole row, so it is easier to spot.
- A floating window's title bar buttons open above the window instead of over its contents.
- Switching panes with a tap leaves the keyboard down if you swiped it away; tap the pane again to bring it back.
- Switches in edit mode are Material 3 switches.
- Settings search finds a setting from its plural: "corners" lists Corner radius first.
- A photo you set again no longer turns Depth effects on by itself; turn it on to get your saved depth, taps and clock back at once.
- btop started through root lists every process on the phone, where its root tool allows.

### Fixes
- Installing Linux apps and desktops works on phones that use pacman packages.
- Installing Linux apps waits for another install to finish instead of failing, and no longer fails with "failed retrieving file" when the package list is out of date.
- Setting up Linux apps, desktops and graphics no longer stops when packages can't be updated right now, and the sound and graphics add-ons are installed regardless.
- Firefox no longer shows black and white tiles when graphics are set to Phone's OpenGL.
- Linux apps no longer drain the battery when the X display fails to start.
- Home no longer closes when a widget or icon dragged to a new page is let go, or when several picked items are moved off a page and leave it empty.
- Home no longer flashes black when dark mode switches or after unlocking.
- Tapping the Termux Launcher notification opens the launcher again, and the app sorting or on-device AI notification opens Settings again.
- Windows no longer smear the wallpaper after a swipe with the Clear or Prism look at no Blur.
- Split panes can be dragged and resized with the keyboard up.
- Panes keep their size when you go Home and come back, and resize once instead of several times entering or leaving full screen.
- A pane pushed off the edge of its window fades away smoothly, right up to the top bar and the Dock, instead of showing an arrow.
- When panes fold into tabs, the "+n" tab sits on the side its hidden panes are on.
- Home no longer shows "Long-press to add widgets" under the wallpaper clock.
- Home's Wallpaper tint no longer brightens partway through a swipe to a Workspace.
- The command palette, terminal sheets and the sheets beside the Dock darken with the Wallpaper tint like the rest of the page.
- With Live blur off, the app drawer's glass darkens with Home's Wallpaper tint like the rest of the page.
- In the Floating style, the Dock, top bar and keyboard on a Workspace match your windows instead of looking darker at a high Wallpaper tint.
- Search results in the app drawer stay readable under the Prism and Clear looks.
- On a side Dock, the search and weather capsule wraps both buttons again instead of covering the search.
- The lit search on a side Dock no longer spills past its capsule.
- Keys grouped on a side Dock keep their labels and corners inside the group's capsule.
- The Settings button on a Single screen app's pane opens that app's own settings.
- Window tabs in the Dock keep room around their icon and number at any corner size, and a Linux app alone in its window shows its icon and name there.

## Experimental
<!-- What is on pre and not yet in a stable, one line each; name the pull request or branch it came from,
and end the line with its status in an HTML comment: ready, stays: P2, P6 (the checks still failing)
or drop: reason (docs/agents/releasing.md, "Promoting from pre to a stable"). -->
These may change or be dropped before they reach a stable release.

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
<!-- Only what is exclusive to the Nix or VAJ build of this drop; say so when nothing is. -->
- Nix: GUI apps, Coding agents and fastfetch are greyed out in First time setup.
- Nix: the extra, experimental build nix-v2.0.0-pre.8.dns is still the pre.8 build and has none of this drop's fixes. It makes /etc/resolv.conf follow Android's active-network DNS on a newer Nix base (#229). It is untested and only takes effect on a fresh install, which erases the Nix store and home: back up first. Everyone else takes nix-v2.0.0-pre.10.
- VAJ: nothing exclusive in this drop.
