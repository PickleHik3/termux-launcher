# The Dock

How the Dock works now, for someone changing its code. What the user sees is in
[the guide](../en/Dock.md), why it is so in [the decisions](#decisions), what the words mean in
[the glossary](../glossary/dock.md). Change this page in the commit that changes what it says.

The Dock is the launcher's one bar at the bottom of every place. **The code calls it the control bar**
(`com.termux.app.controlbar`).

## From a stored line to the screen

```
DockLayoutStore ─► DockLayouts ─► ControlBar ─► DockPlacement ─► ControlBarView ─► its drawers
  lines            the model       what is in     which rows,       draws, and       DockButtonDrawer,
  (DockLayoutText)                 front          where             reports touch    DeckDrawer, …
```

| Part | Owns |
|---|---|
| `dock/DockLayoutStore` | The user's lines. A layout is stored only once it differs from what ships (`DockShippedLayouts`), so an untouched one follows the settings |
| `dock/DockLayouts`, `DockLayout`, `DockRow`, `DockItem` | The model. Immutable, no Android |
| `dock/DockLimits` | What a layout may be. `dock/DockRefusal` has the reason and the words for each no |
| `dock/edit/DockEdit` | Every change a user can make: layouts in, layouts or a refusal out |
| `ControlBar` | The controller: reads the place in front, feeds the views, carries out what a touch asks |
| `ControlBarView` | Draws and reports touch. Decides nothing. The [top bar](#the-top-bar) is a second one |
| `ControlBarLayout`, `ControlBarPlacement` | Where the bar stands, and its ride on the keyboard. The second is pure and the one owner of the bottom number |

`ControlBarView` and `ControlBar` are the two biggest files here. Put new behaviour in a class of its
own beside them, as `DockFinger` and `RailScroll` are.

## Layouts

- There are **four** (`DockLayoutKind`): Home, Terminal, Linux apps (on screen: Display) and the
  Assistant's. The Dock shows the one of the pane in front. Linux apps can follow Terminal's.
- A line is `DockLayout.UNITS` (2520) wide and an item has any width. **There are no columns.** The twelve
  cells in Edit Dock are only a landing aid, and are not saved.
- A line is as tall as its tallest item's least height (`DockBands`): a button 44 dp, a status item 32.
- At most 4 rows show with the keyboard down and 3 while typing. A row holding only the A–Z letters does not count.
- A row says when it shows (`DockRow.Show`): always, keyboard down, typing, on top, or, for the letters
  alone, at Home's left or right edge.
- A new kind of wide item is one line in `DockBlock`; a new button is one in `DockCatalogue`. An action
  taken out of the catalogue still runs where a user has placed it.
- `launcherctl config` and `terl.conf` use the same lines (`settings/DockLayoutSettingsAdapter`). A file is taken whole or not at all.
- The Dock never rearranges itself. Only the drawing may leave out a player while nothing plays
  (`PlayerAway`); what is stored stays.

### The top bar

It is a row of the layout that stands at the top of the screen (`Show.TOP`): one page, up to three
lines, anything but the A–Z letters. `ControlBarView.topSpot` draws it, and `TopSpot` holds what differs.
**A value both bars read goes through a `DockFeed` slot**, or a top bar that appears late misses it.

### The Assistant's field

The Dock knows nothing about the Assistant. A page lends it a view through `page/PageDock`;
`DockFieldHolder` stands it over the bar and moves it by translation alone.

## Touch

- `DockFinger` says who has the finger, one owner at a time, by `DockSwipePolicy`. `tiling/ScreenDrag` moves the screen.
- A swipe anywhere on the Dock moves between places, unless what it began on has a swipe of its own that
  way: a key's second action, an app with a notification, rows with pages, the window marks.
- What holding a button does goes by its kind, `DockHold`. A held key acts at once and has no hint.
- On a side Dock that scrolls (`RailScroll`), up and down scroll and do not change place.

## Editing

Edit Dock is a page of edit mode. It never draws a Dock of its own: the real one stands in for it
(`dock/editor/DockEditorStage`), and `DockThings` joins it to edit mode. `DockEditorController` has no
Android in it. Each step is saved at once and is one Undo (`DockEditSession`). `DockParting` decides how
neighbours make room, and the live Dock uses the same answer when a held button is moved.

## What must stay fast

Each of these was slow once:

- **Lay nothing out while something moves.** The keyboard's ride, a slide between places and an item coming or
  going move what is already placed (`ControlBarLayout.ride`, `DockGlide`, `DockRoomMove`). Measure each place's Dock for that
  place, never from the one in front: widgets were laid out again on every trip (`ab062e9ebb`).
- **Place on change, never in `onDraw`**, and keep measured words (`cb9ad56140`).
- **Redraw only for what the bar shows.** Every reading used to redraw both bars, at rest too (`d13c7e05b3`).
- **What moves by itself gets an `ItemNode`**, with its clipping box. Without the node the whole bar was drawn
  again at each step (`95c8a0ba26`); without the box, the glass of its neighbours was made again (`20c652e7e1`: 42 ms a picture, 22 after, on the HTC test phone).
- **Hold a fading Dock as one picture** (`81b861bcab`).
- **A slider's costly effect waits for a pause** in the drag (`72a64d5594`).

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
