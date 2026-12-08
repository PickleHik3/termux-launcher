# Edit mode: the miniature, the strip and one sheet (2026-12-07)

Status: direction approved by the developer on 2026-12-07 ("direction is good, you can proceed"),
after four prototype rounds and one independent review. No further mockups: the build follows this
text. The last prototype is `edit-mode-miniature-2026-12-07/prototype.html` beside this file (open it
in a browser); the review of it is `edit-mode-miniature-2026-12-07/review.md`. Where the prototype
and this text differ, this text wins: it carries the review's fixes.

Amends `one-edit-mode-2026-12-04.md` (ADR 0052): the things, the journal, Add, the doors, "every
change applies at once" and "Done and Back leave" all stay. What changes is where things are drawn
and reached. Applies under Terl; the non-Terl Appearance editor is left as it is.

## What the user gets

Edit mode shows the whole desktop as a small live picture at the top, a strip naming the seven
things you can change under it, and one sheet of controls at the bottom that never covers what you
are changing. The Dock is arranged like a game inventory: a board of cells, items that take up
cells, hold one to carry it.

## The screen

Top to bottom:

1. **The bar** (one row, at the top): Back, Add, the selection path, Undo, Revert, Done. The same
   controls and labels as today's bar (`WidgetEditBar.forEditMode`); only its place changes. The
   path's last name still opens the list of everything ("On this screen", "Everywhere", with
   search). The path never pushes Done off the screen: it is the one part that shrinks
   (`PathFit`).
2. **The miniature**: the live desktop, scaled about its top centre, with rounded corners. Scale
   0.70 of the room between the bar and the strip when the sheet rests, smaller when the sheet is
   raised (never below 0.40). It is the live shell under a view transform, not a snapshot: no
   bitmap is kept, so there is nothing to evict on leaving. A Linux window whose surface cannot be
   scaled shows its app glyph on a plain pane while in the miniature.
3. **Preview buttons**, a short column beside the miniature: Home, Workspace, Keyboard (offered
   only while a Workspace shows), Command palette. They only change what the miniature shows
   (`EditPlaces`, the editor keyboard, the palette); they select nothing.
