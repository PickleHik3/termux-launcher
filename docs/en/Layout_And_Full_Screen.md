# Layout and full screen
<!-- asked: how do i change the layout and full screen options | my home screen layout looks cramped and wrong | screen layout options -->

This page covers where things stand and how much room they take: the Dock's form, corners and
margin, the keyboard's height, landscape, the camera cutout and full-screen panes. Everything here
is changed in [edit mode](Edit_Mode.md) or Settings.

(Before 2.0 this was the Appearance editor's Layout tab, with bars you dragged to any edge, minimal
mode and three keyboard types. The Dock now stands at the bottom of every place, and its rows are
arranged in edit mode; see [The Dock](Dock.md).)

## The Dock's form
<!-- asked: how do i make the dock float instead of docked | my dock is stuck to the bottom of the screen | dock form floating -->

On the **Dock** card in edit mode, **Form** chooses:

- **Docked**: the Dock runs flush to the screen's sides and bottom, square at rest.
- **Floating**: the Dock is a card with a margin of air around it.

The Dock's rows, and which of them show with the keyboard down and while typing, are in
**Edit Dock**; see [Arrange the Dock](Dock.md#arrange-the-dock).

## Corners and margin
<!-- asked: how do i round the corners on my windows | my window corners are too sharp and blocky -->

On the Global card's **Shape** tab: **Corner radius** rounds every surface, up to 24 dp, and
**Margin** is the room around the panes. Windows follow Global's corners until you give them their
own on the Workspace card. A small pane rounds its corners less, so its content keeps its room.

## The keyboard
<!-- asked: how do i make the keyboard shorter | the keyboard covers too much of my screen | keyboard height -->

Its height is on edit mode's Keyboard card; **Settings → Keyboard & input → Height and key
spacing** opens the same card. **Form**, on the same card, docks the keyboard along the
bottom or lets it float; the split keyboard of 1.x is gone. See [Keyboard](Keyboard.md).

## Landscape
<!-- asked: how do i put the dock on the left in landscape | in landscape my dock is on the wrong side | landscape dock side | the dock is too big in landscape | smaller dock icons when my phone is sideways -->

In landscape the Dock is a rail down one side of the screen. Edit mode's Dock card has two rows for it:

- **Dock side in landscape**: the right by default, or the left.
- **Dock size in landscape**: how big the Dock and its icons are. Smaller makes the Dock thinner
  too, and your windows take the room. The Dock keeps its own size upright.

When a keyboard leaves the Dock too short for its buttons, they move closer together. If they still
don't fit, the Dock scrolls: slide up or down on it to reach the rest. While it scrolls, sliding up or
down no longer changes Workspace.

On a screen wide enough for two windows side by side, only Home's Dock moves to the side; the
Workspaces keep theirs along the bottom.

On the camera's side, split panes and the Docked Dock and keyboard reach the edge of the screen under the
camera, in Full screen or not. Their text, buttons, keys and Linux apps stay clear of it.

The Dock's size upright is the Apps item's **Icon size** ([Dock](Dock.md)).

## The camera cutout
<!-- asked: how do i fix the camera cutout on my phone | how do I get rid of the gap at the notch | the camera cutout is covering my windows | camera cutout custom -->

**Settings → Workspace → Camera cutout** keeps the rail, floating panes and Overview clear of the
camera: **Automatic** uses where the phone reports it, **Custom** where you place it, for a phone
that reports it wrongly. **Room around the camera** sets how much space is kept.

## Full screen
<!-- asked: how do i hide the dock in full screen mode | full screen mode hid my dock and i cannot get it back | full screen mode -->

- **Full screen** on a pane's card (or leader+`F`) hides the Dock for that pane, leaving a small
  handle to bring it back.
- **Maximised** (leader+`Shift+F`) fills the window with one pane and keeps the Dock.
- **Full screen** on the Global card's **Shape** tab hides Android's status and navigation bars. The top bar
  takes the status bar's place beside the camera; with nothing in the top row, the panes run up to
  the top of the screen. Text always starts below the camera.

See [Workspaces, windows and panes](Panes_Windows_And_Sessions.md#maximised-and-full-screen).
