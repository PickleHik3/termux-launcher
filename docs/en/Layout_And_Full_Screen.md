# Layout and full screen

This page covers where things stand and how much room they take: the Dock's form, corners and
margin, the keyboard's height, landscape, the camera cutout and full-screen panes. Everything here
is changed in [edit mode](Edit_Mode.md) or Settings.

(Before 2.0 this was the Appearance editor's Layout tab, with bars you dragged to any edge, minimal
mode and three keyboard types. The Dock now stands at the bottom of every place, and its rows are
arranged in edit mode; see [The Dock](Dock.md).)

## The Dock's form

On the Dock card's **Appearance** tab in edit mode, **Form** chooses:

- **Docked**: the Dock runs flush to the screen's sides and bottom, square at rest.
- **Floating**: the Dock is a card with a margin of air around it.

The Dock's rows, and which of them show with the keyboard down and while typing, are on its
**Layout** tab; see [Arrange the Dock](Dock.md#arrange-the-dock).

## Corners and margin

On the Global card's **Shape** tab: **Corner radius** rounds every surface, up to 24 dp, and
**Margin** is the room around the panes. Windows follow Global's corners until you give them their
own on the Workspace card. A small pane rounds its corners less, so its content keeps its room.

## The keyboard

Its height is on edit mode's Keyboard card; **Settings → Keyboard & input → Height and key
spacing** opens the same card. The launcher keyboard has one form, docked along the bottom; the
floating and split keyboards of 1.x are gone. See [Keyboard](Keyboard.md).

## Landscape

In landscape the Dock is a rail down one side of the screen (the right by default; the
`bar.rail_side` setting in the [Settings reference](Settings_Reference.md) moves it left).

## The camera cutout

**Settings → Workspace → Camera cutout** keeps the rail, floating panes and Overview clear of the
camera: **Automatic** uses where the phone reports it, **Custom** where you place it, for a phone
that reports it wrongly. **Room around the camera** sets how much space is kept.

## Full screen

- **Full screen** on a pane's card (or leader+`F`) hides the Dock for that pane, leaving a small
  handle to bring it back.
- **Maximised** (leader+`Shift+F`) fills the window with one pane and keeps the Dock.

See [Workspaces, windows and panes](Panes_Windows_And_Sessions.md#maximised-and-full-screen).