4. **The strip**: Global, Wallpaper, Home, Workspace, Dock, Status, Keyboard, in that order, one
   row that scrolls sideways where it does not fit. A tap selects that thing and shows its card in
   the sheet; selecting Home, Wallpaper, Workspace or Keyboard also brings the place that shows it
   (today's `EditPlaces.target`).
5. **The sheet**: the selected thing's card. A handle at its top; two heights, rest and raised
   (drag or tap the handle). Cards with tabs show them as one segmented row under the card's
   name. The sheet stands above the system keyboard when a card's text field takes it.

### Touch on the miniature

The miniature is a preview with large targets, not a place for fine work.

- A tap selects the **surface** under the finger: the Dock (anywhere on it), the status row, the
  keyboard, a window (the Workspace card), a widget (its card), the wallpaper clock, bare Home (the
  Home card), bare wallpaper where no Home page covers it (the Wallpaper card). Dock rows and Dock
  items are not targets here; they are reached in **Arrange** (below) or through the list.
- A widget can still be carried and sized in the miniature (hold, then drag; its handles): widgets
  are large enough. Hit boxes and outlines are computed in the desktop's own coordinates and mapped
  through the miniature's transform, in one place.
- No target is under 44 dp on screen; a surface whose scaled box is smaller grows its touch box to
  44 dp (the Dock and the status row at the raised height).
- The selected surface wears the selection ring in the miniature. The dashed outlines and name
  labels of unselected things go: the strip names them.

## The cards

Every control the build has today stays unless this section says otherwise. Names follow
`docs/GLOSSARY.md`; renames below were chosen by the developer in the prototype rounds.

**Global** (tabs: Look | Shape | Colour | Reading)
- Look: the Look tiles and their ask line ("Use everywhere"); Custom look's Opacity, Blur, Tint;
  Depth, Shine (the Refraction section).
- Shape: Corner radius (was Corners), Padding (was Margin).
- Colour: Theme, Colours from wallpaper (both moved from the Wallpaper card), Tint colour, Terminal
  colours (the scheme row, moved from Workspace › Text).
- Reading: Contrast, Adaptive legibility (moved from Workspace › Text), Display scaling (was Text
  size; it is the one Global text-size value and appears only here).
- All settings stays as the card's last row on every tab.
- Icon pack moves to Home › Icons.

**Wallpaper** (no tabs): crop glyph; Photo | Video | Shader picker with its recents and the shader
edit pencil; Wallpaper tint (was Dim behind windows); Parallax (was Drift); Depth effects row and
its card; Also set as phone wallpaper, with the line "Sets the lock screen and home screen
wallpaper." under it. Theme and Colours from wallpaper moved to Global › Colour.

**Home** (tabs: Layout | Icons): Layout holds Columns, Rows, A–Z letters and whatever else the Home
card holds today; Icons holds Show app labels (was Labels), Icon size, Icon pack, then Monochrome
icons. Widget numerals is removed (only Sans ships).

**Workspace** (tabs: Window | Terminal; Terminal was Text)
- Window: Opacity, Blur (own values, with the follow-Global ring), Rim colour, Corner radius (was
  Corners), Padding (was Gap), Title bar position (was Title bar), Unfocused dim.
- Rim colour is a row of dots: the three Material colours (Primary, Secondary, Tertiary) and a
  fourth dot with a pencil showing the last custom colour; a tap on it opens a text field taking
  `#RRGGBB` or `#RRGGBBAA`. The Rim switch goes: the rim is always drawn. An install that had the
  rim off keeps its look: it is migrated once to its colour at zero opacity. Stored named colours
  (White, Red, Orange, Green, Blue) are migrated to the same colour as a custom hex.
- Terminal: Terminal font size (was Font size), Font (shows the chosen font's name; a tap opens the
  fonts page in Settings), Cursor, Blinking cursor (was Blink), Cursor trail, Screen effect and its
  box (Screen events, Composite signal, Idle animations, Idle glitch rate).

**Dock** (tabs: Appearance | Layout)
- Appearance: Opacity, Blur (own values), Form, Reflection.
- Layout: **Arrange items** (opens Arrange), Cells across, Rows, Row height, Apps per page, Frequent
  apps, Rail side, the three Tools rows, the Terminal↔Linux apps link, Reset this layout, Copy as
  terl.conf. The keyboard glyph in the card's head goes (the Keyboard preview button does that).

**Status** (no tabs): Position (was Stands: Top, In the Dock, Hidden), Width, the pieces Place |
Marks | Readings, Status style, Readings look Lines | Glyphs (was Indicators: Values | Glyphs),
Shows: CPU (was Processor), Memory, Battery, Weather, Now playing.

**Keyboard** (tabs: Layout | Appearance): Layout holds Height, Key spacing, Bottom padding, Width,
Floating height, Split gap, Form; Appearance holds Opacity, Blur and Keyboard style.

**Widget, Depth effects, Wallpaper clock, Several items**: today's cards, shown in the sheet.

Picking a Look while a surface holds an own value asks first, as the glossary says and the build
does today (`buildAsk`).

## Arrange: the Dock as a board

_Changed 2026-12-08 (`dock-editor-polish-2026-12-08.md`): Arrange is the Dock card's Layout tab; the
strip stays, the meter line is gone (the head keeps a typing rows button until the board shows every
row at once), and what this section calls the shelf
is the table._

Opened by Dock › Layout › Arrange items, by Settings › Arrange the Dock, and by picking a Dock item
or row in the list. It belongs to the same family as the rest of edit mode: the same bar, the same
sheet glass, type, chips, steppers and glyph buttons (`EditSurfaceLook`); it is a state of edit
mode, not a second screen.

The layout is prototype 4's (`~/reports/terl-live-editor-2026-12-07/v4/index.html`, stills in
`v4-states/`), as the developer settled it on 2026-12-08 after the first build missed it:

- **The sheet fills the screen** under the bar. Its head is the title "Dock" with a Home | Terminal
  switch at the right, and a keyboard button beside the switch that previews the rows shown only
  while typing.
