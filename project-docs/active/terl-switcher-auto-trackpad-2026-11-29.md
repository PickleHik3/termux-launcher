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
- **The tab strip.** The window's thin name strip (`NameStripPolicy`) becomes, for a tab group, the
  existing glass tab strip (`TilingTabStrip`): a tab per window, icon and short name, the shown one
  lit with the accent underline; too many tabs show icons only, then scroll (`TabStripFit`). One
  group never shows both a name strip and a tab strip.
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
- **Density and font scale:** tab labels single line, ellipsized, icons-only fallback (`TabStripFit`).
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
  rects for centre and edge; `TabStripFitTest` unchanged.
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

- **Opening it.** A swipe up from the control bar (anywhere on it, every place, Home included) opens
  the **Switcher**, replacing today's Workspace list (`controlbar/WorkspaceList`). **Decided.**
- **Where it stands.** No sheet, no background card: only the chips, floating over the place you are
  in. It pops up **where the finger landed**: its horizontal centre is the finger's x at the moment
  the swipe passed the slop, clamped so the chips keep the side gutter; it stands just above the
  finger, never pinned to the bar's left. In the landscape rail it opens beside the rail at the
  finger's y. **Decided.**
- **What it shows.** One rounded-rectangle **chip** per place: Home at the top, then each Workspace
  by number, then the waiting empty one (a dashed outline with +). A chip shows its windows inside,
  as the Overview's rows do: each window a small card in its place in the Workspace's row (columns
  side by side, stacked windows top over bottom, a tab group as its shown tab with a tab mark),
  carrying its **window picture** (below) or, until it has one, the schematic Overview card. Home's
  chip shows its page dots and the pinned apps' icons. The Workspace's number and its main window's
  icon sit at the chip's left. **Decided** (chips like the Overview); the content details are this
  spec's.
- **One continuous gesture.** The finger that opened it keeps going. **Decided.**
  - **Vertical picks a place.** Each 32 dp of vertical travel from where the Switcher opened is one
    step: up to the place above, down to the place below. The picked chip grows slightly and its
    border glows; the chips scroll to keep it whole on screen.
  - **Sideways picks a window, only after a vertical move.** Until the finger has made one vertical
    step (or the Switcher was opened by a swipe that itself travelled one step past the slop),
    sideways movement is ignored, so the opening swipe's drift never picks a window. Once unlocked,
    each 32 dp sideways steps one window in the picked chip's row (mark order), lighting that
    window's border. A later vertical step picks another place and resets the window to that
    place's focused one.
  - **Lift to go.** Lifting goes to the picked place and window. Lifting without a step goes nowhere
    (the place you are in was picked from the start).
  - **Each step** gives a light haptic tick (`haptics/Haptics.tick`, the clock-tick constant).
  - **Cancel:** sliding back down onto the bar and lifting there, or Back, closes it without going.
- **Carrying a window.** Dragging a mark up out of the bar (today: into the Workspace list) opens the
  Switcher in carry mode: the same steps pick a place and a slot; lifting moves the window there
  (after the picked window). This keeps the first spec's "dragging a mark up moves the window to
  another Workspace".
- **The joystick.** The bar's navigation-mode button (the four-arrow cluster) also works as a
  joystick: press and drag from it and the Switcher opens anchored on the button; deflecting the
  finger 16 dp past the button's centre in a direction takes one step that way (up and down a place,
  left and right a window, with no unlock needed: the button is a deliberate start), with a haptic
  tick per step; returning within 8 dp of the centre re-arms; lifting goes. A plain tap still
  toggles navigation mode. **Decided** (joystick, tick per step); thresholds and repeat are this
  spec's (Open question 4).
