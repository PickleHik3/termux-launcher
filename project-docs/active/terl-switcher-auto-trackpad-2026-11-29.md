# Terl: the Auto layout, the Switcher and Workspace Trackpad mode (2026-11-29)

Decided by the developer on 2026-11-29 after daily use of Terl on pong (the decision note behind this
spec; the parts it settles are marked **decided** below). Builds on the Terl spec
([`tiling-desktop-2026-11-27.md`](tiling-desktop-2026-11-27.md), #413) and its rounds
([`terl-decisions-2026-11-28.md`](terl-decisions-2026-11-28.md)); where they differ, this file wins.
Records: [ADR 0045](../../docs/adr/0045-auto-is-the-one-layout.md) (Auto replaces Scrolling and
Dwindle), [ADR 0046](../../docs/adr/0046-trackpad-is-a-workspace-mode.md) (Trackpad is a Workspace
mode). Words (**Auto**, **tab group**, **Switcher**, **window picture**, **Workspace Trackpad mode**)
are the glossary's.

Grounded against `v2-redesign` at `a93eab009` (the Terl merge). Paths are under
`app/src/main/java/com/termux/` unless shown in full. Line numbers are from that commit and drift.

Three build waves, in order: **A** the Auto layout, **B** the Switcher, **C** Workspace Trackpad
mode. Each wave ships behind `terl.desktop` as Terl does, and each is usable on its own.

---

## A. The Auto layout (wave 1)

### What the user gets

- **One layout, named Auto.** Scrolling and Dwindle merge. Every Workspace is laid out by Auto; there
  is no layout picker anywhere (the Workspace menu's Layout rows, leader+L and the Settings row the
  first spec planned all go). **Decided.**
- **Scrolling by default.** Auto is today's Scrolling: windows are columns in a row that scrolls
  sideways; a column is full, half, a third or two thirds of the screen wide (a drag on the gap
  resizes freely, a double tap snaps); a column can hold two windows stacked top over bottom
  (`TilingStack.MAX_STACKED = 2`).
- **Plus tab groups.** A **tab group** is several windows sharing one tile, one shown at a time,
  with a tab strip along the tile's top. A tab group stands where a column stands: it has a width,
  sits in the row, and can be resized and moved like any column. **Decided.**
- **Making one.** A picked-up window (navigation mode's long press today; the Trackpad's top-bar hold
  in wave C; a dragged mark; an Overview card) dropped on another window's **centre** joins it as a
  tab; dropped on its **edge** it goes beside it: the left or right edge makes a column of its own on
  that side, the top or bottom edge stacks it in that column. While the finger is over a target, the
  zone glows in the accent colour: the whole target window, inset by the rim, for centre; a band
  along the edge, a third of the window deep, for an edge. **Decided** (centre = tab group, edge =
  beside); the glow shapes are this spec's.
- **The tab strip.** The window's thin name strip (`NameStripPolicy`) becomes, for a tab group, a
  tab bar the shown window draws as its own top bar (`TilingTabStrip`), inside its glass, outline,
  corners and focus rim, so the group is one shape: a tab per window, glyph and title, the shown one
  marked as the control bar's lit mark is (`MarkStyle`: faint accent cell, accent foot). As the
  column narrows (`TabStripLayout`): equal tabs with titles, then glyphs (the shown tab keeps its
  title while there is room), then the shown tab and its neighbours with a "+N" tab that lists the
  group's tabs. One group never shows both a name strip and a tab strip.
- **Switching tabs by touch.** A tap on a tab shows it. A sideways swipe along the strip steps one
  tab per swipe (the strip is too thin to scroll by hand without stealing the window's touches, so
  it pages; it still scrolls to keep the lit tab in view).
- **Switching tabs by keys.** Leader+Up and leader+Down step through the tabs of the focused tab
  group (they step through a column's stacked windows today, so the meaning is the same: "the other
  window in this tile"). At the first or last tab they go on to the Workspace above or below, as
  they do at a column's top and bottom (K5). Leader+N can land on a hidden tab and shows it (below).
- **Leaving a tab group.** Any of: hold the tab and drag it out (it is picked up as a window and
  dropped by the same centre/edge rule; dropped back on its own strip it reorders); the window
  menu's Take out; leader+G (today's toggle: in a group it leaves as a column just after,
  otherwise it joins the neighbour's group). A group left with one window is a plain column again;
  closing the shown tab shows the tab beside it.
- **Keys.** **Leader+N steps sideways**: N = 1…9 focuses window N of the Workspace's row, counted in
  mark order (the order the bar's marks show, every window counted, tabs and stacked windows
  included); leader+0 is window 10. **Leader+Shift+N switches Workspace** (the vertical axis):
  N = 1…9 goes to Workspace N, leader+Shift+0 to Workspace 10. Not Super: Android keeps hardware
  Super and Meta (ADR 0042). **Decided.** Window N beyond the row's count does nothing (no notice);
  Workspace N beyond the last goes to the waiting empty one, as today's go-to does.
- **The bar's two window tools** (the terminal row's Split and +, `ControlBarTool.SPLIT` and
  `NEW_TERMINAL`; the decision calls them the extra-keys pane buttons). **Decided:** one is a new
  window placed by the layout, the other "+" a full-width window.
  - **Split** (renamed in copy to **New window here**, glyph unchanged): a new terminal placed by
    Auto's rule (below), the view scrolling to it.
  - **+**: a new terminal as a **full-width column immediately to the right of the focused
    window's column**, wherever the focused window stands (a stacked window, a tab, a half column),
    focused and scrolled into view. The focused column keeps its width. This is today's
    `ScrollingLayoutPolicy.open` (`OPENED_WIDTH = PRESET_FULL`), which leader+Enter already uses;
    leader+Shift+Enter stays the same on the left.
- **Auto's placement rule** (Split, leader+J, a Linux app or terminal opened from search "here").
  Pure, one owner (`AutoPlacement`, below), in this order:
  1. The focused column is full width: it becomes half width and the new window is a half-width
     column right of it (the pair fills the screen).
  2. The focused column is narrower than full and holds one window: the new window stacks below the
     focused one in that column, if both would stay usable (a terminal at least about 40 columns by
     8 rows, a Linux app its minimum size; the threshold Dwindle uses today, `DwindleFit`).
  3. Otherwise (the column is full, or a stack would be too small): a new column of the focused
     column's width, right of it, scrolled into view.
  In landscape, step 1 uses thirds once two halves are on screen (a third column at a third, the
  others narrowing to thirds), matching "landscape a third" (terl-decisions 11-28).
  Leader+Shift+J (split the other way) keeps its meaning: the opposite of what step 1 or 2 would do
  where it fits. See Open question 1.

### States and their reverse

| In | Out | How it shows |
|---|---|---|
| Drop on centre makes a tab group | drag a tab out, Take out, leader+G | the tab strip replaces the name strip |
| Drop on an edge puts a window beside | drag it back; leader+Shift+arrows; leader+[ / ] | the new column or stack |
| A tab shown | another tab tapped, swiped, leader+Up/Down, leader+N | lit tab, the window's mark lit |
| Split's halving (step 1) | close the new window: the old one returns to the width it had (Auto remembers the width it took) | column widths |
| A Workspace that was Dwindle (upgrade) | none needed: nothing is lost | its tiles as columns, its tabs as tab groups |

### Existing installs

- The saved form writes the layout as a word (`WorkspaceLayout.key`, read by
  `TilingStack` at :1265 and in `SavedWorkspace`). After this wave the only value is `auto`.
- Reading `scrolling` keeps the column state as it is (`ScrollingColumns.decode`).
- Reading `dwindle` drops the Dwindle tree state (it belongs to the layout it was kept for) and
  syncs columns from the Workspace's groups in tile order (`ScrollingColumns.sync`): each Dwindle tile
  becomes a column, each tabbed tile a tab group. Nothing is split apart: today's
  `TilingStack.setLayout(…, SCROLLING)` splits tabs into columns ("Scrolling has no tabs"), and that
  split must not run on this path. Column widths start at the opened width.
- Saved Workspaces convert the same way when loaded; the file is rewritten only when it is saved
  again.
- A downgrade reads `auto` through `WorkspaceLayout.fromKey`, which falls back to Scrolling, so an
  older build still opens the Workspace (its tab groups show their active window only, as today's
  `ScrollingColumns.idsOf` does).
- The v1 preference `pane_dwindle_default` ("Automatic tiling") feeds only the v1 pane controller and
  is not touched. There is no Terl layout setting, terl.conf id or launcherctl layout command to
  retire (none was built; the first spec's "new-window layout" row and launcherctl's "set a
  Workspace's layout" are dropped from the plan).
- Bindings: the tool `workspace.layout.toggle` (leader+L) retires. A user's own rebinding of it is
  dropped with a line in the upgrade notice, like any retired tool (`TerlUpgradeFates`). The new
  leader+N / leader+Shift+N defaults reach only users who never customised their bindings; a
  customised table keeps every binding the user set, as ADR 0042 promises.

### Surfaces

- **Keyboard up and down:** tab strips and drop glows sit inside the window frame, so they follow the
  terminal room as it changes; nothing new reads keyboard height.
- **One window and many:** a lone window cannot be dropped on itself; a one-window Workspace takes a
  dropped window by the edge rule only (centre makes a two-tab group, which is allowed).
- **Floats:** a Float dropped on a tile's centre joins as a tab and stops floating; a Float is not a
  drop target (drops land on tiles only), as `NavigationDrop` does today.
- **Landscape rail:** the strip and glows are window-relative; the rail does not change them.
- **Themes and scheme:** the glow is the accent (from the wallpaper, terl-decisions 11-28), the strip
  wears the window's glass through `TerlGlassWear`; light, dark and black need a contrast check of the
  lit tab.
- **Density and font scale:** tab titles single line, ellipsized, growing with the font scale up to
  what the bar holds; glyphs-only and "+N" fallbacks (`TabStripLayout`).
- **Editions:** none (no identity, manifest or bootstrap change).

### Code seams

| Change | Lands in |
|---|---|
| One layout | `tiling/WorkspaceLayout.java` collapses to `AUTO("auto")`, `fromKey` maps `scrolling`, `dwindle`, `auto` and anything else to it, and says whether the state needs a resync (`dwindle`) |
| Load path conversion | `tiling/TilingStack.java` (:1265 read, `setLayout` :658 retires), `tiling/SavedWorkspace.java`, `tiling/TilingDesktopStore.java` |
| Dwindle retires | `tiling/DwindleTree.java`, `tiling/desktop/DwindleFit.java` (its usable-size threshold moves into `AutoPlacement`), `TilingDesktop.splitDwindleAcross`, Dwindle branches in `TilingDesktop.split` (:855) and `setFrontLayout` / `toggleFrontLayout` (:1092, :1128) |
| Tab groups in columns | `tiling/ScrollingColumns.java` (`idsOf` :125 already shows a tab group's active window; it gains the tab strip records `DwindleTree.TabStrip` gives today), `tiling/ScrollingLayoutPolicy.java`, `tiling/desktop/TilingDesktopView.java` (`setTabStrips` :1593, `mTabStrips`), `tiling/desktop/TilingTabStrip.java` (swipe-to-step, the tab hold that picks a window up) |
| Drop rule and glow | `tiling/navigation/NavigationDrop.java` (centre = TAB, halves = SIDE, gaps = COLUMN already; the Dwindle branch goes), the highlight at `TilingDesktopView.java:1447`; `overview/OverviewDropPolicy.java` keeps the same rule for cards |
| Keys | `launcherctl/TerlDefaultBindings.java:72-76` (leader+N = new `window.go.N` tools, leader+Shift+N = `workspace.go.N`; `window.send.N` keeps its tool with no default chord), `launcherctl/LauncherToolRegistry.java` (the window-go prefix), `tiling/TilingInput.java` (:84), `terminal/keybind/TerlHintCard.java` (Focus and Workspaces groups), `terminal/io/ExtraKeyEligibility.java` (the new tools' band) |
| Tab keys | `TilingDesktop` Up/Down focus (K5 path) learns tab groups |
| Bar tools | `controlbar/ControlBar.java` (:884 SPLIT, :887 NEW_TERMINAL), `controlbar/ControlBarTool.java` (doc and copy), `TilingDesktop.split` (:861) calls `AutoPlacement`; `openTerminal` (:2679) unchanged |
| Menus | `controlbar/WorkspaceMenu.java:54` Layout rows go; `controlbar/WindowMenu.java` keeps Tab, Stack, Take out |
| Upgrade | `upgrade/TerlUpgradeFates.java` (the retired tool) |

### Pure policies and tests

- `tiling/AutoPlacement` (new): where a new window goes, from the focused column's width, its window
  count, the viewport and the usable minimum. `AutoPlacementTest`: the three steps in portrait,
  thirds in landscape, a stack refused for a 40-column terminal, Split of a tab (beside the group,
  never into it), Split of a stacked window (step 3).
- `WorkspaceLayout.fromKey`: `WorkspaceLayoutTest` (every old word, unknown words, the resync flag).
- Load conversion: `TilingStackTest` / `SavedWorkspaceTest` cases for a saved Dwindle Workspace with a
  tabbed tile (stays a tab group) and stacked groups; a parity case that a Scrolling Workspace loads
  unchanged.
- `ScrollingColumnsTest`: tab strips for tab groups; `NavigationDropTest`: no Dwindle branch, glow
  rects for centre and edge; `TabStripLayoutTest` for the tab bar's modes.
- `TerlDefaultBindingsTest`: leader+N and leader+Shift+N, no clash with K1-K10, `window.send.N`
  unbound; `TilingInputTest` for window N in mark order (tabs and stacked counted).
- Contract tests: `TerlUpgradeFatesTest`, `LauncherToolRegistryTest`, `ExtraKeyEligibilityTest`.

### Memory and performance

No new pixels. Tab strips are views rebuilt only when their tabs change (as today). The drop glow is
drawn by the existing highlight path, changed only when the target changes, never per frame. Rules
1 and 3 of performance.md apply; no baseline should move.

### Acceptance (pong)

1. Fresh Workspace: + three times gives three full-width columns, each right of the focused one.
2. Split on a full column gives two halves; Split again on a half stacks; once more opens a half
   column to the right.
3. Navigation mode: pick a window up, hover another's centre (whole window glows), drop: a two-tab
   group with a tab strip; hover a left edge (band glows), drop: a column beside.
4. Tap and swipe tabs; leader+Up/Down through tabs; drag a tab out onto another window's edge.
5. Leader+3 focuses the third mark, a hidden tab included; leader+Shift+2 goes to Workspace 2;
   leader+L does nothing.
6. Upgrade: a build from `a93eab009` with a Dwindle Workspace holding a tabbed tile, then this
   build: the Workspace opens, the tab group intact, no layout row in the Workspace menu.
7. Keyboard up and down with a tab group on screen; landscape rail; black theme.

---

## B. The Switcher (wave 2)

### What the user gets

**Revised 2026-11-29 (thumb switcher, mockup C "Floating joystick").** The Switcher lives on the
bar's four-arrow (navigation) button and is worked by the thumb; the bar-wide swipe up and the
chips column are gone. **Decided.**

- **Tap** the four-arrow button: navigation mode toggles, as before. **Decided.**
- **Flick** the button (a short, fast swipe of at least 24 dp, released within 250 ms): one step
  at once, with one haptic tick. Up goes to the place above, down to the place below (places top to
  bottom as the stack orders them: Home, then each Workspace by number, then the waiting empty
  one), left and right to the previous and next window in this place (mark order). No UI opens; a
  small hint pill above the button names where you landed and fades on its own (600 ms, then a
  200 ms fade; nothing repaints in between). At an edge nothing happens and nothing ticks. A press
  that travels past a tap's 8 dp but short of a flick does nothing, so a half-made flick never
  toggles navigation mode. **Decided** (flick, tick, no UI); the numbers are this spec's.
- **Hold** the button (still down 250 ms after it landed, however far it has travelled): the
  **joystick** comes up at the thumb and the **pills** float above it. **Decided.**
  - The places are a short column of pills centred above the joystick, the picked one larger with
    an accent rim; it shows at most 5 places (fewer when the room is short), the picked one always
    among them. Home's pill carries the home glyph, a Workspace's its number, the waiting one a +
    with a dashed rim.
  - The picked place's windows are pills to its left and right, in mark order, the first half on
    the left; at most 2 a side (fewer when the room is narrow), the picked window always among
    them. A window pill shows its **window picture** when the store has one, else its kind's glyph
    (or a Linux app's own icon) and a short title.
  - Nudging the stick 16 dp past the button's centre steps one pill that way, with a tick: up and
    down pick places (the window resets to that place's focused one), left and right pick windows.
    Holding a direction repeats after 0.4 s, then every 0.3 s (`JoystickSteps`). Returning within
    8 dp of the centre re-arms. The knob shows the way of the last step.
  - A finger already pushed past the deflection when the hold lands steps at once.
  - **Lift** goes to the picked place and window; lifting without a step goes nowhere.
  - **Back or Esc** closes it with no change; the lift that follows goes nowhere.
  - The pills stay on screen: near an edge they shift as one group, never clipped; the joystick
    stays at the thumb.
- **The place badge.** A tap on the place badge (and the bar's Switcher accessibility action) opens
  the same pills with no joystick, above the bar's centre; a tap on a place's pill goes there, a tap
  on a window's pill focuses it, a tap outside closes. A swipe up from the badge opens nothing.
- **Carrying a window.** Dragging a held mark up out of the bar opens the same pills (no joystick)
  above the finger, in carry mode: each 32 dp of vertical travel picks a place, sideways picks the
  slot after a window once a vertical step was taken (`SwitcherGesture`); lifting moves the window
  there, lifting back on the bar cancels. This keeps the first spec's "dragging a mark up moves the
  window to another Workspace".
- **Window pictures, in the Switcher and in Overview.** **Decided:** real pictures, taken when you
  leave a window, scaled down, in a bounded store; not live for every window.
  - Taken when focus leaves a window (another window focused, another place shown, the launcher
    left for an Android app), deferred to the next rest after the move (never on a gesture frame).
  - Also taken for the windows on screen when the Switcher or Overview opens, one window per frame
    after the opening frame, so the place you are in is current.
  - Overview's cards wear a **border** (the card's rim) that glows in the accent colour for the
    focused window and the window under the finger; otherwise a hairline. The Switcher's window
    pills light their rim the same way for the picked window.
  - A window that has none yet (just opened, evicted, after a restart) shows its schematic card in
    Overview and its glyph and title in the Switcher; a picture never blocks either.

### States and their reverse

| In | Out | How it shows |
|---|---|---|
| Flick on the button | (none: one step, done) | the hint pill, fading on its own |
| Hold on the button: joystick and pills | lift (goes), Back or Esc (stays), a cancelled finger (stays) | the pills; the picked place and window lit; the knob pushed the last way |
| Tap on the badge: pills held | a tap on a pill (goes), a tap outside, Back or Esc (stays) | the same pills, no joystick |
| Carry mode (a mark dragged up) | lift above the bar (moves) or on the bar (cancels) | the same pills above the finger |

### Surfaces

- **Keyboard up:** the one-row bar rides on the keyboard and the button with it; the pills stand
  above the joystick in the room left under the status bar, showing fewer places when it is short.
  It never moves the keyboard.
- **Landscape rail:** the button lives in the rail; the joystick comes up on it and the pills stand
  above it in the room beside the rail (the rail's side excluded), fewer windows when that room is
  narrow.
- **Dock styles:** Docked and Floating differ only in where the bar (and so the button) stands; the
  pills read the bar's box on screen at the opening and need nothing per style.
- **Many Workspaces:** the column shows at most 5 places around the picked one; the step is one pill
  whatever the count, so the thumb travels the same 16 dp for 3 places or 30.
- **Themes:** the pills and the joystick wear the sheets' Look through the glass service
  (ADR 0021/0029/0031): **one panel registration for the whole Switcher**, its outline the union of
  the pills and the joystick's ring, so any number of pills costs one Live slot
  (`GlassRegistry.LIVE_SLOTS = 8`). Ink and accent come from the bar's host, so light, dark, black,
  Material You and the scheme chrome follow it. Without glass the panel is a scrim opposite the ink.
- **Density and font scale:** place pills hold a glyph or the Workspace number (single line);
  window titles are ellipsized to the pill.
- **Haptics:** every tick is `Haptics.tick` (the clock-tick constant), which respects the
  launcher's haptics setting and the system's.
- **Under the Terminal launcher mode:** no Home pill.
- **Editions:** none.

### Code seams

| Change | Lands in |
|---|---|
| The press | `controlbar/ControlBarView.java`: a press on the navigation tool posts the hold at `ThumbGesture.HOLD_MS` (not Overview's long press); lifted before it, `ThumbGesture.onLift` says tap (`onTool(NAVIGATION)`) or flick (`Listener.onThumbFlick`); held, `Listener.onJoystickOpen` then `JoystickSteps` drives `onJoystickStep`, repeating by `postDelayed`. The bar-wide `SLIDE_UP` no longer raises anything but Search's A–Z rail. |
| The Switcher | `controlbar/Switcher` (flick, joystick, held, carry; the free room; the hint) and `controlbar/SwitcherView` (the pills and the joystick, drawn in one view over one glass panel); `SwitcherView` joins `WindowLayer.SHEETS` through `WindowLayers.add`. `SwitcherChips` and `SwitcherAnchor` are gone with the chips column. |
| Wiring | `controlbar/ControlBar.java`: `onThumbFlick`, `onJoystickOpen/Step/Release/Cancel`, `onListHeldOpen` (badge), `onMarkLifted/Dropped` (carry). |
| One card renderer | `overview/WindowCard` stays Overview's only card; the Switcher's pills are not cards and never build a `CardView` (`WindowCardParityTest`). |
| Pictures | `tiling/desktop/WindowPictureStore` and `WindowPictures`, unchanged by the thumb switcher. |
| Trim | `TermuxActivity.onTrimMemory` and `ChromePolicy` gain the store's lines |
| Haptics | `Haptics.tick` for every step |

### Pure policies and tests

- `controlbar/ThumbGesture` (new): tap vs flick vs hold, one constant each (`TAP_SLOP_DP` 8,
  `FLICK_DP` 24, `HOLD_MS` 250), the flick's direction. `ThumbGestureTest`.
- `controlbar/ThumbSteps` (new): a step's target (the neighbouring place or window, edges stop, no
  wrap, a place step lands on that place's focused window). `ThumbStepsTest`. `SwitcherGesture`'s
  joystick steps go through it.
- `controlbar/ThumbPills` (new): the pills around the thumb (column above the joystick, windows
  either side, how many fit), the group's shift at the edges, the hit test for a held tap.
  `ThumbPillsTest` over pong's portrait, a short keyboard-up room and a narrow rail room.
  Replaced by `controlbar/SwitcherMap` (#495, the navigator map): places up and down, Home's pages
  (the AI page left of Home 1, no longer a place above Home) and the picked Workspace's windows left
  and right of each pill. `SwitcherMapTest`, `SwitcherNavigatorTest`.
- `controlbar/JoystickSteps`: deflection, re-arm, repeat. `JoystickStepsTest`.
- `controlbar/SwitcherGesture`: carry mode's travel steps, unlock and cancel band.
  `SwitcherGestureTest`.
- The bar by touch: `ControlBarViewTest` (tap, flick, half flick, hold, hold never opens Overview,
  a slide up raises nothing) and `ControlBarSwitcherTest` (hold opens the pills, a nudge and lift
  goes, Back cancels, a flick goes at once, a flick past the top changes nothing, the badge's tap).
- `WindowPictureStore` budget: `WindowPictureStoreTest` asserts the constants, eviction order,
  trim levels and that a closed window's picture is dropped.
- `overview/CardGeometry` gains the picture rect; `CardGeometryTest`.

### Memory and performance

- **The budget** (`WindowPictureStore.BUDGET_BYTES`, a constant beside the store, asserted by its
  test): **8 MiB above 4 GiB of RAM**, pictures at **a quarter** of the window's size;
  **3 MiB at 4 GiB or less, or on a low-RAM device**, at **an eighth**; at most **48 pictures**
  either way. ARGB_8888. Worked [reasoned] for pong: a full column 1038x1900 at a quarter is
  260x475x4 = 494,000 B, so 8 MiB holds about 17 full-column pictures, 33 half columns; at an
  eighth a full column is 130x238x4 = 123,760 B, about 25 in 3 MiB. Cost is counted from the
  bitmap's own bytes (`getAllocationByteCount`), never the window's size.
- **Eviction:** least recently left first, pictures of places farther from the front before
  nearer ones. A closed window's picture goes at once.
- **Trim:** at `TRIM_MEMORY_RUNNING_LOW` keep only the front place and its neighbours; at
  `TRIM_MEMORY_BACKGROUND` and above drop everything. `UI_HIDDEN` keeps them (returning from an
  Android app to Overview is the common case).
- **Frames:** no capture on a gesture frame or in a pre-draw listener; one capture per frame at most;
  capture runs into a bitmap reused from the store when one of the same size was evicted. A
  terminal's software draw at a quarter scale and a TextureView read-back are owed a pong
  measurement: target under 4 ms each on the UI thread; a read-back above that moves to a reader
  thread as `PageLayerCapture` does.
- **Draw:** a card draws its picture with a reused paint and rect; the Switcher and Overview draw only
  when a step or a picture arrival changes them; at rest nothing draws (rule 1).
- Baselines to compare before and after: idle PSS with four windows over two Workspaces after
  visiting each (expect at most +8 MiB [reasoned]); Switcher open-to-first-frame; scripted swipe
  scenario (`scripts/perf-frametime.sh`, a new `pong-switcher.txt`).

### Acceptance (pong)

1. Tap the four-arrow button: navigation mode toggles, nothing else opens.
2. Flick it up, down, left, right: each lands one place or window that way at once with one tick
   and a hint that fades on its own; a flick past the top or the last window does nothing.
3. Hold it: the joystick comes up under the thumb with the place pills above (the current one
   highlighted) and its windows either side. Nudge down twice (two ticks), right once (one tick),
   lift: lands on that window. Hold a direction: one step, then a repeat after 0.4 s and every
   0.3 s.
4. Hold, step, press Back: closes, nothing changes. Hold and lift without a step: nothing changes.
5. Hold with the button near the screen's edge (Floating dock, landscape rail): every pill on
   screen, the group shifted, the joystick under the thumb.
6. A swipe up anywhere else on the bar opens no Switcher; Search's slide up still raises the A–Z
   rail.
7. Visit three windows, open Overview and hold the button: real pictures in Overview's cards and in
   the window pills; a just-opened window shows its schematic card and its glyph and title.
8. Drag a mark up and travel one step, lift above the bar: the window moves to that place.
9. Keyboard up; landscape rail; Docked and Floating; light, dark, black, scheme chrome; haptics off
   in Settings gives no ticks; frames at rest with the Switcher closed and open.

---

## C. Workspace Trackpad mode (wave 3)

### What the user gets

- **A Workspace-wide mode.** **Workspace Trackpad mode** is turned on and off from the control bar
  (the mouse tool, now on every Workspace's bar, terminal and Linux rows alike) and by the existing
  palette command `mouse.toggle`. While it is on, the bar's tool is lit. **Decided.**
- **Per-app input is Touch or Direct.** The per-app (and Linux apps default) input choice keeps only
  **Touch** (`wl_touch`, with touch emulation for apps that take no touch) and **Direct** (an absolute
  pointer under the finger); Trackpad is no longer a per-app value. **Decided** (the merge); what
  stored values become is Open question 6.
- **One cursor over every window.** One cursor is drawn above all windows of the Workspace (the
  chrome window layer, below sheets, see Code seams), clamped to the Workspace's area above the bar
  and the keyboard. **Decided.**
- **A finger anywhere in the Workspace moves it**, relatively, with the acceleration the trackpad
  code already uses (`LinuxTouchPointer`, on `fix/x11-touch-herdr`). Gestures: a tap clicks; a
  two-finger tap is a right click; a double tap and drag drags; two fingers scroll; a press with a
  second finger's tap is a middle click (as Linux trackpads).
- **The window under the cursor gets the input.** **Decided:**
  - **Linux windows** (Wayland and the X11 Display alike) get pointer events at the cursor's position
    in the window: motion, buttons, axis scroll. The window under the cursor takes keyboard focus on
    a click, not on hover.
  - **Terminal windows** get mouse events: a click focuses the window and moves nothing else; a drag
    selects text; two-finger scroll scrolls the scrollback; when the program in the terminal asked
    for mouse reporting (a TUI), clicks, drags, motion and the wheel go to it instead, as a real
    mouse does today.
  - **Floats** are windows like any other; the cursor reaches them first where they overlap tiles.
- **Moving windows with the cursor.** Press and hold (400 ms, a tick) with the cursor on a window's
  top bar (its name strip or tab strip) picks the window up; moving carries it; lifting drops it by
  Auto's rule: centre makes a tab group, edge puts it beside, with the same glow. Carrying it to the
  Workspace area's top or bottom edge moves to the place above or below, as navigation mode's edge
  pan does. **Decided.**
- **Direct touch stays** for the control bar, the keyboard, the border holds (outer edges) and the
  gaps between windows (resize). A finger landing on any of those works as without the mode; one
  landing anywhere else moves the cursor. **Decided.**
- **Where it applies.** Workspaces only; Home stays touch (the mode is set aside while Home is in
  front, the cursor hidden, and resumes on return). Sheets, menus, the Switcher and Overview are
  direct touch, the cursor hidden while they are open. **Decided.**
- **Start.** Off when the launcher starts (Open question 5 records the recommendation).
- **Leaving.** The bar's tool, `mouse.toggle`, or **Esc** (from the launcher keyboard or a hardware
  keyboard) turns it off. **Decided** (bar toggle or Esc). How Esc does it is this spec's: a single
  Esc still goes to the app (terminals and apps need it); the mode takes Esc only when it is pressed
  twice within 400 ms while the cursor is idle. Open question 7 records the alternative.

### States and their reverse

| In | Out | How it shows |
|---|---|---|
| Trackpad on (bar tool, `mouse.toggle`) | bar tool, `mouse.toggle`, Esc Esc | lit bar tool, the cursor, a pill "Trackpad on" for 2 s |
| Home in front (mode set aside) | back to a Workspace (mode resumes) | no cursor on Home, the tool on the Workspace's bar stays lit |
| A sheet open (cursor hidden) | sheet closed | cursor back where it was |
| A window held by the top bar | lift (drops), Back or Esc (puts it back) | the carried window under the cursor, the drop glow |
| A drag (double tap and drag) | lift | the pointer's button held in the app |

### Surfaces

- **Keyboard up and down:** the Workspace keyboard is one state for the whole Workspace area
  (decided 11-29); the cursor's area ends above the keyboard and follows it as it rises; the keyboard
  itself is direct touch.
- **One window and many:** the cursor crosses windows freely; a pointer leaving a Linux window sends
  it a leave, entering sends an enter.
- **Panes clamp:** the top bar's hit area is at least 24 dp tall even where the name strip is thinner
  (it is display-only under direct touch).
- **Navigation mode:** turning it on sets Trackpad aside (windows take no input there); leaving
  restores it.
- **The X11 Display:** its own touchpad frame (Display mouse mode) is not used under Terl while the
  Workspace mode is on; the Workspace cursor drives it.
- **Themes and scheme:** the cursor is a shipped arrow with an outline that reads on light and dark
  (no scheme colour); scale follows density.
- **Editions:** none.

### Code seams

| Change | Lands in |
|---|---|
| The mode's state and its toggles | `tiling/desktop/TilingDesktop.toggleFrontMouseMode` (:515) becomes a Workspace toggle (today it reaches only `DisplayContent`; `LinuxAppContent` returns false, so the tool does nothing for Linux windows); `controlbar/ControlBar.java:895` (MOUSE_MODE), `controlbar/ControlBarToolOrder.java:48-52` (the tool joins the terminal row), `launcherctl/LauncherToolRegistry.java:497, 892` and `TerminalActionDispatcher.java:733` (`mouse.toggle` under Terl) |
| Touch routing | `tiling/desktop/TilingDesktopView.java` intercepts Workspace touches while the mode is on, asking `TrackpadRouting` who owns each touch-down |
| The cursor | `tiling/desktop/WorkspaceCursor` (new): one view in the chrome layer's host through `WindowLayers.add` (`window/WindowLayers.java:73`), moved by translation only, never laid out per move. Replaces the per-window `LinuxPointerCursor` of `fix/x11-touch-herdr` (it draws in a parent's overlay per window) |
| Linux windows | from `fix/x11-touch-herdr` (not merged: 5 commits, `wayland-host/src/touch_pointer.rs`, `LinuxTouchPointer`, `LinuxTouchModes`, `LinuxPointerCursor`): merge its Touch emulation and Direct pointer (they become the per-app modes), not its per-window Trackpad; add absolute pointer motion, button and axis entries for the Workspace cursor in `LinuxWindowsController` / `LinuxWindowsService` (today `onTouch` :2359 always sends raw touches, `nativeTouch` :172) |
| The X11 Display | `x11/TouchInputHandler.java` (:475-497 mode switch, :624 cursor moves): an absolute-pointer entry for the Workspace cursor |
| Terminals | `terminal-view/src/main/java/com/termux/view/TerminalView.java`: one entry point for a synthetic pointer that reuses the mouse paths (`sendMouseEventCode` :2076 when the program reports the mouse, selection start :5218 on drag, the wheel codes :2166 / :2184 for scroll, focus on press). Events are synthesised as `MotionEvent`s with `SOURCE_MOUSE` (obtained and recycled), or called directly, whichever keeps the existing mouse paths the only ones |
| Per-app setting | `x11/X11AppSettings.java:28-30` (`TOUCH_TRACKPAD = "1"`, `TOUCH_TOUCH = "2"`, `TOUCH_DIRECT = "3"`), `X11AppSettingsResolver`, `X11AppPreferencesFragment.java:66,114` (row `x11_app_touch_mode`), `X11DisplayInputPreferencesFragment.java:28` (global `touchMode`, default `"2"` in `X11Defaults.java:30`), `SettingsTree.java:438`, `DisplayFrontAppTouchMode.java` |
| Esc | the leader gate in `TermuxActivity` key dispatch (:31035-31094, `leader/LeaderGate`) sees Esc first; the double-Esc rule lives in `TrackpadExit` |
| Home | `TilingDesktop.placeChanged()` (:2797) sets the mode aside and resumes it |

### Pure policies and tests

- `tiling/desktop/TrackpadRouting` (new): owner of a touch-down from its point and the frames (bar,
  keyboard, outer-edge hold bands, 24 dp gap strips, sheets) else the trackpad.
  `TrackpadRoutingTest` over `LayoutFixtures`, keyboard up and down, landscape rail.
- `tiling/desktop/TrackpadGesture` (new, built from `LinuxTouchPointer`'s tested math): moves with
  acceleration, tap, two-finger tap, double-tap-drag, two-finger scroll, the top-bar hold.
  `TrackpadGestureTest` (port the branch's `LinuxTouchPointerTest` cases).
- `tiling/desktop/CursorTarget` (new): which window and which part (top bar, body) lies under the
  cursor, Floats first; window-local coordinates. `CursorTargetTest`.
- `TrackpadExit` (new): the double-Esc window. `TrackpadExitTest`.
- `LinuxTouchModes` (from the branch): Touch and Direct only, the stored-value mapping.
  `LinuxTouchModesTest`, `X11AppSettingsResolverTest`, `DisplayFrontAppTouchModeTest` updated.

### Memory and performance

One cursor drawable, a few KB. No allocation per move: the cursor moves by `setTranslationX/Y`;
synthetic events come from `MotionEvent.obtain` and are recycled; routing reuses its rects. Pointer
motion to a Linux window is sent at most once per frame (coalesced), not per touch sample. At rest
nothing draws: the cursor is a still view. Baselines: typing and terminal scroll frames unchanged
with the mode off; with it on, a two-finger scroll through `pong-scroll.txt`'s transcript should
match the finger-scroll baseline within noise.

### Acceptance (pong)

1. Turn it on from the bar: the cursor appears, the tool lights, the pill shows. A finger anywhere on
   a terminal moves the cursor, not the text.
2. Tap on a second terminal: it takes focus. Drag: text selects. Two fingers: scrollback scrolls.
   In `htop` or `vim` with the mouse on, clicks reach the program.
3. Over a Wayland app (foot, a GTK app) and over the X11 Display: clicks, drags, right click and
   scroll land at the cursor.
4. Hold on a window's top bar, carry it onto another's centre: a tab group; onto an edge: beside.
5. The bar, the keyboard, an outer-edge hold and a gap drag still work by direct touch.
6. Go Home: no cursor, Home works by touch; back to the Workspace: cursor where it was.
7. Leave by the tool, by `mouse.toggle`, by Esc Esc; restart the launcher: the mode is off.

---

## D. Out of scope, parked

- **The edge hold and swipe-to-switch-pages rework**: after these three waves land (decided
  11-29). The border hold's current glow work (the accent edge filling outward from the finger, the
  three chevrons, the sink) stays and continues on its own track.
- **Navigation mode's momentum swipe** (velocity plus spring instead of the halfway flip, decided
  11-29): its own change, not part of this spec; navigation's settle today is a cubic Bézier
  (`StackMotion`, `TilingDesktopView.java:580`).
- **Status chips' fill glyphs** and the battery glyph (decided 11-29): separate work.
- **Pointer lock and relative pointer for Linux apps** (games, 3D): the Workspace cursor sends
  absolute positions; an app that locks the pointer is not served in this spec.
- **Live pictures for every window** (still all or nothing, the 2026-11-27 ruling stands; window
  pictures are stills).

---

## Decided (2026-11-29)

The developer settled every open question on 2026-11-29, each as recommended:

1. **"New window here" (Split) in Auto** halves a full column, then stacks within it, then opens a
   new column.
2. **No default chord sends a window to Workspace N.** Leader+Shift+Up/Down, the window menu, a mark
   drag into the Switcher and the palette cover it.
3. **Leader+N counts every window, tabs included,** in mark order.
4. **A held joystick repeats:** one step, then one every 300 ms after a 400 ms beat, with a tick
   each time.
5. **Workspace Trackpad mode is always off** when the launcher starts.
6. **A stored per-app or default "Trackpad" reads as Direct.** The mapping happens at read time and
   the stored value is not rewritten.
7. **A double Esc within 400 ms, with the cursor idle, leaves the mode.** A single Esc always goes to
   the app.
8. **The Switcher replaces the Workspace list completely.**

Thumb switcher (decided 2026-11-29, after using the chips Switcher; mockup C "Floating joystick"):

9. **A tap on the four-arrow button still toggles navigation mode,** unchanged.
10. **A quick flick on the button steps at once** with one haptic tick: up the place above, down
    the place below, left and right the previous and next window in this place. No UI opens; at
    most a brief hint naming where you landed, which fades on its own (no continuous animation).
11. **Holding the button (about 250 ms) brings up the joystick at the thumb and floating pills:**
    the places as a short column centred above the thumb (the current one highlighted), the
    current place's windows either side; a nudge steps one pill with a tick and a held direction
    repeats after 0.4 s then every 0.3 s; up and down are places, left and right windows; lifting
    goes to the highlighted place and window; Back or Esc cancels with no change; the pills shift
    as a group near edges and are never clipped; window pills show real pictures when the store
    has them, else a glyph and a short title.
12. **The bar-wide swipe up and the chips column are removed;** the floating pills replace them.
    The picture store and Overview's pictures stay.

One addition from the same round:

- **Extra-keys entries.** "New window here" and the full-width "+" stay on the bar's terminal-row
  tools. They also become entries a user can place on the extra-keys row. Wave 1 picks the
  mechanism after checking the key kinds that row supports: one of the launcher's own keys if such a
  kind exists, else a key that runs the bound leader chord (a keybind macro). Wave 1 records which.
  **Recorded (wave 1):** the row already has a launcher kind: a key can run any registry tool in
  `ExtraKeyEligibility`'s list (the `Band.MULTIPLEX` tools), so the two entries are tool keys, not
  macros: `window.split` (New window here, placed by `AutoPlacement`) and `window.new` (+, a
  full-width column right of the focused one). Both were already eligible; a tool key keeps working
  whatever chord the user binds, which a macro of the leader chord would not.

## Code that contradicts a decision today

- `TerlDefaultBindings.java:72-76` binds leader+1…9 to go to Workspace and leader+Shift+1…9 to send
  to Workspace; the decision makes leader+N windows and leader+Shift+N Workspaces (wave A).
- `TilingStack.setLayout` (:653) splits tab groups into columns when a Workspace goes to Scrolling
  ("Scrolling has no tabs"), and tab strips are built only for Dwindle tiles (`DwindleTree.TabStrip`);
  Auto keeps tab groups in the scrolling row (wave A).
- The bar's mouse tool does nothing for Linux windows (`TilingWindowContent.toggleMouseMode` returns
  false; only `DisplayContent` overrides it), and Wayland windows have no input mode at all on
  `v2-redesign` (`LinuxWindowsController.onTouch` always sends raw touches); the per-window modes
  live on the unmerged `fix/x11-touch-herdr` (wave C).
- The first spec's Settings "new-window layout" row and launcherctl's "set a Workspace's layout"
  were never built; they are dropped, not retired.
- The glossary listed "switcher" under Overview's _Avoid_; the Switcher is now its own thing (glossary
  updated in this commit).
