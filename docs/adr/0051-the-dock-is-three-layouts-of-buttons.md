---
status: accepted
date: 2026-12-03
amends: 0038 (the extra-keys row's place, the bar-wide quick reply swipe)
amended-by: 0052 (one door to the Dock editor)
---

# The Dock is three layouts of buttons

Spec: `project-docs/active/dock-layouts-2026-12-03.md`. Builds on ADR 0038, ADR 0041 and ADR 0049.

ADR 0038 made one bar and left the extra keys beside it: a separate strip, off by default, kept for
people typing with the phone's own keyboard. That left two things deciding what sits under a
terminal, and it left us deciding it. Every round since has been about what the bar should show in
which place: tools per kind of window, a mouse button that appears for Linux apps, an app row some
people want under the terminal and others only on Home, macros people want over a full desktop.
Each answer was ours, and each was wrong for someone.

## Decision

1. **The Dock is three layouts**: Home, Terminal, and Linux apps (the Display and full desktops
   included). The Dock shows the layout of the window in front; on the Home page it is always
   Home's. Terminal and Linux apps ship linked as one arrangement and can be split.
2. **A layout is rows of buttons on a grid.** A button sends a key or a combination, arms a
   modifier, types text, runs a launcher action, opens an app or opens the text field. Wide things
   with their own behaviour (the pinned apps, the A–Z strip, the place chip, the readings)
   are blocks, placed the same way. The extra keys are buttons; the separate strip
   retires under Terl.
3. **The user owns the arrangement.** Every button and block can be moved, resized or removed, an
   empty Dock included. The Dock never rearranges itself for the program in front. What ships
   equals the Dock before this decision.
4. **A row says when it shows** (always, keyboard down, typing) and whether it stays on every page.
   One arrangement per layout serves both keyboard states and, turned on its side, landscape.
5. **Keys keep Termux's gestures**: tap, a swipe up for the second key, hold to repeat or lock.
   A slide up elsewhere on the Dock no longer opens the quick reply; that belongs to an app icon
   showing a notification.
6. **Start in returns** with Home and Workspace. The Home button goes to what is set as home; for
   Workspace that is Workspace 1. "Terminal first" is Start in = Workspace and a Terminal layout
   holding the pinned apps and A–Z, not a mode.
7. **One editor** arranges all three layouts on the Dock drawn at full size in its real place. The
   settings store holds the layouts (ADR 0041); `terl.conf` can state them.

## Considered

- **Rules by the program in front** (nvim, a pager, a prompt asking y/n get their own keys).
  Useful on paper; the bar then moves under the thumb, and the rules are ours to keep right.
  Dropped by the developer: it is the user's choice what is there.
- **A keys group beside the tools**, or the strip restyled in the Dock's glass. Keeps two kinds of
  thing and two editors.
- **A style switch (Terl or Classic).** One obvious choice, but every later difference has to be
  sorted onto one side of it, and the parts cannot be mixed.
- **Two arrangements per layout, one per keyboard state.** Six arrangements to keep, and a key
  wanted in both is placed twice.
- **A fixed core** (place chip, window menu, search) that cannot be removed. Safe, but it is not
  handing over the layout.
- **A Lua config file.** Considered when the developer misremembered the file's kind; it stays
  `terl.conf`.

## Consequences

- `ControlBarRows`, `ControlBarTool` and `ControlBarToolOrder` stop answering from fixed lists; a
  layout model answers, and its geometry stays pure and tested.
- The extra-keys editor, edit mode's "Tools per context" rows and the Keyboard card's extra-keys
  row become one door to the Dock editor.
- A user can remove every way around the launcher that the Dock offers. The way back is the Dock
  editor in Settings, by the developer's decision.
- `termux.properties` extra-keys lines are no longer read under Terl; the editor offers to add
  them to the Dock.
- The Dock can be up to four rows with the keyboard down and three while typing, so a terminal's
  height depends on the user's arrangement.

## Amended 2026-12-05 by ADR 0052

Decision 7's "one editor" and the Consequences' "one door to the Dock editor" no longer describe a
screen of their own. The Dock is edited in edit mode, the way widgets are: tap a button, a row or
the Dock, and its card rises; the Dock stays live in its real place. Settings › Dock layout (once "Arrange the
Dock") opens edit mode on the Dock, and the layout edited is the one of the page in front, so the layout
pills go. The way back for anything a user removed is still that door. The rest of this record,
the three layouts and their buttons, stands.

## Amended 2026-12-06: rows × columns

The Dock reads as a grid of rows × columns, and an item can be more than one row tall. A stored
row becomes a band of lines with its items placed by line and height; Show, every page and pages
stay per band, and stretching an item down joins two rows into one band only when those match.
Old lines read as one-line rows, and the row limits count lines (spec "Rows × columns and tall
items").

## Amended 2026-12-08: one catalogue, and what it no longer offers

The buttons the editor offers come from one list, `DockCatalogue` (id, glyph, section, value):
the Layout tab's table, its search, a placed button's face and its form read it
(`project-docs/active/dock-editor-polish-2026-12-08.md`). Quick add, its Extra keys and Custom
pages, the Text form and the Dock's own picking sheet are gone; Replace, Tap and Swipe up are
sub-pages of the Layout sheet. An action the catalogue does not list (the surface-editor and
wallpaper doors, `wall.go`, `fonts.pick`, `edit_mode.open`, `keyboard.cycle_form`, jump to
prompt, Minimal on and off, and the rest of the round's remove list) is not offered; a button
already stored with one still runs and still reads from `terl.conf`. Go to pane, Go to Workspace
and Send pane to Workspace are number buttons, 1 to 15.

## Amended 2026-12-09: status items and the top row

The blocks a layout holds grow from the place chip, the marks and one readings cluster to one
item per part of status: `cpu`, `memory`, `gpu`, `battery`, `weather`, `notifications`,
`text_size`, `clock` and `media` beside `chip` and `marks`. A reading is one cell wide at least,
the clock and Now playing two. `status` and `readings` are gone (2026-12-10): every Dock saved
before the new default sets is replaced by them once, so no saved line holds either word. The
saved format (`bar.format = 3`) gains Home's top row as a line of its own
(`bar.home.top = . . clock*2 battery`, absent while the row is empty), so the Dock's rows keep
their numbers: one page, one line, status items only, held in the model as the layout's last row. An unchanged
Home still draws its status line as before; a changed one draws each item in its own cell
(`project-docs/active/dock-editor-polish-2026-12-08.md`, "Status").

## Amended 2026-12-09: groups are rectangles, and dividers

A group was a pill: a number shared by neighbouring items of one row, a drawing only. It is now a
rectangle of cells on a row's page, in one line or across lines, with or without anything in its
cells: an item belongs to the group whose cells it stands in, the plate moves with all that stands
on it, and rows a group spans become one band, so they must show and turn alike. Groups do not
overlap and hold each item whole; a group an item grows out of widens to hold it. A divider is a
rule on the line between two cells of one line; it takes no cell. Neither stands on Home's top
row or the A-Z strip.

In the saved text parentheses still mean a group, now around every cell it holds (`(esc . tab)`),
with `)x2` when it is two lines tall (the lines under it are written as they are), and `divider`
is a divider before the next cell. A row line written with the older pills reads as one-row
groups, so nothing saved changes meaning. In the model the pill number on an item is read and
never kept (`DockRow` turns it into a `DockGroup`).

## Amended 2026-12-10: the top row is a Dock row

The developer decided the status bar and the Dock are one Dock, and the top of the screen only a
place one of its rows stands. The top row takes anything a Dock row of one line on one page takes:
buttons, Search and the other tools, and status items, with groups and dividers. Not the pinned
apps yet: their deck (icons over a band of page dots) is taller than the top's line, and how it
would fit is the developer's to decide. A row dragged onto it by its handle, or given Shows On top
on its card, swaps with it (the row that stood there comes down where the dragged one was, in both
keyboard states), and it comes down into the Dock the same way. A button on top does not also
stand in a Dock row of the same layout; blocks stood once already. The saved format does not
change: `bar.<kind>.top` carries whatever the row holds. The top row is drawn by the Dock's own
view standing in the top spot, so nothing is drawn twice
(`project-docs/active/top-row-is-a-dock-row-2026-12-10.md`).

## Amended 2026-12-10: the A-Z strip stands where the layout says

The developer decided the Dock layout is the one truth for where Home's A-Z strip stands, so the
strip is an item like the rest rather than a band the activity draws over the card's foot. A row
holding the strip is shown in the Dock where it stands in the row order, or stands on Home's left or
right edge: its Show may now be `left` or `right`, beside the top row's `top` (never in the Dock grid;
only the strip's row may stand on a side, and one side holds one). The saved format does not change
beyond those two words in the row's `.show` line. `home.az_edge` is read once into Home's layout on the
first start that carries this (a strip the layout already holds stays where it is; otherwise the
strip goes where the setting put it) and no longer derives the shipped layouts. The strip is added
from the Layout tab's table, may hold no group or divider, is refused on the top row by name, and
takes no row of the Dock's limit, as a property of its block (`DockBlock.countsAsRow`). The fan is
always the floating strip: the limit that asked for a Pinned apps row to fill is gone. The letters,
the scrub and the fan are one engine (`AzStripMatches` holds the fan's state) whose ways in are the
strip, the pull tab and Search's slide up
(`project-docs/active/az-engine-2026-12-10.md`).

## Amended 2026-12-11: the A-Z letters are an item, not a row

The developer decided the A-Z letters are an ordinary Dock item: added from the editor, placed in any
row among other items, given a width in cells (three at the least, where the letters fold), moved,
carried and resized. The rule that the strip be alone in its row (`AZ_NOT_ALONE`) is gone, as is the
band the Dock reserved for a view the activity laid over it: the Dock places the item in its cells
and the engine's letters view stands over exactly those cells and owns the touch. A row holding only
the item stays the letters' thin band and does not count toward the row limit (`DockRow.holdsOnlyAz`);
one sharing its line is an ordinary row. A side column (a row's Show `left` or `right`) still holds
only the item. The saved format does not change: a stored strip row is an item of the row's width.
`home.az_edge` is retired: it is read once by `AzEdgeMigration` and then neither read nor written,
and the landscape fallback that drew the letters from it is replaced by the item turning with its
column on the rail (`project-docs/active/az-engine-2026-12-10.md`).

## Amended 2026-12-11: one smooth line, rows from their items

The developer decided the Dock is one smooth canvas: no columns, no cell count, no row height.
Every line is `DockLayout.UNITS` (2520) units across, far finer than a pixel, so an item is as wide
as it is dragged; only each kind's least width and least height are defined. An edge dragged within
a few dp of a neighbour's edge or the line's end clicks flush to it. Up and down still snap to rows
(lines): a line is as tall as the tallest least height among its items (a button 44 dp, status 32,
pinned apps 68, Now playing 56, the A-Z letters alone 24), and every item is drawn 1.5 dp in from its
place so none touch. The Dock grows and shrinks by whole rows through a grip on its top edge; the
top bar is one line as tall as its items, 32 to 91 dp. The saved form is format 4: widths are a
percent of the line (`esc*16.67%`), `.cells` and `.row_height` are gone, and a format-3 layout (one
with either line) is read in cells and converted exactly, since 2520 divides by 6 to 12. The Cells,
Rows and Row height controls are removed (spec `project-docs/active/dock-canvas-2026-12-11.md`).
