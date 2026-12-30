---
status: accepted
date: 2026-12-08
amends: 0050 (its "window" is a pane, its "bay" a window, in user words and action ids)
---

# Three words, one action set

Spec: `project-docs/active/action-set-2026-12-08.md`.

The actions grew in three eras (v1's classic panes and sessions, Terl's scrolling columns, Terl's
bays) and none retired the last era's ids. The list carried tools that did nothing any more
(Centre column, Join or leave column), five ids for one Overview, and four words (session, window,
column, bay) for the same three things.

## Decision

1. **The multiplexer has three words**: a **Workspace** is a numbered screen of windows, a
   **Window** is one phone-sized screen of panes (Terl's bay, v1's window), a **Pane** is one shell
   or Linux app (Terl's tile, v1's pane). Session, column, bay and tile are not user words; bay
   stays a code word (`Bays`, `BayPlacement`), and so does `TilingWindow` for a pane.
2. **Classic mode is retiring.** Actions only the classic split tree runs are cut. An action both
   modes have is one id that does the right thing in either.
3. **An action's id, its constant and its title use the same words**: `pane.width_increase`,
   `TOOL_PANE_WIDTH_INCREASE`, "Increase pane width".
4. **Old ids resolve through one table**, termux-shared `tools/ToolAliases`: binding files, extra
   keys, Dock buttons, keyboard swipes and the scripting API all canonicalise through it, and no
   list offers an old id. The directional tools (`pane.focus_direction`, `pane.move_to_edge`,
   `pane.resize`) resolve with their argument to the direction's action. Under Terl an old
   binding line naming a classic orientation split is ignored, so it cannot take Leader+V from
   Float.
5. **The scripting API keeps its names** (`pane.open`, `window.open`, `/v1/windows` and the
   rest): outside scripts call it, and renaming it needs its own compatibility plan.

## Consequences

- A stored key, Dock button or binding line naming an old id keeps working, as its successor.
  One naming a cut id with no successor does nothing, as an unknown id always has.
- The Terl chrome's own strings (the titlebar's window card and menu, notices) still say window
  for a pane until a string sweep follows.

## Amended 2026-12-08: Root shell is cut

`pane.root_shell` (Root shell) was kept unchanged by this pass. The Dock editor polish
(`project-docs/active/dock-editor-polish-2026-12-08.md`) cuts it, with its command and strings: it
has no successor, so a stored key, Dock button or binding line naming it does nothing, as an
unknown id always has. The root lane's other actions (restart, app stop and freeze, the
`launcherctl` root routes) stay.

The numbered actions (`workspace.go.N`, `pane.go.N`, `pane.send.N`) run from 1 to 15, up from 10:
the Dock's number buttons carry any of them. The default chords still reach 1 to 10.

## Amended 2026-12-12: the code says the three words

The developer asked that the code stop saying bay, so agents meet the words users meet. A bay is
a window in the code too (`Bays` became `Windows`, `BayPlacement` `WindowPlacement`), and what the
code called a window is a pane (`TilingWindow` became `TilingPane`, `WindowKind` `PaneKind`,
`WindowSpec` `PaneSpec`, and the pane's other types, members and locals with them). Linux, Display,
Android and Classic windows keep their names. Nothing the app stores changed: saved JSON and
preference keys, action ids and enum names that are stored. One string did: the Workspace card's
first tab, which styles the panes, says Pane, not Window. Point 3's
"bay stays a code word" no longer holds.

Amended 2026-12-30 (ADR 0083): the plan point 5 waited for has landed. `launcherctl` and the local API list and open
real windows, name Workspaces, and take the options they used to ignore.