- **Window pictures, in the Switcher and in Overview.** **Decided:** real pictures, taken when you
  leave a window, scaled down, in a bounded store; not live for every window.
  - Taken when focus leaves a window (another window focused, another place shown, the launcher
    left for an Android app), deferred to the next rest after the move (never on a gesture frame).
  - Also taken for the windows on screen when the Switcher or Overview opens, one window per frame
    after the opening frame, so the place you are in is current.
  - Each card wears a **border** (the card's rim) that glows in the accent colour for the focused
    window and for the window under the finger (or picked by the gesture); otherwise a hairline.
  - A window that has none yet (just opened, evicted, after a restart) shows the schematic card it
    shows today; a picture never blocks the card.
- **Overview** draws the same cards: one card renderer for both (below), so Overview's windows show
  their pictures too.

### States and their reverse

| In | Out | How it shows |
|---|---|---|
| Swipe up on the bar opens the Switcher | lift (goes), lift on the bar or Back (stays) | the chips; the picked chip and window glow |
| Sideways locked | one vertical step unlocks | the window border lights only after unlock |
| Carry mode (a mark dragged up) | lift on a chip (moves) or on the bar (cancels) | the carried window's card under the finger |
| Joystick | lift | the same chips, anchored on the button |

### Surfaces

- **Keyboard up:** the one-row bar rides on the keyboard; the Switcher opens above it, so with the
  keyboard up it has less height and scrolls its chips. It never moves the keyboard.
- **Landscape rail:** opens beside the rail; vertical still picks places, sideways windows.
- **One window and many:** a chip's cards share the chip's width in the row's proportions, at least
  12 dp each; past that the row shows the cards around the focused one and a count.
- **Many Workspaces:** chips scroll; the step size is constant, so the finger never has to reach a
  chip.
- **Themes:** chips wear the sheets' Look through the glass service (ADR 0021/0029/0031): **one
  panel registration for the whole Switcher**, its outline the union of the chips' rounded
  rectangles, so any number of chips costs one Live slot (`GlassRegistry.LIVE_SLOTS = 8`). If the
  glass service cannot outline a panel by a path, the fallback is the Snapshot kind per chip, never
  a Live slot per chip.
- **Density and font scale:** a chip holds no text but the Workspace number (single line).
- **Under the Terminal launcher mode:** no Home chip.
- **Editions:** none.

### Code seams

| Change | Lands in |
|---|---|
| The gesture | `controlbar/BarGesture.java` (SLIDE_UP opens the Switcher; the 250 ms quick-swipe rule `releaseChooses` stays), `controlbar/ControlBarView.java:1156-1212` |
| Switcher replaces the Workspace list | `controlbar/WorkspaceList.java`, `WorkspaceListView.java`, `WorkspaceListRows.java` become `controlbar/Switcher`, `SwitcherView`; `SwitcherView` joins `WindowLayer.SHEETS` through `WindowLayers.add` (as `WorkspaceList.java:152` does) |
| Joystick | `controlbar/ControlBar.java:913` (navigation tool: tap toggles, drag opens the Switcher as joystick) |
| One card renderer | the window tile built in `overview/StackOverviewView.java:558-600` (glass face, accent ring, `CardView` mark, icon, name) moves to one class, `overview/WindowCard` (a view: face, picture or schematic, border glow), used by `StackOverviewView` and `SwitcherView`. `CardView` gains the picture route; it stays the only code that draws a window card. No second renderer. |
| Pictures | `tiling/desktop/WindowPictureStore` (new, the budget below); capture hooks at `TilingDesktop.focusChanged()` (:2792) and `placeChanged()` (:2797), deferred to rest by `StackMotion`'s settle; terminal content drawn from its `TerminalView` into a reused bitmap at the store's scale; Linux windows through `TextureView.getBitmap(w, h)` at that scale (as `LinuxWindowsController.pictureOf` :738 does at half today) |
| Trim | `TermuxActivity.onTrimMemory` and `ChromePolicy` gain the store's lines |
| Haptics | `Haptics.tick` for every step (the bar's direct `performHapticFeedback` calls at `ControlBarView.java:1169`, `:1198` move to it too, so the bar has one tick) |

### Pure policies and tests

- `controlbar/SwitcherGesture` (new): steps from travel, the vertical-before-sideways unlock, the
  cancel band over the bar, the reset on a vertical step, carry mode's slot. `SwitcherGestureTest`.
- `controlbar/SwitcherAnchor` (new): where the chips stand from the finger, the gutters, the rail
  and the keyboard-up height. `SwitcherAnchorTest` over pong's portrait, landscape rail and
  keyboard-up fixtures (`place/LayoutFixtures`).
- `controlbar/JoystickSteps` (new): deflection, re-arm, repeat. `JoystickStepsTest`.
- `WindowPictureStore` budget: `WindowPictureStoreTest` asserts the constants, eviction order,
  trim levels and that a closed window's picture is dropped.
- `overview/CardGeometry` gains the picture rect; `CardGeometryTest`. A parity test that
  `StackOverviewView` and `SwitcherView` build their cards through `WindowCard` (a source scan, as
  the other source-rule tests do).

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

1. Swipe up from the bar's right end: the chips open above the finger's x, not at the bar's left.
2. Without lifting: up two steps (two ticks), then sideways one step (one tick), lift: lands on that
   window. Sideways before any vertical step does nothing.
3. Open and lift without moving: nothing changes. Slide back to the bar and lift: closes.
4. Drag from the four-arrow button: joystick steps with ticks; a tap still enters navigation mode.
5. Visit three windows, open Overview and the Switcher: real pictures with the focused one's
   border lit; a just-opened window shows its schematic card.
6. Drag a mark up into the Switcher and lift on Workspace 2's chip: the window moves there.
7. Keyboard up; landscape rail; light, dark, black; idle PSS after visiting eight windows against the
   budget; frames at rest with the Switcher closed.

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

## Open questions

Only what the decisions leave open. Each has a recommendation first.

1. **What "New window here" (Split) does in Auto.** *Recommended:* the three-step rule above (halve a
   full column, then stack, then a new column). *Alternative:* always a half column beside. Gain of
   the rule: two windows fill the screen at once and a third stacks without scrolling; loss: Split
   means three things depending on what is focused. Gain of always beside: one predictable result;
   loss: a third window always scrolls off screen and stacking needs a drag or leader+[.
2. **Where "send to Workspace N" goes, now leader+Shift+N switches Workspace.** *Recommended:* no
   default chord; leader+Shift+Up/Down already sends the window to the Workspace above or below, and
   the window menu, a mark drag into the Switcher and the palette keep "Move to Workspace N".
   *Alternative:* leader+Ctrl+Shift+N. Gain of none: no chord a hardware keyboard turns into Android's
   or an app's; loss: sending far away takes several presses or a drag. Gain of the chord: one press;
   loss: a four-key chord that, under the Ctrl+Alt leader, is Ctrl+Alt+Shift+N, which some Linux apps
   use.
3. **Whether leader+N counts tabs and stacked windows.** *Recommended:* yes, every window in mark
   order, so leader+N always matches the Nth mark you see. *Alternative:* count tiles (a tab group
   or column is one). Gain of every window: what you see is what you press, hidden tabs reachable in
   one chord; loss: numbers shift when a window joins a group. Gain of tiles: numbers follow the
   layout's columns; loss: a hidden tab needs a second key.
4. **The joystick held past a step.** *Recommended:* a held deflection repeats one step every 300 ms
   after a 400 ms beat, with a tick each. *Alternative:* one step per deflection only. Gain of repeat:
   crossing many Workspaces without pumping; loss: an overshoot is easy if the finger rests deflected.
   Gain of single steps: every step is chosen; loss: long trips need many flicks.
5. **Trackpad mode at launcher start.** *Recommended:* off, always. *Alternative:* restored as it was.
   Gain of off: a restart (update, crash) never leaves a user facing a cursor they did not expect on
   the home screen; loss: a user who lives in the mode turns it on after every restart. Gain of
   restored: no re-toggling; loss: a crash loop or a handed-over phone opens into a cursor.
6. **What a stored per-app or default "Trackpad" (`touch_mode` / `touchMode` = `"1"`) becomes.**
   *Recommended:* read as **Direct**, without rewriting the stored value (a read-time mapping, so a
   downgrade keeps it). *Alternative:* read as Touch. Gain of Direct: the app keeps getting pointer
   events, as it did, so apps that ignore touch still work; loss: a user who chose Trackpad for its
   precision now taps under the finger, and must turn on the Workspace mode for the cursor. Gain of
   Touch: the default everyone else has; loss: pointer-only apps may stop answering.
7. **How Esc leaves the mode.** *Recommended:* a double Esc within 400 ms while the cursor is idle,
   with single Esc always going to the app. *Alternative:* single Esc leaves the mode and is not
   delivered. Gain of the double: terminals and apps keep their Esc (vim needs it constantly); loss:
   a less obvious way out. Gain of the single: the obvious key does it; loss: every Esc meant for vim
   or a dialog turns the mode off instead.
8. **Whether the Switcher replaces the Workspace list completely.** *Recommended:* yes; the slide up,
   the mark drag up and leader+Tab's Overview cover what the list did. *Alternative:* keep the list
   behind a setting. Gain of replacing: one way to move between places, one code path; loss: users
   who liked the list's names lose its text rows (chips show only number and icon).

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
