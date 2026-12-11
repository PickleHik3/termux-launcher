# The Dock canvas (2026-12-11)

Slice 3 of the Dock editor plan (review page `~/reports/dock-editor-review-2026-12-11`, prototype 6).
The developer's words: one smooth canvas where any item can be resized as the user wants; only the
least size of each kind of item is defined; items snap to invisible rows so nobody has to be
precise. There is no grid across: Cells, Rows and Row height go.

## What the user sees

- **Across: free.** Dragging an item, or the corner of a selected one, follows the finger and stays
  where it is let go. An edge stops at the item's least width, at the next item and at the line's
  ends. An edge that comes within a few dp of a neighbour's edge or a line end clicks flush to it,
  so two items sit side by side without precise dragging.
- **Up and down: rows.** A row (a line of the Dock) is as tall as the tallest least height among its
  items, and a smaller item beside a bigger one fills the row. A corner dragged down snaps from row
  to row. An empty row is a standard item tall.
- **Air.** No two items touch: every item is drawn 1.5 dp in from each side of its place, so
  neighbours stand 3 dp apart. At the card's sides the card's own padding is the air, so an item
  starting a line keeps the side padding it always had (and the Workspaces capsule stays as far
  from the side as from the top). A reading's own edge counts the air, so it keeps its room.
- **The Dock's height** changes by whole rows through the grip on its top edge, up to the amber cap
  line (about a third of the screen, set on pong). A row is removed only when it is empty.
- **The top bar** is one row, as tall as its tallest item's least height, 32 dp up to 91 dp
  (pre.7's open bar): status alone stands at 32. An empty top bar is drawn dashed on the board and is
  off in use. A grip that makes it taller than its items, with the readings taking their two-line
  form, comes with the item forms in slice 5.

## Sizes

| Item | Least height | Least width | Width when added |
|---|---|---|---|
| A button (key, action, app, macro) | 44 dp (the standard) | 1/12 of the line | 1/6 of the line (standard) |
| Status items (CPU, memory, GPU, battery, weather, notifications, clock, text size), place chip, marks | 32 dp | their old least cells × 1/12 | the larger of their least and 1/6 |
| Pinned apps | 68 dp | 3/12 | its least |
| Now playing | 56 dp | 2/12 | the larger of its least and 1/6 |
| A-Z letters alone in a row | 24 dp (the thin band) | 3/12 | its least |

Least widths are a twelfth of the line per old least cell: the narrowest cell the old 6–12 cell
grid had, so every saved layout stays valid.

## The model

- `DockLayout` holds rows and `steady`; it has no cells and no row height. Every line is
  `DockLayout.UNITS` = 2520 units across. An item's `first()` and `width()` are units; groups and
  dividers stand at units too. 2520 is divisible by 6, 7, 8, 9, 10 and 12, so an old cell `c` of an
  `n`-cell layout lands exactly on `c·2520/n` (11 cells round down by under a unit); a unit is well
  under a pixel, so no user ever sees a step.
- A line's height is `DockBands`' answer from the items' kinds (the table above), so the measure
  pass, the placing pass and the editor's stage keep reading one owner. `layoutDp` stays the one
  owner of the Dock's height: the keyboard lift and the terminal's room read it.
- The item air (`DockButtonRows.ITEM_AIR_DP`, 1.5 dp) is applied where items are placed, not as a
  gap between cells, so a target still meets its neighbour's and a touch between two items lands on
  one of them.
- The rail turns rows into columns as before; a button keeps a glyph's room along the column.

## The saved form (format 4)

terl.conf as a user-facing file is parked (developer, 12-11): no work on its import, export or old
files. The form below is what the Dock's store keeps; its settings lines still exist but get no
further care.


```
bar.terminal.row.2      = esc tab ctrl+c . left down up right . enter
bar.home.row.1          = apps*66.67%x2 search*16.67%
bar.home.row.1.line.2   = .*83.33% menu*16.67%
bar.terminal.top        = chip*16.67% marks*25% .*25% cpu*16.67% battery*16.67%
```

- No `.cells` and no `.row_height` lines. A layout with no rows writes `keyboard = follows`, so an
  emptied Dock is kept empty rather than read as missing.
- `name*W%` gives a width as a percent of the line, at most two decimals (`xH` after it a height in
  rows, as before); `.*W%` is empty room. Tokens without a width share the room the widths leave,
  equally, so a hand-written `esc tab ctrl+c` fills its line. The writer leaves the widths out when
  a line's tokens are all one width and fill the line; otherwise it writes every width.
- A layout whose lines include `.cells` or `.row_height` is the old form (format 3): its widths and
  positions are cells, converted to units as it is read, and the store writes it back in format 4.
  terl.conf has not reached users, so nothing else of the old grammar is kept.

## Built in parts

- **3a, model and form.** `DockLayout` without cells or row height; units through the model, the
  edits, the limits, the shipped sets and the defaults; format 4 with the old form converted on
  reading; line heights from the items; the item air when placing; the rail. The Cells, Rows and Row
  height controls go from the editor.
- **3b, the canvas in the editor.** Free move and corner resize with flush snapping, rows snapping;
  the Dock's top grip adding and removing rows (a tap does nothing; TalkBack has both as actions) under
  the row limits `DockLimits` already keeps; the top bar's height from its items and its dashed empty
  form. The amber cap line waits for pong: the limits stay counted in rows until the third of the
  screen is measured there.

## Checks

- Conversion: every shipped set and saved form read from format 3 equals its cell layout converted,
  and `parse(format(x)) == x` in format 4.
- Height parity: the height the measure pass predicts is the height laid out, keyboard up and down,
  on Home and a Workspace (`DockBands` the one owner).
- The rail: every button keeps a glyph's room on a short rail.
- A move or resize never lands two items on one unit, never narrower than a kind's least, and an edge
  within the snap distance of a neighbour lands flush.