- **The board** is a panel inside the sheet with side margins, the wallpaper behind it and the Dock
  drawn on it as one smooth surface with a dot in each free cell and no row lines. It carries no
  row numbers. A tap on a free cell aims the next add at it and shows that row's settings (Shows,
  On every page, Add page, Remove row) in the strip under the meter.
- **The meter line** under the board: "22 of 40 cells used" at the left, Cells and Rows steppers at
  the right. There is no "+ Add row" on the board.
- **The strip** under the meter: a hint when nothing is selected; for a selected item its name,
  size, Replace and Remove, and a tap on the strip opens the item's full form (Tap, Swipe up,
  Label, Height) over the shelf, Back returning to the shelf.
- **The shelf** fills the rest and stays visible: every kind that can stand on the Dock as a tile
  drawn at its default size on the dotted ground, its name and its size range under it ("1 × 1 to
  4 × 2"); a kind that may stand once and is placed is dimmed and does not add. A tap adds to the
  aimed cell or the first free place; hold then drag carries a new item onto the board. The shelf
  scrolls; a swipe never adds.
- **Tap** selects an item: a ring in the item's own shape, the size ("2 × 1", columns × rows) inside
  at the top left, and one corner bracket to resize (44 dp touch box). No side handles.
- **Hold, then drag** carries it. A touch that moves before the hold has fired never carries
  anything.
- **While carrying**, the item's picture rides above the finger with nothing behind it; the drop
  outline is drawn at the target cells in the fits colour, or in the error colour with the
  refusal's words. A **bin** appears in the bar's place; a drop on it removes the item. Dragging
  off the board does not remove. Every removal is one Undo step and its notice carries Undo.
- **The bar** in Arrange: Back, the whole path ("Home › Dock › Arrange"), Undo, Revert, Done. No Add.
- Back or the bar's Back returns to the Dock card.

Workspaces and windows are two items: **Workspaces** is the reel (the developer's design, in
`~/reports/terl-live-editor-2026-12-07/inputs/Terl-Workspace-Reels.zip`, to be copied beside this file in wave 5; sizes 1 × 1, 1 × 2, 2 × 1), **Windows** is a bar of tabs, the focused
tab showing its name. These replace the drawing of today's Place and Marks blocks; the model keeps
its two blocks.

## Decided by the developer (prototype rounds, 2026-12-07)

Strip order and scrolling; no split and no full-screen button on the miniature; Keyboard preview
only with a Workspace; a Command palette preview; every rename listed above; Theme, terminal
colours and Display scaling in Global; Rim as dots plus a custom hex; Widget numerals removed;
Blinking cursor kept; no row grips; one smooth dotted Dock surface with inventory sizing; the
Workspaces reel and a separate Windows bar; a Linux window may be a glyph in the miniature.

## Open, to raise with the developer after the first build

- "Display scaling" names Terl's own text size, not the Display app's scale.
- The Windows bar's style: Tabs is built; Glyphs and Pips were the other two drawn.
- Unclear labels the review named: Depth, Shine, Reflection, Adaptive legibility, Rail side.

## Build waves

1. **Shell**: the miniature, the bar at the top, the strip, the sheet hosting today's cards
   unchanged, preview buttons, surface targets. Coordinates mapped in one place.
2. **Dock board gestures** (parallel with 1, in the Dock editor's own classes): hold-then-drag
   carry, the bin, the corner handle, the raised carried item, Undo on removal notices.
3. **Cards**: the tabs, moves, renames and the Rim colour row above, with the two migrations.
4. **Arrange**: the board in the miniature's place, row numbers, the shelf, the meter.
5. **Workspaces reel and Windows tabs.**
6. Device round, `docs/agents/device-map.md` rows for the new screen, glossary terms (Miniature,
   Strip, Arrange, Board, Shelf), ADR amending 0052.

## Hit every surface

Dock styles (the board and the miniature under Docked and Floating); keyboard up and down (the
sheet above the system keyboard; the in-app keyboard inside the miniature); one pane and many;
themes and scheme chrome (all looks from `EditSurfaceLook`, Material roles only); density and font
scale (strip scrolls, tab row and bar stay one line); rotation and theme rebuild (the carry keeps
the selection, the tab and the sheet's height); TalkBack names for every target.
