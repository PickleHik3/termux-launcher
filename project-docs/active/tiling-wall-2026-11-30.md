# The tiling wall: bays, push resize, the window pill and the keyboard pill (2026-11-30)

Decided by the developer on 2026-11-30: first in a design session over a canvas of mock-ups ("Terl
window chrome", pages "Window chrome" and "Tiling wall",
<https://claude.ai/artifact/5777efMk6Df4vri2QWgTHL>, private to the developer), then in a grilling
session the same day that settled the open points. This file is the decision record; where the
canvas and this file differ, this file wins. Decision: [ADR 0048](../../docs/adr/0048-a-workspace-is-a-row-of-bays.md).
Built on `feat/tiling-wall` (2026-11-30); see "As built" at the end. Owed: a pong round
(`project-docs/device-checks.md`).

Scope: the Terl tiling desktop only (`terl.desktop`; `tiling/`, `tiling/desktop/`, `controlbar/`).
The legacy pane tree and wall are untouched.

Lines are **Decided** unless marked **Proposed** (drawn or suggested, not objected to, not asked)
or listed under Open. Words (**bay**, **window pill**, **keyboard pill**, **kept down**, **Tab
group**, **stack**, **Workspace**) are the glossary's.

## What this overrules

The developer, asked whether the pill and the new layout replace the decisions of 2026-11-29:
"yes this decisions overrule what's in the repo."

- [ADR 0045](../../docs/adr/0045-auto-is-the-one-layout.md) §1 ("one layout, Auto": a sideways row
  of columns, two windows stackable in a column) and its consequence that `AutoPlacement` owns
  new-window placement with the halve, stack, new-column rule. §2 (where a dropped window goes) and
  Tab groups stand.
- [`terl-window-header-2026-11-29.md`](terl-window-header-2026-11-29.md): the 56 dp header with its
  grip and three glass buttons.
- [ADR 0038](../../docs/adr/0038-one-control-bar.md) §2 where it says windows carry no handles: the
  gap between windows shows a thin handle at rest.
- [`control-bar-refinement-2026-11-29.md`](control-bar-refinement-2026-11-29.md) for the Workspace
  bar's contents and its two-row form. Its material rules stand.

## The principle

In the developer's words: no duplicated controls. Navigation belongs to the bar and the keys;
tiling belongs to the gaps between windows and to the window pill. Actions done often are one touch
away; the next set appears only after a deliberate move (the finger leaves the keyboard and reaches
for the pill).

## The layout

A Workspace is a row of bays. On a phone the view rests on exactly one bay.

**The new-window loop.** In a bay:

1. The first window fills the bay.
2. The second splits it into two rows, top and bottom.
3. The third splits the bottom row side by side: a T. Always, whatever the font size.
4. The fourth opens a new bay immediately to the right, and the loop starts again there.

- Fill order is fixed: top, bottom left, bottom right, whichever window has focus.
- **A bay wider than tall turns the loop on its side**: left and right first, then the right one
  splits top and bottom. Rotating the phone turns a T into that shape and back, keeping the order.
- Splitting stays, because a launcher holds small dashboards (a clock, a calendar) beside the one
  window used for real work. The manual keys stay: split side by side, split stacked, new bay to
  the right, new bay to the left.
- A manual split may go past three windows in a bay, down to a minimum pane size (about 20 columns
  by 6 rows, Proposed); a split that would go below it is refused. The loop alone never passes
  three.
- **Closing a window**: its neighbour takes the space and nothing else moves. Closing a bottom pane
  of a T widens the other bottom pane; closing the top lets the bottom row grow upward. A bay of
  two can therefore be two rows or two columns. The next new window fills the bay back to three. An
  empty bay goes away (Proposed).
- Linux app windows are unchanged: one pane each, with their own DPI slider, as today.

**Wide views.** A view shows as many whole bays as fit, each at least about 480 dp wide
(Proposed number): one on a landscape phone, two on a tablet, three on the Surface. The row still
moves one bay at a time. Maximize gives one window the whole view.

## Resizing

**Trade first (2026-12-22, ADR 0069).** A border inside a part of a bay (but, since 2026-12-28, one
between side-by-side panes as wide together as the bay, which pushes), and every border while the
Workspace's **Fit panes** is on (the default), moves space from one side to the other: nothing is
hidden, and each pane keeps a least size. The rest of this section is a border that pushes, with
Fit panes off.

**Push, never shrink, on all four sides.** Dragging the edge between windows changes one window:
the one behind the finger's first movement. Its far edge is the anchor and stays pinned to the
view for the whole drag, so the drag never changes which window it is working on.

- **Outward from home** the anchored window grows. Its bay-mates keep their size: their terminal
  grid or Linux surface is not resized; they slide and are clipped at the bay's edge.
- **Back to home** undoes the push.
- **Past home** the anchored window becomes smaller than its tiled size and its neighbours grow to
  fill. Here, and only here, the neighbours are resized.
- **Home moves.** Home is wherever nothing is pushed. After a shrink past home, the new position is
  that edge's home. A double tap on a handle undoes pushes; it does not return to the even split
  (Window size does that).
- **Pushed windows stay in their own bay.** They tuck under the bay's edge and never show in the
  neighbouring bay. Sizes in a bay may add up to more than the bay, never less: there is no hole.
- A gap pushed under the bay's edge has no handle and takes no finger (`Windows.Placed.clip`).
- A pushed window keeps at least 28 dp visible so it can be tapped (Proposed).
- Focusing a pushed window brings it fully into view at its own size and pushes the previously
  focused one off the opposite side (Proposed; today's behaviour sideways).

**Handles.** Between windows sits the thinnest possible pill as a grab handle.

| State | Size |
|---|---|
| Rest | 2 x 32 dp, in the gap, 44 dp touch area |
| Touched or dragged | 4 x 40 dp, the focus colour; white when a drag comes back to home |

A gap has one handle, on the middle of what shows of it, however many panes stand along it: all of
the gap moves together (the developer, 2026-12-28). A finger anywhere along the gap lights the
handle where it stands, over 120 ms, and it dims over 180 ms when let go.
During a drag the handles of every other gap stay, on their own gaps. The gap starts from where it stood: the
finger's touch slop is not travel.

## Navigation

By the layout's shape, never by current sizes, so resizing cannot change where a key goes. A window
pushed off an edge is still "the one on the right"; moving to it brings it in.

- Left and right move to the neighbour inside the bay; at the bay's edge they go to the next bay.
- Up and down move inside the bay; at the top or bottom they go to the Workspace above or below.
  Home is the top row, as today.
- Where a move has two candidates (down from the top of a T, or entering a bay from the side), it
  goes to the window focused last in that bay; on a first visit, the top one from the side and the
  bottom left one going down.

The Navigator map (the joystick's panel) draws one row per Workspace and one tile per bay, each
tile showing the bay's real shape. Every pane in the map has the same corner radius and the map
shows no handles.

## The window pill

Every window, terminal and Linux alike, loses its top bar and gets a window pill centred on its
top border.

| State | Form |
|---|---|
| Rest | 44 x 5 dp, 44 dp tall touch area; the focus colour on the focused window, dim on the others |
| Expanded (after a tap) | a capsule about 40 dp tall with three glyphs and a chevron |
| Pressed | the glyph under the finger grows about 1.3x and gets a filled disc; red for close |
| Slid over | sliding hands the disc to the neighbouring glyph; lifting acts; sliding off cancels |
| Settling | about 2.6 s after the last touch it returns to the rest pill |

- The controls are glyphs, not coloured dots, in this order left to right: minimize, maximize,
  close.
- Dragging the pill picks the window up, to reposition or group it. Today pick-up is a hold on the
  header's grip.
- **The window menu** opens from the chevron in the expanded pill. It is a short list of what
  dragging cannot do, not the long sheet. First is Window size, four tiles: a third, half, two
  thirds, full. Then Split (side by side, stacked), Send to Workspace, Float above tiles,
  Rename (the list after Window size is Proposed). Moving and grouping are not in it: the pill drag
  does them.
- A "display only" window that directional moves skip was raised and left out for now.

**Tab groups** show a tab bar on the window's top border in place of the pill (design A on the
"Tab group designs" board). It rides on the border, so it takes no rows from the window. It shrinks
like a browser's tab bar: every tab shows icon and name while they fit; past that the shown tab
keeps its name and the others shrink to icons. A tap on another tab switches to it. A tap on the
shown tab opens minimize, maximize, close and the chevron (Proposed; not asked).

## The keyboard

- **The keyboard pill.** The launcher keyboard carries a pill on its own top border, not on the
  bar. Swipe it down to hide the keyboard, up to show it, whatever the number of windows. With the
  keyboard down, its top edge peeks at the bottom of the screen so the pill stays reachable. The
  Keyboard tool leaves the Workspace bar.
- **Tapping a terminal raises the keyboard**, as today.
- **Kept down** is replaced (2026-12-03) by the keyboard model,
  [`keyboard-model-2026-12-03.md`](keyboard-model-2026-12-03.md): whoever raised the keyboard lowers
  it; a keyboard the user put away is away for now, and a terminal tap brings it back. The keyboard
  is still one for the whole Workspace area, across windows, bays and Workspaces.
- **Keyboard up: windows keep their places and only resize.** Nothing swaps places.
  - The top window focused: it grows downward and the bottom row becomes a strip along the bottom.
  - A bottom window focused: the top window becomes a strip along the top; the focused window
    widens and its neighbour stays on its own side as a sliver.
  - Tapping a strip or sliver gives that window the room.
  - Only the focused window changes its real size. The others are covered, not resized, so nothing
    in them redraws (Proposed). Strip 60 dp, sliver 44 dp in the mock (Proposed).

Rules this must respect: every path that shows the system IME calls
`TermuxActivity.onSystemImeRequested()` first; one owner per two-phase number
([`motion-invariants-2026-10-30.md`](motion-invariants-2026-10-30.md)); no gate without a fail-safe.

## The Workspace bar

- One row. `ControlBarPlacement` stays the one owner of its thickness.
- Left to right: the Workspace chip; a row of miniature bays, each drawn in its real shape with the
  focused window lit, in place of today's per-window marks; New window; Navigation; Search. Mouse
  mode joins them while a Linux window has focus.
- The miniatures start right after the chip and run left to right.
- No battery in the Workspace bar: the Android status bar already shows it. The other readings
  leave it too (Proposed).
- ADR 0038's gestures carry over to the miniatures: sliding along them moves between bays, a hold
  opens Overview (Proposed).
- **Landscape and wide views**: a landscape phone uses the side rail with the same tools stacked; a
  wide view keeps the bottom bar.

## What the code has today

From a read-only review of `v2-redesign` at `5159276b8` by a Sonnet agent on 2026-11-30. Its
findings were not re-verified line by line; paths are under `app/src/main/java/com/termux/app/`.

| Part | Verdict | Why |
|---|---|---|
| The loop and the T | Rework | A Workspace is `TileGroup` columns with at most two windows stacked (`TilingStack.MAX_STACKED`). A T has no shape there. The layout is a pure function (`ScrollingLayoutPolicy.layout` behind `ScrollingColumns.sync`), so the change stays in the tiling package and its consumers. |
| Push on all four sides | Rework | A gap drag to the right already translates the columns beyond it without resizing (`resizeFromGap`, `GapPreview.columnGap`). Left shrinks the left column; a stack gap shrinks the neighbour; nothing clips vertically. |
| Anchor and home | Rework | Only presets and double-tap snap exist. The pushed amount is new saved state. |
| Focus brings a pushed window in | Small | `focusWindow` already scrolls a column fully into view at its own width. |
| Pushed windows stay in their bay | Rework | `TilingDesktopView.Page` has one viewport clip over one strip. Each bay needs its own clip. |
| Navigation by shape | Small | `TilingStack.sideways` and `vertical` are already by order, and up or down already reaches the next Workspace. The two-candidate rule and `ThumbSteps` are new. |
| Window pill and tab bar | Rework | One component draws every header (`TilingTabStrip`, `TabStripLayout`), so the swap is contained and the top inset returns its rows to the terminal. The pill overlaps the stack-gap and border-hold zones (`TilingInput.zoneAt`) and must stay a Trackpad target (ADR 0046). |
| Keyboard pill | Small | The swipe exists on the legacy wall (`wall/BorderDrag`, `wall/KeyboardReveal`) and its pure policies can be reused. Nothing in `tiling/` has it. |
| Focused window gets the room | Medium | Today the desktop view is laid above the bar, so a rising keyboard resizes every window. `MaximisedLayout` is a starting point. |
| Workspace bar | Exists | Tools and marks are data (`ControlBarRows`). |

Risks:

- **Memory and drawing.** A partly visible window counts as hot (`WindowResidency`), so pushed
  windows cost as much as visible ones. Whether a clipped Linux window keeps committing frames was
  inferred, not read. Read [`docs/agents/performance.md`](../../docs/agents/performance.md) first.
- **Per-bay clips** add live-backdrop carriers; measure on pong.
- **Saved layouts** change form.
- **Terl is off by default** in the code; the review did not check the developer's daily build.

## Build order

Proposed.

1. The window pill and the tab bar on the border.
2. The keyboard pill, kept down, and the focused window getting the room.
3. Push both ways with the anchor and home, sideways only.
4. Bays, the loop and the T, per-bay clipping, pushing up and down, wide views.

## Open

- How minimize, maximize and close are reached on a Tab group's tab bar (a tap on the shown tab is
  proposed).
- The numbers marked Proposed: the minimum pane size, the 480 dp bay width, strip and sliver sizes.
- Which hit zone wins where the window pill, a stack gap and the border hold overlap.

## Also on the canvas, not part of this spec

The app drawer's merged search and Apps/Categories bar (with a keyboard-up board) and the
Navigator's glass panel are drawn on the "Window chrome" page. They belong to their own specs.

## As built (2026-11-30, `feat/tiling-wall`)

All four steps of the build order, in one branch. Where the build had to choose:

- **The pill and the tab bar** are drawn inside the window's frame along its top edge (a frame
  clips to its outline), not straddling the border. The pill's resting touch area is 96 x 22 dp
  inside the window (half of the 44 dp tall area); the tab bar is a 26 dp band, 3 dp below the
  border, and takes no rows. Since #496 a tap on the pill (or on a tab group's shown tab) opens the
  **window card** directly, no capsule of glyphs first: the name with Rename and Close; Tiled,
  Maximised, Floating and Full screen as four tiles, one lit; Split beside, Split below, Minimise,
  Pin to all (a Linux app adds Scale); Send to, a chip per Workspace (its own dimmed), Home and
  New. The card has no Window size row: a third, a half and two thirds are the gaps' handles and
  the width keys. Tab with and Stack into column were never offered by the card's rows and stay
  with the pill's drag (drop on a window's centre or side). Edit look is gone from it.
