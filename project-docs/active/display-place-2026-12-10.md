# The Display place (2026-12-10)

Status: decided (the developer, 2026-12-10). ADR 0055. Slice 1 built (merged 045e3caea5); slices 2 and 3 built (branch `feat/display-place-fill`).

## What it is

A **Display place** is a place of its own in the stack, beside Home's pages and the Workspaces, that
the user puts there from Overview. It is the one spot where Linux apps' screen is shown whole. Nobody
has one until they add it: without it, Linux apps open as they do today.

| Backend (Settings › Linux apps › Linux apps open in) | No Display place (default) | A Display place |
|---|---|---|
| X11 Display ("Single screen") | The first GUI app opens the one **display window** after the focused window; later X11 apps show inside it (today). | The X11 display shows in the Display place, never as a window. Opening a GUI app goes there. |
| Wayland Display ("Windows") | Each app opens as its own **Linux window**, tiled by the Workspace's layout (today). | The first GUI app fills the Display place, one window, full size. Later apps open as their own Linux windows, tiled as the user's settings say. When the place's app closes, the place waits empty and takes the next GUI app opened. |

## Decisions

1. **A place, not a window.** It has its own card in Overview and is reached by a swipe like Home and
   the Workspaces. It is not inside a Workspace and does not tile with terminals.
2. **Opt-in.** No install has one by default; an upgrade adds none.
3. **Placed from Overview**, at the spot the user chooses among the places.
4. **X11 without a place keeps today's one display window**; X11 apps never get windows of their
   own.
5. **Wayland's place holds one app**: the first opened, full size; the next ones are ordinary Linux
   windows. An emptied place takes the next app opened, not one already open elsewhere.
6. **Home is not the Display place.** Home is a Home page or Workspace 1 (chosen in Overview,
   2026-12-10).

7. **Added from the pages view's +**, beside Home page and Workspace: it lands where the + stood and
   is dragged like any card.
8. **Anywhere, named, no number**: among Home's pages or between any Workspaces. It is named
   "Display" as Home is named Home; the Workspaces keep their numbers around it. Up and down through
   the stack pass it as one more stop.
9. **The empty place** shows one line ("Open a Linux app") and the installed GUI apps as icons; a tap
   opens that app here. Never a blank screen.
10. **Removing it** (its card's menu): a Wayland app filling it becomes an ordinary Linux window in
    the Workspace in front; nothing closes. With X11 the display window comes back on the next open.
    (Built: the X11 display window goes to the Workspace in front at once, as a Wayland app does,
    because closing the display window stops the display and its apps.)

## Still to settle while building

- One Display place at most (proposed, as the display window is one at most).
- Its Dock: the Linux apps layout (Mouse mode, New window, the pill), as for a Linux window in front.
- Keyboard and mouse mode as the display window has them (the frame's keyboard and touchpad swap).

## How slice 1 is built

- **A Workspace of its own kind.** The place is a `TilingWorkspace` flagged as the Display place in
  the stack's list of Workspaces, so its level is its position: swiping, Below or Beside, dragging in
  the pages view and the saved desktop treat it as they treat a Workspace (the developer, 2026-12-10:
  one way of placing things). `TilingStack.shownNumber` gives every other Workspace the number it is
  shown with; labels, the bar, the palette, window menus and `workspace.go.N` / `window.send.N` use it.
- **One at most** (the proposal, taken): the + offers Display only while there is none.
- **No window opens into it yet**: a window aimed at it opens in a new Workspace, and Send to and
  Overview drops leave it out. Slices 2 and 3 change this.
- **Removing it** leaves what it holds as an ordinary Workspace (nothing closes); with slice 3 the
  app it holds goes to the Workspace in front instead.
- Adding it from the pages view is an Undo step; removing it is not (nothing is lost).

## How slices 2 and 3 are built

- **One window, filling the place.** The place holds at most one window, shown at the room's full
  size with no title bar (as a maximised window stands, the bar still shown; `ShownLayout.maximisedOf`
  owns it, so the landing frame predicts the same), and it is not split, floated or put away: the X11 display's
  window, or the first Linux app opened. Its Dock is the Linux apps layout, because the window in
  front is a Linux one; mouse mode and the keyboard swap live in the window's content, not its
  title bar, so they stay.
- **What goes in.** X11: opening the display (a Linux app's launch, the empty place's icons) puts
  the display window in the place and goes there; adding the place while a display window is open
  elsewhere moves it in. Wayland: a Linux app the user opens fills an empty place; the next ones
  open as today. A window already open elsewhere never moves in by itself, and nothing else can be
  joined to, sent to or dropped on the place.
- **What comes out.** Closing the window leaves the place empty and in front, showing the apps to
  open; Send to takes it to a Workspace and empties the place. Removing the place sends its window
  to the Workspace in front (with the place itself or Home in front, the one last in front; Workspace 1 when there is none), as an ordinary window, and the
  view goes with it when the place was in front. This holds for X11 too: the display window shows
  at once in that Workspace rather than waiting for the next open, so nothing the user was looking
  at disappears.

## Slices

1. The place: in the stack and the saved desktop, added from the pages view's +, dragged, removed,
   swiped to, its card in both Overviews, the empty place with the apps to open.
2. X11 Display shows in it (built).
3. Wayland: the first app fills it, the next ones are windows, an emptied place takes the next (built).
