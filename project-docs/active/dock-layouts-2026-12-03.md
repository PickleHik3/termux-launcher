# Dock layouts: the extra keys join the Dock as buttons (2026-12-03)

Decided by the developer on 2026-12-03 in a grilling session (eight rounds of questions, then a
closing summary they confirmed). This file is the decision record. Decision:
[ADR 0051](../../docs/adr/0051-the-dock-is-three-layouts-of-buttons.md). Nothing here is built.

Scope: the Terl desktop only (`terl.desktop`; `controlbar/`, `terminal/extrakeys/`, the settings
registry, the bar's wiring in `TermuxActivity`). The v1 dock and its extra-keys bar are untouched.

Lines are **Decided** unless marked **Proposed** (suggested by the agent, not asked) or listed under
Open. Words (**Dock**, **Dock layout**, **Dock button**, **block**, **Dock editor**, **Start in**,
**Quick reply**, **Workspace**, **app deck**) are the glossary's.

## The principle

The developer: "this would take the responsibility off our shoulders to decide what gets shown in
each screen, we just ship sane defaults and users change it as they need." And of the editor: "we
may as well go all out and leave nothing out."

So the Dock stops being a fixed set of tools with a separate strip of keys under it. It becomes
three arrangements the user owns. What ships looks exactly like today's Dock; everything beyond
that is the user's doing.

## What this overrules

- [ADR 0038](../../docs/adr/0038-one-control-bar.md), consequence "the extra-keys row remains an
  option for people typing with the phone's own keyboard", and the same line in
  [`tiling-desktop-2026-11-27.md`](tiling-desktop-2026-11-27.md): under Terl the separate strip
  (`terl.extra_keys`) retires. Keys are Dock buttons.
- The **Quick reply**'s way in: a slide up anywhere on the Dock no longer opens it. It opens from a
  slide up on an app icon that shows a notification, which `home.quick_reply_swipe` already
  describes. The developer: "slide up anywhere on the dock must be removed and must be localized to
  app icons with notification showing."
- `TerlUpgradeFates`, which drops **Start in** ("Terl opens on Home"): Start in returns under Terl
  with two values.
- [`extra-keys-bar-and-nav-dot-2026-11-13.md`](extra-keys-bar-and-nav-dot-2026-11-13.md): key sets
  per target stored in `termux.properties`, and the Home pill. Under Terl the three Dock layouts
  replace the targets and the settings store replaces the file.
- [`tiling-desktop-2026-11-27.md`](tiling-desktop-2026-11-27.md), edit mode's cards: the Control
  bar card's "Tools per context (Home, terminal, Linux app), dragged to reorder" and the Keyboard
  card's "extra-keys row", and [`terl-decisions-2026-11-28.md`](terl-decisions-2026-11-28.md) where
  the Keyboard card holds the extra-keys toggle and Edit keys. Both become one door to the **Dock
  editor**.
- [`control-bar-refinement-2026-11-29.md`](control-bar-refinement-2026-11-29.md), "Workspace bar"
  and "Keyboard up": its two-row Workspace bar was already overruled by
  [`tiling-wall-2026-11-30.md`](tiling-wall-2026-11-30.md) ("One row"). A Workspace's Dock is one
  52 dp row in both keyboard states today, by design. This spec starts from that.

It builds on [ADR 0049](../../docs/adr/0049-one-item-model.md) and does not change it: the pinned
apps stay one order of `LauncherItem`s.

## The model

### Buttons and blocks

Everything on the Dock is one of two kinds of thing, and both are placed, moved and removed the
same way.

A **Dock button** does one thing on a tap:

| Kind | What a tap does |
|---|---|
| Key | Sends a key or a combination (Esc, Tab, Ctrl+C, F5) to the window in front |
| Modifier | Ctrl, Alt, Shift, Fn: arms for the next key |
| Text | Types text into the window in front, with or without Enter. A "command" button is text plus Enter, so it runs in the terminal the user is looking at |
| Action | Runs a launcher action: today's tools (keyboard, new terminal, split, window menu, mouse mode, navigation, search) and any other action the command palette and the keyboard's tool keys can run |
| App | Opens an app |
| Text field | Turns the button rows into one line of text typed with the phone's own keyboard; Enter sends the line to the window in front, Back brings the rows back |

No button runs a command out of sight. The developer chose typed text over background runs.

A **block** is a wide thing with its own behaviour:

- **Pinned apps**: the app deck. One shared block: it shows the same pins, pages and folders in
  every layout it is placed in, and pins are managed as they are today.
- **A–Z strip**: rides under the Pinned apps block and is not counted as a row.
- The place chip (the Workspace number with its window dots; on Home, the Home mark), the window
  marks and the readings.
- The search is the Search action button, which can be any width; there is no search-field block.

**Proposed:** an App button is a button, not a pin. It is made in the Dock editor and takes no
part in carries between Home, the drawer and the Dock (ADR 0049).

### Rows, the grid and pages

- A layout is a list of **rows**. Each row is a grid. The user sets how many cells a row has
  ("as dense or sparse as they feel like"); the default is ten, which lines a Dock key up with a key
  of the launcher keyboard. The cell count is per layout. **Proposed:** a range of 6 to 12.
- A button sits in the cell it was dropped on and is one cell wide until the user stretches it.
  Buttons resize one by one, in width. A row's height is one setting per layout; blocks carry their
  own heights.
- Several buttons can be selected and put under one **pill**. A pill is drawn behind them and
  nothing more: "visual pill only, just to have some visual differentiators if needed". Today's two
  tool capsules are two pills.
- Each row carries two marks:
  - **when it shows**: always, keyboard down, or typing;
  - **whether it stays on every page**.
- **Pages.** A sideways swipe on the button rows turns the page; rows marked to stay do not turn.
  There can be any number of pages. **Proposed:** small dots show while a swipe is under way.
- **Limit.** With the keyboard down a layout shows at most four rows; while typing, at most three.
  The A–Z strip is not counted. The editor refuses a change that would pass the limit.

### Nothing changes by itself, and nothing is fixed

- The Dock never rearranges itself for the program running in a terminal. The developer dropped
  that idea: "it's up to the user's choice."
- Every button and block can be moved or removed, the place chip included. A layout with no rows
  shows no Dock. The developer: "nothing is fixed, let users who deliberately removed it get it back
  from where they removed it, that is the dock editor page."
- A button with nothing to act on (a key on Home with no terminal in focus) shows dimmed in its
  place; nothing shifts.

## The three layouts

| Layout | Shows when | Ships as |
|---|---|---|
| **Home** | The Home page is in front, whatever has focus there, a floating terminal included | Today's Home Dock |
| **Terminal** | A terminal window is in front in a Workspace. Assistant windows use it too | Today's Workspace row |
| **Linux apps** | A Linux app, the Display or a full desktop is in front | Linked to Terminal |

- The layout follows the window in front, not the place: a Workspace can hold a terminal beside a
  Linux app.
- **Terminal and Linux apps ship linked**: one arrangement for both. The mouse button works over
  terminals too, so nothing in it is dead. The editor's link splits them (Linux apps starts from a
  copy) and joins them again (it asks first, since Linux apps' own arrangement is dropped).
- On the Home page the Dock is always Home's layout. Keys for a floating terminal are rows the user
  adds to Home's layout and marks "typing".
- Shipped layouts equal today's Dock: no key rows, no change for anyone until they open the editor.
  With the launcher keyboard up there are no keys on the Dock by default; its own Esc, Tab, Ctrl,
  Alt and arrows are enough. The developer: "but users can add it back if they need from the
  editor."

## A button's gestures

- **Keys keep Termux's gestures.** Tap sends the key. A swipe up sends the button's second key.
  Holding repeats the keys that repeat (arrows, Backspace, Delete, Page Up, Page Down) and locks a
  modifier. Hold is not a slot of the user's own.
- **Action buttons and the joystick are exceptions** and keep the gestures they have now: Search's
  slide up raises the A–Z rail, the four-arrow button drives the Switcher, the place chip's slide,
  tap and hold stay.
- A slide up that starts anywhere else on the Dock does nothing. On an app icon that shows a
  notification it opens the Quick reply.
- Ctrl, Alt, Shift and Fn on the Dock share one state with the launcher keyboard and a hardware
  keyboard: Ctrl on the Dock, then `c` on any keyboard, sends Ctrl+C.
- **Proposed:** a button with a second key shows it as a small corner mark, as the keyboard's keys
  do.

## What shows when

| Case | What the Dock does |
|---|---|
| Keyboard down | Rows marked always or keyboard down; at most four |
| Typing, launcher keyboard or the phone's own | Rows marked always or typing; at most three |
| Hardware keyboard | Counts as keyboard down; no special case |
| Landscape on a phone | The same arrangement turned on its side: each row becomes a column beside the rail, in the same order; a column shows what fits and the rest scrolls. A wide button becomes a tall one. The A–Z strip is left out, as now |
| Wide view (two bays or more in landscape) | Rows, as in portrait |
| Hidden Dock (the full-screen handle) | Every row rises and drops together |
| A layout with no rows | No Dock; the terminal has the whole height |
| Use as: Terminal only | No Home layout and no Start in; the Pinned apps block in the Terminal layout is the only app row |
| An Assistant window | The Terminal layout |
| `%word` typed at a prompt | See "App search from the prompt" |

## Start in and the Home button

Some people use Terl the way the developer does: apps on Home, and a Workspace row that is only
about the Workspace. Others liked v1's way: the terminal is the main surface, with the app row and
A–Z under it. Both are served without a mode.

- **Start in** returns under Terl with two values, **Home** (the default) and **Workspace**. The
  Display and the Assistant are windows now, not places, so they are not values.
- The Home button always goes to what is set as home, "like any other launcher". With Start in =
  Workspace that is **Workspace 1**, from anywhere; pressed there, it stays. The Home page is then
  one more page to visit.
- **Terminal first** is not a setting. It is a ready-made arrangement: Start in = Workspace, and a
  Terminal layout whose rows are the Workspace row, the Pinned apps block and the A–Z strip. The
  apps and A–Z fold away while typing (their row is marked keyboard down).
- **Home first** is today's arrangement.
- Both are offered on first run and in the Dock editor. Picking one only sets Start in and a
  layout; nothing stores which was picked.

## App search from the prompt

Another branch (`feat/terl-prefix-search`) shows matching apps in the Dock while the launcher's
input character and a word stand at a prompt, in place of what it calls the tools row, with the
Dock's height unchanged. With rows the user's own, the matches borrow:

1. the Pinned apps block, if the layout is showing one;
2. else the top row that is showing;
3. else, when the layout shows no rows, one row that appears for the search and leaves with it.

Key rows next to the keyboard stay usable during the search. That branch fits the shipped layouts
as it is; the rule matters once a layout has been edited.

## The Dock editor

One screen, replacing the extra-keys editor. Reached from Settings › Dock and from the Dock's card
in edit mode.

- The Dock being arranged is drawn at full size in its real place at the bottom of the screen, so
  the reach and button sizes the user arranges are the ones they get.
- Three pills on top: Home, Terminal, Linux apps, with the link between the last two.
- A keyboard up or down switch shows what each state will show.
- A picker above the Dock offers everything that can be added: keys, text, actions, apps, blocks.
- Natural interactions: add, remove and move buttons and blocks, the ones in place today included
  (the search field, the joystick, the app icons); resize a button; select several and group them
  under a pill; set a row's marks; add a page; set the cells across and the row height.
- **Proposed:** changes apply at once with Undo, as edit mode does (ADR 0040); each layout has a
  Reset; the editor can copy the arrangement in front out as `terl.conf` lines.

## terl.conf

The file stays `~/.config/terl/terl.conf`, plain lines (the developer: "it was decided to be a conf
file, so keep it"). ADR 0041 stands: the settings store is the truth, the file applies once when it
changes, and Terl never writes it.

**Proposed** line form, one line per row:

```
bar.terminal.cells      = 10
bar.terminal.row.1      = chip*2 (keyboard new menu) . . . (navigation search*2)
bar.terminal.row.1.show = always, every page
bar.terminal.row.2      = esc tab ctrl+c . left down up right . enter
bar.terminal.row.2.show = keyboard down
bar.terminal.row.2.page.2 = f1 f2 f3 f4 f5 f6 f7 f8 f9 f10
bar.linux_apps          = follow terminal
bar.button.gs           = type "git status" enter, up: type "git stash" enter, label "gs"
```

`.` is an empty cell, `*n` a width in cells, parentheses a pill, `follow` the reserved word of
ADR 0041.

## Rows × columns and tall items (2026-12-06)

The developer: a tap on an empty cell in edit mode offered nothing, Add hid behind a two-arrow
glyph on a selected item, and an item could not reach down into the next row ("the idea behind
verticality is that users can give 2 rows height to the pinned app icons so the icons will be
bigger"). What is built:

- **What the user sees is a grid of rows × columns.** Columns are the cells across (6–12). Rows
  are **lines**: the Dock card has a Rows stepper beside Cells. Adding a row appends an empty
  one-line row at the bottom (shown always when both keyboard states have room, else with the
  keyboard down); removing one takes only an empty bottom row and refuses otherwise. The row
  limits count lines: four with the keyboard down, three while typing; the A–Z strip still counts
  in neither.
- **In the model a row is a band of lines.** `DockRow` has a height in lines (at least 1); a
  `DockItem` has its line inside its row and its height in lines (at least 1). Show, every page
  and the pages stay on the row, so a tall item never straddles rows that show or turn
  differently. Buttons and the Pinned apps may be tall; the place chip, the marks, the readings
  and the A–Z strip are one line tall.
- **Stretching down joins rows; shrinking splits them.** In edit mode an item stretched past its
  row's bottom joins that row and the next into one band, only when their Show and every page
  match; otherwise the editor refuses with a plain message. Shrinking it back (or removing it)
  splits the band wherever no item on any page crosses between two lines.
- **Heights.** A line is the layout's row height. A band of n lines is n·line + (n−1)·gap and
  never less than its tallest block's own height, so a one-line row holding a block keeps exactly
  today's height. Inside a band the lines share its height evenly, as cells share a row's width
  (a second `DockGrid` across the row; once the rail places the layout it transposes both, so a two-line band is two
  columns wide there). One pure policy, `DockBands`, answers band heights and the Pinned apps'
  icon scale; the measure pass, the placing pass and the editor's stage all read it.
- **The Pinned apps grow with their band.** The deck's targets and icons scale with the band's
  height against a one-line apps row (never smaller than today); apps per page follow from the
  width at that target, still owned by `AppDeckLayout`, and the Most-used page keeps its place.
- **Adding.** A tap on an empty cell in edit mode opens the Add sheet aimed at that cell (row,
  line and column); the item lands there one cell wide, or a block at its minimum width when that
  fits, else the editor refuses. A hold on an empty cell opens quick add's menu aimed the same way,
  and the Dock card's Add opens that menu for the first free cell (see "Quick add (2026-12-07)",
  which replaces the sheet's full list of keys and blocks). Replace on a selected item uses a
  find-and-replace glyph (`ic_ms_find_replace`), not the two arrows.
- **Stored lines.** A row's line is its first line on page 1, as before. Lines below it are
  `bar.<layout>.row.<n>.line.<l>` (and `.page.<p>.line.<l>` for later pages), numbered from 2
  without gaps; a row's height in lines is the highest line any page has. An item more than one
  line tall is written `name*WxH` (`apps*4x2`); a cell under an item from a line above is `.`.
  An old line reads as a one-line row of one-line items, and shipped layouts are unchanged.

Decided while building (2026-12-06, phase 2):

- **Bigger icons.** A Pinned apps block more than one line tall scales by its band against a
  one-line apps row (`DockBands.appsScale(lines, span)`, exactly 1 at one line). The art is
  rendered at that size through the deck's art cache and its budget; a new size drops the old.
- **The rail.** The rail places no layout rows yet (the Dock's layout shows only when the bar is
  not a rail), so there is nothing to transpose; a two-line band becomes two columns wide when the
  rail first places the layout.
- **Dragging a tall item** keeps its height: the line it was held by lands on the line under the
  finger, and a place where its lines would run past the row's last line refuses ("Too tall to
  stand there").
- **One status row.** Home's badge, a Workspace's chip, the marks and the readings stay separate
  blocks (each can be moved, sized or removed; on Home they became one Status item on
  2026-12-07, see "Quick add"), but both bars lay them out by one rule
  (`StatusRun`): each stands by its content and an item whose span starts where the one before
  ends starts one gap after what that one drew; anything else between keeps its room.
- **Even inner padding** is not built: the grid's rows must keep the fixed rows' thickness (one
  owner of the rows' heights), so the status row's height has to change in the fixed rows'
  owner (`ControlBarPlacement.topRowDp`, the same in every place today) and the grid together.

## Quick add (2026-12-07)

The developer: "a long press popup menu for the dock edit, so users can add stuff easily", "I don't
want the first thing users see to be a full wall of buttons", and "like setting up a home screen
with widgets and app icons, but instead we offer the stuff in the Dock". Less is more: few
entries, in thumb reach.

- **Hold on an empty cell** in edit mode opens a short menu anchored at the cell (the Home hold
  menu's physical-surface card); what is picked lands in the held cell. The Dock card's Add glyph
  opens the same menu, placing in the first free cell as before. A hold on an item keeps its
  meaning (with a selection, the item joins it).
  A press on an empty cell that travels sideways past touch slop is the editor's own row swipe: it
  turns that row's pages as a swipe that starts on an item does, and does nothing on a row with one
  page. A vertical swipe from an empty cell does nothing either: the Dock keeps its gestures while
  it is edited (the developer's decision, 2026-12-07).
- **Tap on an empty cell** still opens the one Add sheet aimed at the cell; the sheet's Dock part
  shows the same short list, not the Keys / Modifiers / Actions / Blocks / Custom wall. Its search
  still finds every entry on every page.
- **The short list**, in both: Apps row, App drawer, Search, Status, Extra keys ›, Macro…,
  Custom…. A block that is already in the layout is left out (Apps row, Status).
  - **Extra keys ›** turns the same card (or the sheet's Dock part) into the key list, grouped
    Keys, Modifiers and Actions, with a ‹ Back row at the top. Picking a key places it. No
    second popup. Actions are there too so nothing the old wall offered is lost; App drawer and
    Search are not repeated.
  - **Macro…** opens the key-sequence form (formerly "Combination…").
  - **Custom…** turns the card to two rows, Text and App shortcut (the Text and App forms).
- **Status is one item** (`DockBlock.STATUS`, written `status`, or `status:chip+readings` when some
  pieces are off). Its pieces (the chip, the marks, the readings) are options: a tap on a placed
  Status in edit mode selects it, and its card has a switch per piece (the last one shown stays
  on) and the readings chips while the readings show. The bars draw a Status as its pieces in its
  cells (`StatusPieces.split`): the chip two cells, the readings up to three beside the marks
  (giving up cells before the marks do), the marks the rest; the shipped Home row is one Status
  across the row and draws exactly as the three blocks did.
  - **Older layouts** keep reading: `chip`, `marks` and `readings` stay valid tokens. When Home's
    layout is read, the first run of separate pieces standing cell after cell on one line (one
    line tall, each at most once) becomes one Status over their combined cells, showing those
    pieces, under their pill when they shared one each keeping the width it had
    (`StatusPieces.merged`; the item carries its pieces' widths, written `status:chip.2+marks.2+readings.5*9`). The lines are not
    rewritten until the next save. Pieces apart from each other, a second run, or a layout that
    already holds a Status stay as they are and are still drawn. Loose pieces with no Status
    are offered one by one to add; Status is offered only when none is placed. A Status is never
    narrower than the pieces it shows (two cells each): turning a piece on grows it to the right
    when the cells are free, else the switch is refused. Resizing a Status drops the carried widths
    and the rule above applies.
  - A Workspace's own chip is not status and stays `chip`; its Dock offers it as Status.
- **Apps row** works the same way: its card has an A–Z strip switch (on puts the strip row right
  under the Apps row's row, off takes it away) beside its Width and Height. The A–Z strip is no
  longer offered on its own; a stored strip keeps working wherever it stands, and the switch reads
  on only while a strip sits directly under the Apps row.
- **App drawer and Search** leave the Dock card's tool switches (they are buttons you add now).
  The stored tool lists keep them: the other switches write the list back with them unchanged.

## Moving over from extra keys

- Nothing is imported on its own.
- When the Dock editor finds extra-keys lines in `termux.properties`, it shows a migration prompt:
  those lines are no longer used, with one button that adds them to the Dock (rows, pages, second
  keys and macros become button rows of the Terminal layout).
- Someone who had the strip switched on gets a one-time notice after the update that their extra
  keys moved; it opens the editor. The prompt stays in the editor while the old lines exist.
- The parser for Termux's key syntax (`ExtraKeysInfo`, `ExtraKeysConstants`) is what reads them.

## Open

- **The look.** The developer: "we may need to design proper buttons for the dock." Pill or bare,
  text or glyph, how a second key, an armed and a locked modifier and a dimmed button read, the
  default row height (today's Workspace row is 52 dp, Termux's keys 37.5 dp), the page dots, and
  how dragging, resizing, grouping and the row marks look in the editor. A design canvas comes
  first ("Dock layouts: buttons and the Dock editor", <https://claude.ai/artifact/7Wm1sG6RstxP1Vgm6Tumm7>,
  private to the developer; pages Buttons, On the phone, Editor): two looks for a button (Bare and
  Plates), the layouts at 1 px = 1 dp, and five editor screens. Where the canvas and this file
  differ, this file wins. Nothing is built before the developer has reacted to it.
- The words on screen for the row marks, the pills and the picker's groups.
- What a screen reader is offered for each gesture (the 2026-12-02 rule: an action per gesture).
- What happens to `home.quick_reply_swipe` and `terl.extra_keys` as settings: the first already
  describes the icon swipe; the second has nothing left to switch.
- Whether Start in = Workspace opens a fresh shell in Workspace 1 when it is empty, as v1's Start in
  did.

## For whoever builds it

- The layout is data and its geometry is pure: which rows show for a keyboard state, where each
  cell lands in portrait, on the rail and in a wide view, and which row the app search borrows are
  answers of one tested module that the view applies. `ControlBarRows`, `ControlBarTool` and
  `ControlBarToolOrder` answer part of this today from fixed lists.
- The Dock's height is a two-phase number (the keyboard's move predicts it, the layout settles
  it): one owner, with a parity test (`motion-invariants-2026-10-30.md`).
- Read [`docs/agents/performance.md`](../../docs/agents/performance.md) first: rows are recorded
  like the deck, nothing repaints at rest, and a page swipe does no layout per frame.
- Surfaces to hit: keyboard up and down, the system IME (the Text field goes through
  `TermuxActivity.onSystemImeRequested()`), one bay and many, the rail, the wide view, the hidden
  Dock, a linked and a split Linux apps layout, an empty layout, every theme and the scheme chrome,
  density and font scale, and all three editions (no identity is involved).