- **Bays** replace the column model (`Bays`, `PushPreview`; `AutoPlacement`, `GapPreview` and the
  column ops are gone). The tree is kept in its portrait form and turned when a bay is wider than
  tall. A bay of two left by closing the top window is two columns; the next window becomes its
  top again. A bay of two rows left by closing a bottom pane takes the next window bottom right.
  The least pane for a manual split is 20 columns by 6 rows of the active terminal's cell.
- **Push.** A gap's touch strip stays 24 dp (round 3) rather than 44 dp, so a tap near a window's
  edge stays the window's. The 28 dp kept in view, the 480 dp bay and the handle sizes are as
  proposed.
- **Keys.** Narrower, wider, shorter and taller push the focused window's own edge by a tenth of
  the bay; the width keys step Window size (a third, a half, two thirds); full width maximises;
  centre does nothing (the view rests on bays); move left and right swap with the neighbour by
  shape; New window runs the loop; New window left opens a bay to the left. No key opens a bay to
  the right yet.
- **Drops** (ADR 0045 §2): on a window's side its pane splits; in the gap between bays a new bay.
- **Keyboard up.** The layout is worked out for the room with the keyboard down (remembered per
  width); the focused window takes what the keyboard leaves, the others are moved and clipped
  (`KeyboardRoom`). The keyboard does not peek: its pill stands in the bar's bottom gap, on the
  keyboard's top border while it is up and above Android's navigation while it is down.
  The two swipes did compete (emulator: a swipe up on a pill in the bar's margin went home), so
  with the keyboard down a Workspace's row keeps 18 dp more under it and the whole pill stands
  there. Over the keyboard the bar keeps only its margin, with the pill centred on it. Pong owed.
- **Fold into tabs** (#487). _History: since 2026-12-16 the switch is "Fold panes into tabs", off
  by default, and folds with the keyboard up or down into 28 dp capsules above the Dock; see
  `dock-folders-workspace-view-2026-12-16.md` and the glossary's Folded tabs. What follows is the
  keyboard-only fold it replaced._ Settings › Workspace › Fold windows into tabs: on (the default), or
  off, which minimises nothing and scales every window's top and bottom so the whole tiling ends at
  the keyboard's top (real resizes; the cover above is reached only by one window). Folded, the focused window takes the whole room
  above a 36 dp row of tabs just above the dock; every other window is one tab, numbered by its
  place in the Workspace, hidden at its own size so its content neither resizes nor restarts. A
  tap on a tab focuses its window and the fold is worked out again. `KeyboardFold` decides it at
  every render from the keyboard-down layout and stores nothing, so the keyboard closing gives
  back the tiling exactly. One window, or a maximised one, keeps today's room. A tab group folds
  as its shown window. Pong owed.
- **The bar.** One row on a Workspace: chip, miniatures (each bay at its aspect, 32 dp tall; since
  #486 a **window pip** per window instead, each drawing the whole tiling with its own tile filled), New
  window, Mouse mode for a Linux window, Navigation, Search. A Workspace's bar shows no readings.
  Not built: a hold on the miniatures opening Overview (it still opens the window's menu and
  carries it). ADR 0046 put Mouse mode on every Workspace; this spec's "while a Linux window has
  focus" wins.
- **Overview and the Switcher** take the bay as their unit: a card draws its bays; the Switcher
  steps bay to bay and each pill is the bay's tile.

- **A later drag continues a push.** Dragging a gap's handle again after a push carries on with the pushed window whichever way the finger first moves: it undoes the push, reaches home, then shrinks that window as one long drag does (`Bays.beginDrag`). A gap with no push still follows the finger's first movement.
