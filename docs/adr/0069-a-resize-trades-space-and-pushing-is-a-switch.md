---
status: accepted
date: 2026-12-22
---

# A border trades space, and pushing is a switch

People who know a tiling window manager expect one pane to gain what the other loses. Pushing keeps every pane's size, so no program draws itself again, but a pane leaves the screen, and not everybody knows how to get it back.

## Decision

1. **Fit panes is a switch of each Workspace**, on by default and kept with it.
2. **On, every border trades**: one side gains what the other loses, and all panes stay in view. Dragging back undoes it exactly.
3. **Off, a border pushes where there is somewhere to go**: the window's outer one, and one between side-by-side panes that together are as wide as the window. The pane behind the finger grows, and the others slide aside at their own size, fade at the edge and come in when focused. Every other border
   trades, because a pushed pane could only go over the next one.
4. **Turning it on fits what was pushed**, in proportion.
5. **A trade stops at a least size**: six rows, and ten columns, which is half of what a split needs. Where the room is too small for that, a border keeps a third of it to move in.
6. **The size keys follow the same rule.**

Which borders push goes by how the window lies. With the phone turned, a push is fitted and stands again when it is turned back.
