# Edit sheets, Dock editor, status items and Looks (2026-12-08)

Confirmed by the developer on 2026-12-08 after five rounds on pong notes. The interactive
reference is prototype 5 (`~/reports/dock-editor-2026-12-08/index.html`, open with
`#v=top&layout`); its numbers for glass are guesses, its flow and layout are the spec.

## Flow

Every door into Dock editing opens edit mode's Dock card. The card has two tabs: **Appearance**
(the miniature shows) and **Layout** (the board shows where the miniature stands on other tabs, so
the Dock is on screen once; the strip of cards stays).

| From | Does | To |
|---|---|---|
| Dock card, Appearance | Layout tab, or a tap on a Dock item in the miniature | Layout |
| Layout | Appearance tab | Dock card, Appearance |
| Layout | tap an item or a group's plate | Item selected: its form takes the table's place |
| Item selected | Back, or a tap on the board's ground | Layout |
| Item selected | Replace, Tap, Swipe up | A sub-page in the same sheet, with the editor's back arrow |
| Sub-page | its back arrow, or Back | Item selected |
| Layout | another card on the strip | That card |
| Dock card, nothing selected | Back or Done | Leaves edit mode (unsaved changes ask, as before) |

Motion: miniature ⇄ board is the miniature's one glide (`Miniature.show`, 220 ms): the miniature
goes to its Dock while the board grows from that Dock's place. Table ⇄ form ⇄ sub-page swap with
no motion, as cards and tabs do. A placed item flashes once. Nothing repaints at rest.

### Doors

| Door before | After |
|---|---|
| Dock card's grid glyph and "Arrange items" row; a tap on a Dock item; a tap on the Dock itself (2026-12-12) | The Layout tab |
| Settings › "Arrange the Dock" (renamed "Dock layout"), setup wizard, "extra keys moved" card, Home pill's Edit keys, `extrakeys.edit` | The Dock card on its Layout tab, through one method |
| Dock card's "+" and a hold on an empty cell (the glass quick menu) | Deleted. A tap on an empty cell aims the table at it; a hold on one lifts its row (2026-12-12) |
| Top bar Add › Dock section | Deleted. Add stays in the bar without it |
| The Button card's separate action sheet | A sub-page in the sheet |
| The Arrange pose, its head and shelf column | Deleted |
| Dock card's own Cells, Rows, Row height rows | Deleted; the Grid row is the one place |
| The Status card | Deleted |
| The old Appearance editor opening under Terl from the Look picker | Opens edit mode's Global card |

Build rule: a removed door is deleted with its class in the same branch, and a test lists every
door and fails when one opens anything but the Dock card.

## The Layout tab

- **Head** (on the dark ground over the board): Home | Terminal, the Terminal and Linux apps link,
  then two tools, Group and Divider. No keyboard preview.
- **Board**: the Dock at real size with every row. Hold, then drag. Only the bin removes. Above it
  a thin **top row**, a second one-row board for the top of the screen; it takes status items only
  and does not show outside the editor while empty.
- **Grid row**: one folded row ("Grid · 10 × 4 · 44 dp · Classic") holding Cells, Rows, Row height
  and Status look (Status look removed 2026-12-12: the status items draw Classic only).
- **Table**: search on top; sections Items, Multiplexer, Launcher, Terminal, Extra keys, Macro, all
  open; a tap on a heading folds it and the fold is remembered. One fixed column grid; labels wrap
  to two lines. A tap or a drag places a tile; the new item flashes and is not selected.
- **Item form**: name, Replace, Remove, the value row when the button has one, Tap, Swipe up, Label.
- **Moved controls**: Apps per page and Frequent apps to the Pinned apps item's form; Rail side to
  Appearance under Form; Copy as terl.conf to the end of the tab (Reset this layout moved to the end of the Grid row on
  2026-12-09, `dock-items-by-size-2026-12-09.md`); the three
  Tools rows go.
- Every Dock popup, chooser and form wears the solid edit sheet.

## Edit sheets

No row dividers, one even spacing. The sheet's solid colour runs under the system navigation bar.
The miniature's Dock shows only rows that hold something (the cause of the thick Dock is read
from code, not verified on a phone). The Status card leaves the strip.

## The board (2026-12-12)

On the Layout tab the board stands the top row apart from the Dock, a row's height between: a
dashed outline while the top row is empty, its own glass capsule once it holds something. A hold
on an empty cell of any row, the top row included, lifts that row; the finger carries it to
another row's place (onto the top row's or from it, as a row move allows). A button carried from
the table or the Add sheet keeps its picture under the finger all the way to its cells.

## Groups and dividers

A group is any rectangle of cells, across rows: press Group, drag across cells; the tool ends
after one drag. The plate wraps its items and no more, and follows them: an item nudged onto its
edge takes the plate along, one moved away with room between leaves the group, and a group left
with too little ends. A tap on the plate or any item on it selects the group, a hold carries it
with all on it. The group's card offers Edit (its items answer taps and holds one by one until
something outside it is selected) and Delete (the plate goes, the items stay). Revised
2026-12-12, after a plate nudged off its items could be neither moved nor removed. A group's rows
must show together. A divider sits on the line between two cells and takes no cell: press Divider, tap the
line; a tap with the tool on a divider removes it; the tool stays on until tapped again. A saved
pill loads as a one-row group.

## Status

