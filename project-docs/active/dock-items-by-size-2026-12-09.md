# Dock items by size, and edit menu polish (2026-12-09)

Confirmed by the developer on the grill board on 2026-12-09 (session `.grill/dock-items-and-edit-polish`,
five rounds). Pictures of the forms: `~/reports/dock-item-sizes-2026-12-09/index.html`.

## Leaving edit mode

- Done leaves and keeps the changes. It never asks.
- Back closes a sheet, a form and a selection first, as before. Then, with no change in the visit, it
  leaves; with changes it asks "Keep your changes?": Keep leaves as Done does, Discard puts the visit
  back to how it opened (the bar's Revert) and leaves, a dismissal stays.
- "Reset this layout" stands at the top of the Layout tab's sheet, at the end of the Grid row, not at
  the end of the tab (the board's head has no room beside the switch and the tools at 411 dp).

## Items by size

Every first-party Dock item takes any width from its least size to the whole row and one to three
lines of height, and shows the richest form that fits. Numbers before a colon are cells wide.

| Item | One line | Two lines | Three lines | Tap |
|---|---|---|---|---|
| Clock | 2: time. 4: time and date. | 2: the face picked. 4: face and date. | 5: face, date, next alarm. | Nothing |
| Weather | 1: glyph and temperature on one line. 4: adds condition, high and low. | 2: large glyph over temperature. 4: adds condition, high and low. | 5: adds the next hours. | The weather card |
| Now playing | 3: title and play/pause. 5: adds previous and next. | 3: cover, title, play/pause. 5: adds artist, previous, next. | 6: larger cover, progress line. | Each button acts; elsewhere play/pause |
| Notifications | 1: bell and count. 2: the waiting apps. 4: more apps, then a number. | 4: the two newest, one line each. | 5: the three newest with sender and text. | Opens the notifications; a line opens that one |
| CPU, Memory, GPU, Battery | 1: glyph and number. 2: number over a meter. 4: adds the last minute. | 2: a ring. 5: number, a second fact, history. | As two lines, larger. | The reading's card |
| Place chip | 1: the square reel. 2: the wide reel. 4 or more: every place in a row. | 1: the tall reel. | 1: every place in a column. | A place goes there |
| Window marks | 2: a mark per window. Wider: more marks before they fold. | Not offered. | Not offered. | A mark goes to its window |

- The clock's face is chosen in the clock's own card: Analog, Numerals and the six bar faces of Home's
  Clock widget.
- The square reel follows where Workspaces stand: up and down under Below Home, sideways under Beside
  Home. The wide reel stays sideways and the tall reel stays vertical.
- No window map in the Dock (Overview has one).
- GPU stays. In the Layout tab's list it is grey when the phone gives no reading and neither Shizuku
  nor root is up; a tap says "GPU needs Shizuku or root on this phone".
- Home's top row stays one line, so items there keep their one-line forms. Classic or Minimal still
  picks the one-line drawing. Under Minimal a reading (CPU, Memory, GPU, Battery) keeps that
  drawing at every size (the developer, 12-09); the weather and the clock grow in both.

## Edit cards

- The Layout tab's Grid row: a raised fill, a chevron, and a panel that stands apart from the sheet.
- Option chips stand on the label's row on every edit card, and under the label only when they do not
  fit.
- "Workspaces: Below | Beside" in the Windows tab by "Title bar position", writing the setting
  Settings already has (`workspaces.place`).
- Beside Home showed a vertical A-Z strip on Home that Below does not: to trace and fix, so both show
  the same Home. Cause not known when this was written.

## Order

1. Back asks, Reset at the top of the Layout tab, the hint card fix.
2. Edit cards: Grid row, chips on the label's row, the Workspaces toggle.
3. Beside Home's A-Z strip.
4. Items may be tall; Weather, the readings, GPU greying.
5. Clock with faces.
6. Now playing with buttons.
7. Notifications, place chip, window marks.
