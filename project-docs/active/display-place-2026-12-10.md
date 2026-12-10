# The Display place (2026-12-10)

Status: decided in part (the developer, 2026-12-10); open points at the end. ADR 0055.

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

## Open

- How it is added: a "Display" choice in the pages view's + (beside Home page and Workspace), then
  dragged to its spot, or placed where the + stood.
- Where it may stand: anywhere among the Workspaces, beside Home's pages, or both; whether it takes
  a Workspace number (proposed: no, it is named "Display" like Home is named Home).
- How it leaves: its card's menu Remove (X11: the display window comes back on the next open;
  Wayland: its app becomes an ordinary window, or closes).
- One at most (proposed), as the display window is one at most.
- The empty place: a short line and the Linux apps to open (proposed), never a black screen.
- Its Dock: the Linux apps layout (Mouse mode, New window, the pill), as a Linux window in front.
- Keyboard and mouse mode: as the display window has them (the frame's keyboard and touchpad swap).