One item per part: Place chip, Window marks, CPU, Memory, GPU, Battery, Weather, Notifications,
Text size, Clock, Now playing. Each stands in one place, the Dock or the top row. One switch,
**Classic | Minimal**: Classic is glyph and number; Minimal is caption and meter for CPU and
memory, weather glyph and temperature, a battery that fills. The switches Calm | Expressive and
Glyphs | Values go. A saved one-piece Status loads as items in the same cells.

## Buttons

- **One catalogue**: each button states its id, name, glyph, section and value once; the table,
  the search, the face and the form read it. Ids do not change. A test fails when a button has no
  glyph or two share one.
- **Multiplexer** is ADR 0054's set, plus Window menu and Navigation mode.
- **Launcher**: Drawer, Search, Command palette, App, Page switcher, Go to Home / Terminal /
  Display / Assistant, Open settings, Help, Key inspector, Toggle wallpaper, Toggle cursor trail.
- **Terminal**: the keyboard, clipboard, text size, selection, share, reset and Dictate actions
  (the full keep and remove list is `q8-picks` in the round's record; removals include `wall.go`,
  `fonts.pick`, `edit_mode.open`, the surface-editor and wallpaper doors, `keyboard.cycle_form`,
  jump to prompt, Minimal on/off).
- **Extra keys, Macro**: keys and modifiers as key caps and the text field; Macro is last. The
  Text and App forms go.
- **Number buttons**: Go to pane #, Go to Workspace #, Send pane to Workspace #. The tile shows the
  next free number up to 15, the placed button shows its number, and its form has a − n + row.
- **App**: placing it opens an app picker; its face is the app's icon.
- **Root shell** is removed from the code with its command, strings and tests; the root lane other
  features use stays.
- **Go to Display**: X11 as before; Wayland focuses the Linux app pane that had focus last.
  **Go to Terminal**: X11 as before; Wayland goes to the Workspace that was in front last.
- A cut action with no successor in `terl.conf` refuses the file like any unknown word
  (`terl.conf` has not reached users).

Glyphs: a family shares one base and a corner mark says what the button does. 67 are drawn
(`~/reports/dock-editor-2026-12-08/glyphs`); still to draw: Overview, the four pane focus
directions, pane height steps, Maximise, the status items, Group, Divider, and the Launcher and
Terminal buttons that lack one.

## Workspace numbers with gaps

A Workspace keeps its own number, up to 15: "Go to Workspace 4" with only Workspace 1 open makes
4, leaving 2 and 3 absent. "An empty Workspace always waiting at the end" stays. Amends ADR 0037.

## Global card and Looks

- Opacity, Blur and Tint show under every Look; moving one switches to Custom, starting from the
  worn Look's values.
- Grain comes back, in stops like Blur's. Vibrancy, Rim and Dispersion stay out.
- Shine is named **Edge brightness**.
- A new slider, **Edge width**, sets where the glass starts bending: the bend zone is a share of
  the surface's short side, 10% to 50%, default 25%, with no dp ceiling. Before it was 25% capped
  at 32 dp, so at the default a large surface bends wider than before: judged on pong.
  (Built 2026-12-09 with the ceiling kept and scaled by the share, because without one pieces
  that meet at a seam part: ADR 0033's amendment of that day. The developer decides.)
- Looks: Clear keeps its name and takes Liquid's values (8 / 7 dp / Depth 90 / 85). Prism takes
  Liquid's tile (first guess 4 / 0 / Depth 100 / 100, tuned on a device). A new install wears
  Frosted. A phone wearing Clear or Liquid wears the new Clear; no appearance reset is raised.

## Order of work

1. Edit sheets: no dividers, the nav bar filled, the true Dock in the miniature, solid popups.
2. The Layout tab: two tabs, board in the miniature's place, Grid row, moved controls, old doors
   and the Status card deleted.
3. The table: one catalogue, sections, search, fixed grid, glyphs, number buttons, App; Root shell
   removed; the action-set review leftovers (classic New pane with no shell, New pane in the Home
   palette, the chord tables in the docs).
4. Status as items, the top row, Classic | Minimal.
5. Groups as rectangles, the divider, the saved format.
6. Workspace numbers with gaps; Go to Display and Go to Terminal under Wayland.
7. Global card and Looks.

## Earlier decisions this changes

| Decision | Change |
|---|---|
| 12-07 "Status is one entry" | One item per part |
| ADR 0051: a group is a pill in one row, a drawing only | Any rectangle, moves as one; the saved format gains groups, dividers, the top row and a button's value |
| ADR 0052 rule 8: status row in the Dock or at the top, never both | Each status item stands in one place |
| ADR 0052: the editor's surfaces wear glass | Solid |
| ADR 0053 and the glossary: "Arrange" | The Dock card's Layout tab |
| Status row spec: "no divider" | The divider is an element the user places |
| ADR 0037: a Workspace's number is its position | It keeps its own number |
| ADR 0054: Root shell kept | Cut |
| ADR 0033: "No new sliders: a normal user gets three glass controls" | Grain returns, Edge width is new, the three show under every Look |
| 12-07 Arrange spec: the strip hides and Add leaves the bar | The strip stays; Add stays without a Dock section |

Each ADR is amended in the slice that changes its code.

## Not decided, on purpose

Stack, Unstack, Promote to Master, Cycle layouts and Equalize are not built (ADR 0054 stands).
The order of buttons inside a section is chosen by family while building. Landscape and TalkBack
targets follow the board as it was.
