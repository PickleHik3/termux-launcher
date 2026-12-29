---
status: accepted
date: 2026-12-03
amends: 0038 (the extra-keys row's place, the bar-wide quick reply swipe)
amended-by: 0052 (one door to the Dock editor); 0079 (a fourth layout, the Assistant's, which holds its text field)
---

# The Dock is three layouts of buttons

Spec: `project-docs/active/dock-layouts-2026-12-03.md`. Builds on ADR 0038, ADR 0041 and ADR 0049.

ADR 0038 made one bar and left the extra keys beside it: a separate strip, off by default, for
people typing with the phone's own keyboard. That left two things deciding what sits under a
terminal, and it left us deciding it. Every round since was about what the bar should show in which
place (tools per kind of window, a mouse button for Linux apps, an app row some want under the
terminal and others only on Home), and each answer was wrong for someone.

## Decision

1. **The Dock is three layouts**: Home, Terminal, and Linux apps (the Display and full desktops
   included). The Dock shows the layout of the window in front; on the Home page it is always Home's.
   Terminal and Linux apps ship linked as one arrangement and can be split.
2. **A layout is rows of buttons on a grid.** A button sends a key or a combination, arms a modifier,
   types text, runs a launcher action, opens an app or opens the text field. Wide things with their
   own behaviour (the pinned apps, the A–Z strip, the place chip, the readings) are blocks, placed
   the same way. The extra keys are buttons; the separate strip retires under Terl.
3. **The user owns the arrangement.** Every button and block can be moved, resized or removed, an
   empty Dock included. The Dock never rearranges itself for the program in front. What ships equals
   the Dock before this decision.
4. **A row says when it shows** (always, keyboard down, typing) and whether it stays on every page.
   One arrangement per layout serves both keyboard states and, turned on its side, landscape.
5. **Keys keep Termux's gestures**: tap, a swipe up for the second key, hold to repeat or lock. A
   slide up elsewhere on the Dock no longer opens the quick reply; that belongs to an app icon
   showing a notification.
6. **Start in returns** with Home and Workspace. The Home button goes to what is set as home; for
   Workspace that is Workspace 1. "Terminal first" is Start in = Workspace and a Terminal layout
   holding the pinned apps and A–Z, not a mode.
7. **One editor** arranges all three layouts on the Dock drawn at full size in its real place (see
   the 0052 amendment). The settings store holds the layouts (ADR 0041); `terl.conf` can state them.

## Consequences

- `ControlBarRows`, `ControlBarTool` and `ControlBarToolOrder` stop answering from fixed lists; a
  layout model answers, and its geometry stays pure and tested.
- A user can remove every way around the launcher that the Dock offers. The way back is the Dock
  editor in Settings, by the developer's decision.
- `termux.properties` extra-keys lines are no longer read under Terl; the editor offers to add them
  to the Dock.
- The Dock can be up to four rows with the keyboard down and three while typing, so a terminal's
  height depends on the user's arrangement.

## Amendments (rules as they stand)

- **Edited in edit mode (2026-12-05, ADR 0052).** Decision 7's "one editor" is not a screen of its
  own: the Dock is edited in edit mode, the way widgets are (tap a button, a row or the Dock and its
  card rises; the Dock stays live in its real place). Settings › Dock layout (once "Arrange the
  Dock") opens edit mode on the Dock, and the layout edited is the one of the page in front, so the
  layout pills go. That door is the way back for anything a user removed.
- **Rows × columns (2026-12-06).** A stored row is a band of lines with its items placed by line and
  height; an item can be more than one row tall. Show, every page and pages stay per band, and
  stretching an item down joins two rows into one band only when those match. Old lines read as
  one-line rows, and the row limits count lines.
- **One catalogue (2026-12-08).** The buttons the editor offers come from one list, `DockCatalogue`
  (id, glyph, section, value): the Layout tab's table, its search, a placed button's face and its
  form read it. Replace, Tap and Swipe up are sub-pages of the Layout sheet. An action the catalogue
  does not list (surface-editor and wallpaper doors, `wall.go`, `fonts.pick`, `edit_mode.open`,
  `keyboard.cycle_form`, jump to prompt, Minimal on and off, and the rest of the remove list) is not
  offered; a button already stored with one still runs and still reads from `terl.conf`. Go to pane,
  Go to Workspace and Send pane to Workspace are number buttons, 1 to 15.
  (`project-docs/active/dock-editor-polish-2026-12-08.md`)
- **Status items and the top row (2026-12-09).** Blocks include one item per part of status: `cpu`,
  `memory`, `gpu`, `battery`, `weather`, `notifications`, `text_size`, `clock` and `media`, beside
  `chip` and `marks`. A reading is at least one cell wide, the clock and Now playing two. `status`
  and `readings` are gone. Home's top row is a line of its own in the saved format
  (`bar.home.top = . . clock*2 battery`, absent while empty), held in the model as the layout's last
  row, so the Dock's rows keep their numbers. An unchanged Home draws its status line as before; a
  changed one draws each item in its own cell.
- **Groups are rectangles, and dividers (2026-12-09).** A group is a rectangle of cells on a row's
  page, in one line or across lines, with or without anything in its cells: an item belongs to the
  group whose cells it stands in, the plate moves with all that stands on it, and rows a group spans
  become one band, so they must show and turn alike. Groups do not overlap and hold each item whole;
  a group an item grows out of widens to hold it. A divider is a rule on the line between two cells
  of one line and takes no cell. Neither stands on Home's top row or the A-Z strip. In the saved text
  parentheses mean a group around every cell it holds (`(esc . tab)`), with `)x2` when two lines
  tall, and `divider` is a divider before the next cell. In the model the older pill number on an
  item is read and never kept (`DockRow` turns it into a `DockGroup`).
- **The top row is a Dock row (2026-12-10).** The status bar and the Dock are one Dock; the top of
  the screen is only a place one of its rows stands. The top row takes anything a one-line, one-page
  Dock row takes: buttons, Search and the other tools, status items, groups and dividers; not the
  pinned apps. A row dragged onto it by its handle, or given Shows On top on its card, swaps with it
  (the row that stood there comes down where the dragged one was, in both keyboard states). A button
  on top does not also stand in a Dock row of the same layout. The saved format is unchanged:
  `bar.<kind>.top` carries whatever the row holds. The top row is drawn by the Dock's own view
  standing in the top spot, so nothing is drawn twice
  (`project-docs/active/top-row-is-a-dock-row-2026-12-10.md`).
- **The top row holds up to three lines (2026-12-27).** It is still one row of the layout, one to three
  lines tall (`bar.<kind>.top`, `.top.line.2`, `.top.line.3`), so an item can stand across two of
  them. Each line is drawn as a row of its own height, 24 dp for readings. A row dragged onto it, or
  given Shows On top, goes under the lines there in place of the swap, and is refused with no lines
  left; the top row comes down as a row for each line nothing stands across. A line left empty goes away.
  On a phone turned on its side two one-line rows share a line, since height is what it lacks.
- **The A-Z strip stands where the layout says (2026-12-10).** The Dock layout is the one truth for
  where Home's A-Z strip stands. A row's Show may be `left` or `right` (beside the top row's `top`):
  the strip's row stands on Home's left or right edge, never in the Dock grid; only the strip's row
  may stand on a side, and one side holds one. The strip is added from the Layout tab's table, may
  hold no group or divider, is refused on the top row by name, and takes no row of the Dock's limit
  (`DockBlock.countsAsRow`). The fan is always the floating strip. The letters, the scrub and the fan
  are one engine (`AzStripMatches` holds the fan's state) whose ways in are the strip
  and Search's slide up (`project-docs/active/az-engine-2026-12-10.md`).
- **The A-Z letters are an item, not a row (2026-12-11).** The letters are an ordinary Dock item:
  placed in any row among other items, given a width in cells (three at the least, where the letters
  fold), moved, carried and resized. The Dock places the item in its cells and the engine's letters
  view stands over exactly those cells and owns the touch. A row holding only the item stays the
  letters' thin band and does not count toward the row limit (`DockRow.holdsOnlyAz`); one sharing its
  line is an ordinary row. A side column (a row's Show `left` or `right`) still holds only the item.
  `home.az_edge` is retired (read once by `AzEdgeMigration`, then neither read nor written); the item
  turns with its column on the rail in landscape.
- **One smooth line, rows from their items (2026-12-11).** The Dock is one smooth canvas: no columns,
  no cell count, no row height. Every line is `DockLayout.UNITS` (2520) units across, so an item is
  as wide as it is dragged; only each kind's least width and least height are defined. An edge
  dragged within a few dp of a neighbour's edge or the line's end clicks flush to it (and, since
  2026-12-22, of a twelfth of the line; see "Edit Dock's list and its cells"). Up and down
  snap to rows (lines): a line is as tall as the tallest least height among its items (a button 44
  dp, status 32, pinned apps 68, Now playing 56, the A-Z letters alone 24), and every item is drawn
  1.5 dp in from its place so none touch. The Dock grows and shrinks by whole rows through a grip on
  its top edge; the top bar is one line as tall as its items, 32 to 91 dp, less the Dock card's
  4 dp of air above and below it (2026-12-16). The saved form is format 4: widths are a percent of
  the line (`esc*16.67%`), `.cells` and `.row_height` are gone, and a
  format-3 layout is read in cells and converted exactly. The Cells, Rows and Row height controls
  are removed (`project-docs/active/dock-canvas-2026-12-11.md`).
- **Neighbours part, and a held button moves (2026-12-22).** Something let go among others is let in:
  each neighbour moves aside no further than it must, a group moves in one piece, and what has room
  stays where it is (`DockParting`). On a full line the Apps item gives up the width, down to its least,
  and the apps that no longer fit go to its next page. Without an Apps item to give, an item of the same
  size swaps places, and anything else is refused. A button leaving the middle of a group closes the
  group up. The Dock shows all this while the finger carries, over the layout stored: nothing is saved
  until it lifts.
  A hold on a grouped button lifts that button. A tap selects its group, and a drag then moves the group.
  On the live Dock a held button slid along the Dock lifts the same way; up is still the hint card's,
  the second key's, or Search's letters. Each such move offers Undo. A key that repeats or locks when
  held does not lift, nor does anything with Button hints off. On a rail and in the top bar buttons are moved in Edit Dock alone.
- **Only the launcher's own buttons explain themselves (2026-12-28).** From 2026-12-22 every held button
  raised its hint, and an arrow repeated or Ctrl stayed on only once the finger slid onto the card. A
  tester found that holding an arrow no longer repeated. The hint is for glyphs people have not met
  before (developer): keys, typed text and apps have none, and a held key acts at once, wherever the
  finger drifts, until it lifts.
- **A side Dock too short for its buttons scrolls (2026-12-25).** With the phone sideways and Android's
  keyboard up, eight buttons were drawn over each other. They close up a little first, to
  24 dp each at any Dock size; below that they stay full size and the Dock scrolls. (Until their icons
  touched, 20 dp each, was too small for a thumb: the developer, the same day.) Icons never shrink or
  overlap. What that costs: while it scrolls, up and down no longer change Workspace, and the last buttons
  are out of sight until it is scrolled.
- **A mode's button shows what it changed (2026-12-24, #551).** Fit panes and Auto tile are lit while on,
  as the tools are, and have an icon of their own while off. What a mode changes shows only at the next
  gesture, so the first time it changes the button plays it once as a small scene, then never again. The
  hint has the same scenes to replay. Both are drawn from what the Dock's feed says is on, so a shortcut
  or a menu counts as the button does and a refused action shows nothing. The other pane and window
  buttons have no cue: the panes' own movement is the answer. Keys and modifiers have neither.
- **Edit Dock is one page (2026-12-22).** The Dock stands at the bottom of the page, where it is in
  use, and the sheet over it lists what can be added, a widget drawn as it looks on the Dock. A drag
  picks an item up at once: the page has nothing to swipe, so the hold guarded against nothing.
  Rows come and go with what stands in them: let go over the Dock, an item gets a row, and a row left
  empty goes in the same step. Every thing picked has one card. A group is made from an item's card
  with the item beside it, so no new group spans two rows; those that exist stay. Height is pulled
  at an item's top edge, since the Dock grows upwards: the Dock adds the line, and takes it back when
  the item shrinks out of it. Same as Terminal turns on at once, with Undo in place of a question. Gone: the Group and
  Divider tools, Replace, the Width and Height steppers (the edges size; a screen reader has Wider,
  Narrower, Taller and Shorter), the row grip, Revert, Help, aiming the table at a free cell, and Copy
  as terl.conf on this page.
- **Edit Dock's list and its cells (2026-12-22).** The list lays every widget and button on one grid of
  twelve columns, each widget the width it wants there, on the Dock's own glass. A widget that can go in
  once per keyboard state is greyed while it stands and a tap on it lights the one on the Dock; each
  layout counts its own, so it can stand on Home, Terminal and Display alike. Buttons go in as often as
  wanted; one on the top row stands only there, so it is greyed too. While something is carried the Dock shows twelve cells a line in the rows
  that take it, free cells brighter, and holds its size. What is let go lands flush with a neighbour or
  the line's end when it is that near, else where it was lifted from, else on the nearest cell; a width
  is still free. The cells are a landing aid, not a saved grid: the layout keeps units. A tap adds to the
  first free place and makes a row when there is none. Icon size is a slider. In landscape the page only
  says to turn the phone.
- **A new row goes where you point (2026-12-25, #549).** Edit Dock shows a dashed place with a plus over,
  between and under the Dock's rows, the whole time and at one height, so nothing shifts when one lights. Let
  a thing go on it, or pick a thing and tap it, and that thing gets a row there: one step for Undo, the row it
  left empty gone with it. The new row shows and turns as the old one did; before, a drop above the Dock made
  a row that was always shown. A thing alone in its row takes the row along. A Dock with every row in use
  shows no places. They replace the New row slot, which showed above the Dock during a drag only. The board's
  page line stands only while there are pages. In edit mode's miniature a tap on a Dock item opens it here;
  anywhere else on the Dock it opens the Dock's card, as before.
- **Now playing on one line (2026-12-27).** What is placed from now on shows the cover in a circle and
  "Title · Artist" in a pill as tall as the readings beside it. A title longer than its room goes round at
  23 dp a second, 30 frames a second, with 3 s of rest at its start: the one thing in the launcher that
  moves on its own, asked for by the developer, so it draws into a node of its own and stops whenever
  nobody can see it move (`MediaTitleItem`). A tap opens the player's card, and the cover and the bars leave
  the pill while it is up; a hold plays or pauses. The card adds the sound's bars behind the title, off at
  first since they need the microphone permission. The look belongs to the item, written after its name
  (`media:title+bars+hide*40%`), so it goes wherever the item goes; a plain `media`, all that was stored
  before, keeps its buttons.
- **A player that hides while nothing plays (2026-12-27).** The item's own switch, off at first. Only the
  drawn Dock leaves it out (`PlayerAway`): the stored layout never changes, and Edit Dock always shows it.
  Its room goes to the apps beside it, else to what touches its left, else its right; a gap stays a gap,
  and a row it had to itself goes. Music brings it at once, a pause keeps it a minute and a closed app a
  second, so a gap between two songs moves nothing (`PlayerPresence`), its own open card keeps it. The change
  is one movement (2026-12-28; it was a fade before, which read as a snap): the player's room opens or
  closes, its neighbours' plates grow or shrink with it, and each app icon travels to its new place, one
  that no longer fits going under the plate's edge (`DockRoomMove`, `DeckMove`). It is drawn from recordings
  of the two arrangements, so nothing is laid out on the way, and it is one step below Android 10 and with
  animations off. When the Dock's height changes with it, the rows above ride on its top edge, those below
  stand (`DockRowMove`); the top bar changes in one step.
- **The Assistant's widget (2026-12-29).** The Go to Assistant button became a widget that shows what the
  Assistant is doing and lets the user answer it from any page (glossary, "Assistant's widget"). It is told
  by the engine, not by the page, and does not start the engine. It draws only while it goes from one state
  to the next: a status that moved on its own would be looked at all day and cost a frame each time.
- **A button's hint has no Edit Dock (2026-12-29).** The row stood between the words and the button, 44 dp of
  it, so the words read far from what they explain. The card stands 4 dp from the button. Edit Dock is in
  edit mode and in a held app's menu.
