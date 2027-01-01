# The Dock

How the Dock works now, for someone changing its code. What the user sees is in
[the guide](../en/Dock.md), why it is so in [the decisions](#decisions), what the words mean in
[the glossary](../glossary/dock.md). Change this page in the commit that changes what it says.

The Dock is the launcher's one bar: at the bottom of every place, or down one side on a phone turned on
its side (the rail). **The code calls it the control bar** (`com.termux.app.controlbar`).

## Before you change it

These break the Dock in ways a first look does not show:

- **One bad stored line drops all the user's Docks**, and the shipped ones stand in. `DockLayoutText` gives no
  layouts on any problem, and it checks what is stored against `DockLimits`. So a tighter limit, or a saved
  word that reads differently, needs a migration.
- **A drawn row's number may not be its stored number.** A steady layout is drawn without its typing rows
  (`DockLayout.atRest`). Map it back before an edit, as `DockItemMove` does.
- **A `DockRow` is a band**, of one or more lines, with pages. The row limits count lines.
- **The rail is placed by a path of its own**: `ControlBarView.placeGridRail`, beside `placeGrid`. It takes no
  lent field, and buttons are not slid along it.
- **A button with typed text, a second action or a label has a name** (`bar.button.<name>`), and every placed copy
  must equal that definition or the save is refused. Change one with `DockLayouts.withButton`.

## From a stored line to the screen

```
DockLayoutStore ─► DockLayouts ─► ControlBar ─► DockButtonRows ─► ControlBarView
  the lines        the model       what is in     which rows,       places the items,
  (DockLayoutText)                 front          how tall          draws, runs the touch
```

| Part | Owns |
|---|---|
| `dock/DockLayoutStore` | The user's lines. A layout is stored only once it differs from what ships (`DockShippedLayouts`), so an untouched one follows the settings |
| `dock/DockLayouts`, `DockLayout`, `DockRow`, `DockItem` | The model. Immutable, no Android |
| `dock/DockLimits` | What a layout may be. `dock/DockRefusal` has the reason and the words for each no |
| `dock/edit/DockEdit` | The edits made in Edit Dock or by sliding a held button: layouts in, layouts or a refusal out. Config lines, the A–Z letters' place, the Drawer switch and the extra-keys import change layouts without it |
| `ControlBar` | The controller: reads the place in front, feeds the views, does what a touch asked for |
| `ControlBarView` | Places the items, draws them and runs the touch. The [top bar](#the-top-bar) is a second one |
| `ControlBarLayout`, `ControlBarPlacement` | Where the bar stands, and its ride on the keyboard. The second is pure and the one owner of the bottom number |

`ControlBarView` and `ControlBar` are the two biggest files here. Put new behaviour in a class of its
own beside them, as `DockFinger` and `RailScroll` are.

## Layouts

- There are **four** (`DockLayoutKind`): Home, Terminal, Linux apps (on screen: Display) and the Assistant's. On Home
  the page in front decides: Home's or the Assistant's. In a Workspace the focused pane does: Linux apps for a
  Linux app or a display, Terminal for anything else. Linux apps can follow Terminal's.
- A line is `DockLayout.UNITS` (2520) wide, and an item has any width from its least up. **There are no columns.**
  The twelve cells in Edit Dock are only a landing aid, and are not saved.
- A row of one line is as tall as its tallest item's least height (`DockBands`): a button 44 dp, a status item 32, Now
  playing 56 (32 with its scrolling title), the apps 68. A row of more lines is at least 44 dp a line.
- At most 4 lines show with the keyboard down and 3 while typing. A row holding only the A–Z letters does not count.
- A row says when it shows (`DockRow.Show`): always, keyboard down, typing, on top, or, for the letters
  alone, at Home's left or right edge.
- **A new kind of wide item** starts in `DockBlock`. To be offered it also goes in `DockPickerCatalogue.WIDGETS`. To be
  drawn at all it needs a case in `ReadingDrawer` or a drawer of its own, and to change with its size, `DockItemForm`. One not
  marked `item()` also needs a case in `ControlBarView.placeBlock`. `DockBlockKindsTest` checks only the first step.
- **A new button** goes in `DockCatalogue`. An action taken out of it still runs where a user has placed it.
- `launcherctl config` and `terl.conf` use the stored lines (`settings/DockLayoutSettingsAdapter`). A file is taken whole or not at all.
- **The Dock does not rearrange what the user made.** Stored layouts change without an edit only when the Drawer
  setting flips (Home's) and in one-time migrations. The drawing may differ: an absent player's room goes to
  its neighbours (`PlayerAway`), and an open chat takes the place of the rows.

### The top bar

It is a row of the layout that stands at the top of the screen (`Show.TOP`): one page, up to three lines,
anything but the A–Z letters. The Assistant's layout has none, so Home's stays over its page.

`TopSpot` holds its place, glass, camera gap and fade. What else differs is spread out: `mTopSpot` branches in
`ControlBarView`, `topSpot()` branches in `DockFeed` (ink, tint, rows, reading), `StatusItems.topRows` (its lines), and
`DockButtonRows.ofTop` with `StatusPlacement` (their heights).

A new value both bars read goes in a `DockFeed` slot, which also reaches a top bar that appears late. The apps, the
case, the corners and the flush edge are set by hand, so `ControlBar.attachTopBar` has to set them too.

### The Assistant on the Dock

The text field is not the Dock's: the page lends it a view through `page/PageDock`. The Assistant's line over the
rows in other places, and the chat that opens there, are lent the same way through `page/PlaceLine`. `DockFieldHolder` moves them by
translation alone. Only the Assistant's widget and its model item are drawn by the Dock's own code.

## Touch

- With Swipe on the Dock on, a swipe moves the screen: up and down between places, sideways between windows or
  Home's pages, and past the last of them to the place beside. What it began on keeps a swipe of its own that way: a
  key's second action, Search's letters, an app with a quick reply waiting, rows with pages, the window marks, the
  four-arrow button, a Workspaces reel that turns, a lent field that scrolls or is being edited.
- `DockFinger` says who has the finger among the Dock's own gestures, by `DockSwipePolicy`. A carry, `RailScroll`
  and `tiling/ScreenDragFinger` take it over from there. The last drives `touch/ScreenDrag`, which moves the screen.
- What holding a button does goes by its kind, `DockHold`. A held modifier locks, an arrow, Backspace, Delete or a Page key
  repeats, and any other key waits for the lift. Only the launcher's own buttons have a hint.
- On a rail too short for its buttons, up and down scroll and never change place. Home's page numbers still slide
  themselves, and with nothing left below, a button's own swipe up works.

## Editing

Edit Dock is a page of edit mode. It never draws a Dock of its own: the real one stands in for it
(`dock/editor/DockEditorStage`), and `DockThings` joins it to edit mode. `DockEditorController` has no
Android in it. Each step is saved at once. Undo holds 50, and steps that belong together, such as a label being typed,
are one (`DockEditSession`). `DockParting` decides how neighbours make room, here and for a button slid on the live Dock.

## What must stay fast

Each commit here fixed a slowdown. Don't bring one back:

- **Lay nothing out while something moves.** The keyboard's ride, a trip between places and an item coming or going
  move what is already placed (`ControlBarLayout.ride`, `PlaceMorph`, `DockRoomMove`). Measure each place's Dock for that
  place, never from the one in front: Home's widgets were laid out again on every trip (`ab062e9ebb`).
- **Keep measured words.** A redraw for an ink step or a press should measure none again (`cb9ad56140`). `DockModelDrawer` still does.
- **Redraw only for what the bar shows.** Both bars used to redraw for readings neither had, at rest too (`d13c7e05b3`).
- **What keeps moving by itself needs an `ItemNode`** (Android 10 and later), as the song's title and the Assistant's sign have.
  Without one the whole bar was drawn again at each step (`95c8a0ba26`). Without its clipping box the glass beside it
  was made again: 42 ms a picture against 22 on the HTC test phone (`20c652e7e1`). A short motion should invalidate only
  its own box (`ControlBarView.invalidatePart`); Home's page thumb and `DockGlide` still redraw the bar.
- **Hold a fading Dock as one picture** (`81b861bcab`).
- **A slider's costly effect waits for a pause** in the drag on a phone that cannot keep up (`72a64d5594`, `editmode/SliderPacing`).

## Tests

They are in `app/src/test/java/com/termux/app/controlbar/`. Start with `DockLimitsTest` and
`DockLayoutTextTest` for the model, `DockSwipePolicyTest` and `DockFingerTest` for touch,
`ControlBarRideParityTest` for the keyboard's ride, and `edit/` and `editor/` under `dock/` for editing.

## Decisions

| For | Read |
|---|---|
| One bar in place of dock, status row and extra keys | [0038](../adr/0038-one-control-bar.md) |
| The layouts are the user's. Its amendments are the history of this page | [0051](../adr/0051-the-dock-is-three-layouts-of-buttons.md) |
| Edit mode, and the Dock's place in it | [0052](../adr/0052-one-edit-mode.md), [0053](../adr/0053-edit-mode-shows-a-miniature.md) |
| One design for the pinned apps | [0057](../adr/0057-the-pinned-apps-have-one-design.md) |
| The Dock is how you move | [0073](../adr/0073-the-dock-is-how-you-move.md) |
| The Assistant's field, and its chat in the Dock | [0079](../adr/0079-the-assistants-text-field-is-part-of-its-dock.md), [0099](../adr/0099-the-assistant-is-one-piece-of-glass-and-a-cursor.md) |
