---
status: accepted
date: 2026-12-22
amends: 0048 §3 (a resize pushed on every border, and never shrank a neighbour)
---

# A resize trades space, and pushing is a switch

Builds on ADR 0048 and ADR 0050.

ADR 0048 made every border push: the pane behind the finger grew and its neighbours slid aside at
their own size, so no program redrew. Two things came out of using it. Inside a grid that shares a
window with another pane there is nowhere to slide to: a pushed pane was first drawn over the pane
beyond, then cut off at the grid's edge, and either way looked like a fault. And people who come
from a tiling window manager expect one pane to gain what the other loses; a pane leaving the screen
is not something they know to undo.

## Decision

1. **A border inside a part of a window trades space.** What one side gains the other loses,
   every other pane stays where it is, and dragging back undoes it exactly. (Amended 2026-12-28: with
   Fit panes off, one kind of inner border pushes too, below.)
2. **Fit panes is a Workspace's switch**, on by default for everyone and kept with the Workspace's
   saved form, as Auto tile is. On, a window's outermost border trades too, so no pane ever leaves
   its window. Off, that border pushes as ADR 0048 §3 says. The `pane.fit` action and the
   Workspace's menu flip it.
3. **Turning it on fits what is pushed**, keeping proportions, which is what the action did before it
   was a switch.
4. **A trade stops at a least size**: a pane keeps the height a split needs (six rows, the title row
   and a few lines) and half the width (ten columns), counting every pane on each side. Where the
   room is too tight for that, a border still keeps a third of it to move in.

## Amendment (2026-12-28): panes side by side push off the window's side

With Fit panes off, panes could leave the window up and down but not sideways: two panes over or
under a long one only traded, which the developer met as a fault. So a border between side-by-side
panes that together are as wide as the window pushes as well. The pushed pane has the screen's side to
go to, so it is never drawn over or cut at another pane, which is what point 1 was for. It keeps its
size, dissolves at the side as one pushed down does at the Dock, and comes in when it is focused.
Every other inner border still trades: up and down inside a column there is only the next pane to
push into.

Which borders these are follows how the window lies. With the phone turned, a border that pushed may be
one that trades; its panes are then fitted for as long as it is turned, and the push stands again
when it is turned back, unless that border was resized meanwhile.

## Consequences

- The neighbour's program redraws at its new size, once, when the finger lifts (ADR 0019).
- With Fit panes on a pane cannot be made nearly as tall as its window while the one below keeps its
  size; switching it off gives that back.
- The size keys and Pane size follow the same rule, through the same drag.
