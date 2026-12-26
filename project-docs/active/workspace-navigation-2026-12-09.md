# Workspace navigation: one way to move, make and manage Workspaces

Decided with the developer on 2026-12-09 (grilling page `.lavish/grill-workspace-nav.html`, with a
clickable prototype). Words follow ADR 0054: a **Workspace** is a numbered screen of windows, a
**window** one phone-sized screen of panes (the code's bay), a **pane** one shell or Linux app.

## Why

Four entries overlapped: a flick or a hold on the four-arrow button (the joystick and its map), a
tap on the front Workspace's number (the same map), a hold on the number (the Workspace menu) and
a hold on the Dock (Overview). The map showed a Workspace with one terminal as two items, a number
and a tile. "Swipe on the Dock to move" was built but shipped switched off.

## The gestures

> Since 2026-12-23 a swipe on the Dock drags the screen instead of flicking one pane
> ([dock-drag-navigation](dock-drag-navigation-2026-12-23.md)). The four-arrow button's flick, and
> Directional swipes, still follow the tables below.

| You do | Where | What happens |
|---|---|---|
| Flick | Anywhere on the Dock outside the apps row, and on the four-arrow button | The focus moves one pane that way. One flick is one step. |
| Hold, slide, let go | The same places | Overview rises in the command palette's frame. The pick moves one Workspace per notch of travel, starting from the Workspace in front. Letting go lands there; letting go on + makes a Workspace. |
| Tap the front Workspace's number | The Workspaces capsule | Overview opens and stays: a tap on a row goes, a drag reorders, a hold opens its menu, a scroll makes the frame taller. |
| Tap another number | The Workspaces capsule | Goes there, as before. |
| Hold the front number | The Workspaces capsule | The Workspace menu, with Close added. |
| Tap the four-arrow button | The button | Navigation mode on or off, as before. |

`gestures.dock_swipe` is on by default. Since 2026-12-12 a swipe on the Dock follows the finger
(a swipe left brings the pane on the right) and the four-arrow button's flick still points the way;
`gestures.dock_swipe_direction` ("Point the way") turns Dock swipes back to the flick's direction. Its exemptions stay (`DockSwipePolicy`): the apps row, a
key's own swipe-up, Search's A-Z slide, a Dock row that turns pages, edit mode.

## Where one flick goes

The flick and the keys' pane focus (leader+arrows) are one rule, `TilingDesktop.moveFocus`.

| The focused pane is | Workspaces Below Home | Workspaces Beside Home |
|---|---|---|
| beside another pane that way | That pane. | That pane. |
| at its window's side edge | The next window, on the pane nearest that edge. | The same. |
| at the Workspace's side edge | Stops. | The next Workspace; left goes to the one before. |
| at the window's top or bottom | The Workspace above or below. | Stops. |
| in the last Workspace, flicking on | Stops. | Stops. |
| on Home | Sideways turns Home's pages. | The same. |

A flick never makes a Workspace.

## Overview

- **Frame**: the command palette's frame, standing on the Dock. It shows about three rows and grows
  to the screen's height on a scroll, or when a held finger slides past them.
- **A row** is one Workspace, drawn as niri's overview draws it: its number, then every window
  small in a strip across, each with its panes; the window in front is ringed. A Workspace with one
  window and one pane is one item.
- **Order**: Home first; + (the empty Workspace) last, nearest the thumb.
- **Making a Workspace**: only the + row. It opens a terminal at once.
- **Managing**: a drag reorders (Home and + stay put); a hold on a row opens the Workspace menu
  (Auto tile, Save Workspace, Close).
- A Workspace whose last pane closes is closed, and the Workspace before it comes to the front.
- It replaces today's full Overview sheet. `overview.toggle` opens it to stay.

## What goes

The joystick and the navigator map (`SwitcherMap`, the joystick half of `SwitcherView` and
`Switcher`, `JoystickSteps`' repeat), the New pill, and the Overview sheet's page strip.

## Assumed, not ruled on by the developer

- Saved Workspaces lose their row with the old sheet. Proposal: a hold on the + row lists them.
- Under Beside Home the Overview rows still stack, because the thumb comes up from the Dock.
- A Workspace's number is its place in the order, so numbers shift after a reorder or a close.
- The frame's glass and sizes are the palette's; not yet checked on pong.
- The Workspaces reel item is untouched.

## Slices

1. Done on `feat/workspace-nav`: the flick moves one pane through `Switcher.Host.stepFocus`
   (the desktop's `moveFocus`), never opens a Workspace; `gestures.dock_swipe` on by default.
2. Overview in the palette's frame: the strips, the hold-and-slide pick, the + row.
3. The tap on the front number, the row menu with Close, drag to reorder.
4. Remove the map and the old sheet; a Workspace closes with its last pane. The joystick is
   already gone: a hold on the four-arrow button is the bar's hold and opens today's Overview,
   so slice 2 has one door to replace. **The map is gone (2026-12-13,
   `feat/switcher-map-removal`):** a tap on the place badge, its More and the bar's accessibility
   action open today's Overview to stay; a mark carried up off the Dock holds its slot (Overview's
   drag moves a pane to another Workspace); `SwitcherMap`, `SwitcherView`, `SwitcherGesture`, the
   New pill and the Switcher's Back layer went with it. The old sheet stays until slice 2 replaces
   it.
