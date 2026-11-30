---
status: accepted
date: 2026-11-29
amends: 0037 §3 (a Workspace's layout is Auto; Scrolling and Dwindle merge)
amended-by: 0048 (§1: a Workspace is a row of bays filled by a fixed loop; §2 and tab groups stand)
---

# Auto is the one layout

Spec: `project-docs/active/terl-switcher-auto-trackpad-2026-11-29.md`, section A. Builds on ADR 0037.

ADR 0037 gave each Workspace a choice of two layouts: Scrolling (columns, as niri) by default, Dwindle
(as Hyprland) from the Workspace menu, where a split too small to use made the new window a tab. On a
phone in daily use the developer stayed in Scrolling and wanted Dwindle's one good part, tabs, there:
the choice cost a menu, a chord (leader+L) and a second geometry for every feature (drops, splits,
Overview cards), and switching between the two lost tab groups.

## Decision

1. **One layout, Auto**, with no picker: today's Scrolling (a sideways row of columns, a column full,
   half, a third or two thirds wide, two windows stackable in a column) **plus tab groups** that stand
   in the row like a column.
2. **A dropped window's place**: on another window's centre it joins it as a tab group; on its edge
   it goes beside it (left or right a column of its own, top or bottom stacked). The zone glows.
3. **Stored layouts convert on load**: `scrolling` is Auto as it stands; `dwindle` becomes Auto with
   each tile a column and each tabbed tile a tab group, losing nothing. The saved word becomes `auto`,
   which older builds read as Scrolling.

## Considered

- **Keep both layouts, add tabs to Scrolling.** Keeps Dwindle for those who like it, but every new
  feature still answers to two geometries, and no one used Dwindle on the phone.
- **Keep Dwindle's automatic tabbing** (a split too small becomes a tab). In a scrolling row nothing
  is ever too small: a new window can always be a column, so tabs are made on purpose, by a drop.

## Consequences

- `DwindleTree`, `DwindleFit`, the Workspace menu's Layout rows and the `workspace.layout.toggle` tool
  (leader+L) retire; a user's rebinding of it is dropped with a notice.
- Tab strips, built only for Dwindle tiles today, are built for tab groups in the row.
- New-window placement ("New window here", leader+J) has one pure owner, `AutoPlacement`.
