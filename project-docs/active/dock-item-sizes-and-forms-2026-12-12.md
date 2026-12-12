# Dock items: shipped sizes and forms (2026-12-12)

The developer's decisions of 2026-12-12, from a review of every Dock item at every size (grill
board `.grill/dock-items-review`, rounds 1-4, confirmed "Yes, this is the spec"). It follows the
canvas model (free widths, rows snap) and replaces the size table of
`dock-items-by-size-2026-12-09.md` where they differ.

Pictures of today's drawings: `~/reports/dock-items-gallery-2026-12-12/` (rendered off-device from
the app's drawing code at c8dfa85ae9, fixed sample data; Open windows and the reel re-rendered at
fb2791016b). The sketches of the new forms are in the board's rounds 2-4; they are sketches, not
app renders.

## Rules for every item

- **Shipped sizes.** Each item ships a few named sizes. Free resize picks the nearest one that
  fits.
- **One part stretches.** Spare width goes to one named part of the drawing (bars, title, progress
  line, hours, the list). Text and glyph sizes hold.
- **Glyph at every size.** A reading never shows a bare number: its glyph is always there.
- **Empty tiles.**
  - Now playing draws nothing when nothing plays. Its note glyph shows only in the Dock editor.
  - A Notifications list draws nothing when empty. The bell (and the icon row's bell) stays: it is
    a button.
  - Weather keeps its cloud and says "No weather yet" in tiles of two lines and more.
- **No hidden grid.** Forms stop switching at tenths of the Dock width
  (`DockCellLayouts.cellsOf`, `DockItemForm.of`). Each size has a least width and height in dp.

## CPU, Memory, GPU, Battery: four sizes

| Size | Shows | Stretches |
|---|---|---|
| Value | glyph and number | nothing |
| Meter | glyph, number, thin meter | the meter |
| Ring | ring with glyph and number in it | the ring, with the tile |
| History | glyph, name, number, the last minute | the bars |

- Battery's History shows its level line, time left and heat in place of bars. Not checked:
  whether Android gives a time-left figure on pong; without one the line shows only the heat.
- Minimal follows the same four sizes with its own quiet drawing.

## Notifications: three sizes

| Size | Shows |
|---|---|
| Bell | bell with a count; a button |
| Icon row | app icons from the left, as many as fit, then "+n" |
| List | 22 dp rows (icon, sender, text), as many as the tile is tall |

The list is not tied to Dock lines.

## Open windows

Checked against `windows-and-workspaces-2026-12-12.md` and the code at fb2791016b: one entry per
window of the Workspace in front, never per pane.

- One line: a tab per window, its split picture then its name or number.
- Two lines and more: a miniature per window, the focused pane lit, name or number under it.
- A window with no name shows its number (1, 2, 3 across the Workspace). This answers open
  question 1 of the windows spec for the Dock row.
- A window of one pane shows its kind's glyph in the picture.
- Tap goes to the window; hold opens Rename and Close. As today.
- A Workspace not laid out in windows keeps one entry per pane; Floats and minimised panes get none.
- On Home: the Home pages, spread over the width.

## Home and Workspaces: two sizes

| Size | Shows |
|---|---|
| Reel | narrow tiles; fills the tile's height; one line shows only the place in front, with small arrows (no half-cut neighbours) |
| Place name | wide one-line tiles; the place in front by name, with a rail of dots for the others |

This changes the 12-12 decision "always its vertical variant, at every size". Workspaces still
read up and down in both sizes. The Map (every Workspace as a row of its windows) was offered and
not chosen.

## Fixes, drawings kept

- **Weather.** No cut-off words at 40% x 3; hours show from 40% x 3; every form starts at the
  left; "No weather yet" in tiles of two lines and more.
- **Now playing.** The cover is as tall as the tile allows; the title takes spare width, then the
  artist; no cut title at 20% x 1; nothing playing draws nothing.
- **Clock.** Faces: Analog, Slab, Flip, LCD, LED, Minimal. Numerals and Tape go. Each face scales
  as one piece; the date sits right under the time; the clock starts at 20%; a face that cannot be
  read at a size does not show there.

## Order

1. Size rules: least sizes in dp, the stretch part, no tenths.
2. Readings, four sizes.
3. Open windows, then Home and Workspaces.
4. Notifications list.
5. Fixes: Weather, Now playing, Clock.

## As built

Least widths, dp (`DockItemForm`, `WindowPips`, `WorkspaceReelGeometry`); heights are Dock lines.

| Item | Size | From |
|---|---|---|
| Readings | Value | any width |
| | Meter (one line), Ring (taller) | 60 |
| | History | 140 |
| Weather | Line with condition, Detail (two lines), Hours (three) | 150 |
| Clock | Time and date (one line), Face and date (taller) | 150 |
| | Date and next alarm (three lines) | 190 |
| Now playing | Title and play (one line), Cover and title (taller) | 110 |
| | Three buttons | 190 |
| | Progress line (three lines) | 230 |
| Notifications | Icon row | 60 |
| | List (two lines and taller) | 150 |
| Open windows | Tab with its words | 44 a window |
| | Miniature (two lines and taller) | 40 a window |
| Home and Workspaces | Wide reel | 64 |
| | Place name | 110 |

- A clock saved on Numerals or Tape wears Slab (the setting's default).
- A swipe that stays inside one window's tab still goes one window along.
- Minimal's Value and Meter are a caption over a meter with no number, as its one-line drawing was;
  its Ring and History carry the number.
- Down the landscape rail an item is as wide as its column is thick, so it wears the forms of that width.

## Not decided, on purpose

- A-Z letters, Pinned apps and Text size were not reviewed (A-Z did not render off-device).
- The clock's date read "SatDec12" in the off-device render; may be the renderer only. Check on a
  device.

## A-Z, Pinned apps and Text size (second review, 2026-12-12)

The developer reviewed the three items the first round left out (grill board session
`dock-items-review-2`) and confirmed:

| Part | Rule |
|---|---|
| Pinned apps, taller | Icons keep their one-line size; each line of height holds one row of icons. A page holds rows × the apps of a row. |
| Pinned apps, one page | With one page and no page marks the icons stand in the middle of the item. |
| Pinned apps, nothing pinned | The item draws nothing in the Dock; the Dock editor shows its glyph, dim. A carried app brings the plate back as its target. |
| A-Z spacing | Folded, every gap of one kind is equal from end to end, and the row keeps an inset at both ends. The same letters stand. |
| A-Z sizes | 30%, 50%, 70% and 100%, one per letter set; the item still resizes freely from 30%. These are the widths the fold changes at, not stops the resize snaps to. |
| Text size | The item is retired: a saved one is read as the Switch text size button, at its saved width. |

As built (`AppDeckLayout`, `AzFold.place`, `DockLayoutText.readItem`):

- Rows share the item's height above the page marks, whose band is 11 dp under rows (17 dp under
  one row). Two lines are a few dp short for two 34 dp icons above that band, so the icons of rows
  shrink as far as they must, never under 85%; three lines draw them whole. With the smaller icon
  a row may hold one app more than the one-line row.
- An item's apps fill a row before the next; apps that fit one row of a tall item stand in one row
  in its middle.
- Rows draw no reflections: one would lie on the icon below.
- The stored Apps per page counts the apps of one row.
- A pin parted by a carried app slides to the next row's start from a row's end.

Left open: the rows' icon size and gap, and the A-Z inset, on a device.

