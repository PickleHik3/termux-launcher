---
status: accepted (the developer, 2026-12-16)
date: 2026-12-16
---

# 0057. The Pinned apps have one design

Amends ADR 0020 (the one icon size
paragraph), ADR 0023 §1 (the Dock design is global) and ADR 0018 §4 (the Dock design in a kind's rest).
Amended 2026-12-23: a switch that is off leaves its room to a bigger Icon size (`AppDeckLayout.largestIconDp`).

## Context

The Pinned apps item came in four designs (Glass tray, Lens beads, Wall strip, Peek glass), after
two more (Taskbar, Prompt line) had already been retired. The picker offered a choice most people
never made. Each design wove into other work: the place crossings, the rest cards, the glass
sampling, the editor's size fields (the Wall strip had an extra row and a height of its own) and
the tests. Every change to the Dock had to be built and checked four times.

## Decision

- The Glass tray is the only design. The stored ids `peek_glass`, `lens_beads`, `wall_strip`,
  `taskbar` and `prompt_line` still parse and read as the Glass tray, and any other stored
  `dock_design` value is ignored. No screen or command writes it; only the one-time upgrade steps
  and the appearance reset still store it (as the Glass tray).
- The Appearance editor's Dock design picker, the `dock_design` layout field and the
  `wall_strip_height` size field are gone, as is the Wall strip's first row.
- Two switches on the Pinned apps item's card (Dock > Layout tab, in edit mode): **Reflection**
  (the mirrored reflection under each pinned app icon) and **Outline** (on screen **Background** since 2026-12-23; off leaves bare app icons,
  with no border or tint plane around the item). Both default on and are kept for each Dock layout
  (Home, Terminal, Display), as lines `bar.<home|terminal|linux_apps>.reflection = off` and
  `bar.<...>.outline = off` in the Dock layout text, written only when off.
- This is not a return of the Reflection slider retired on 2026-12-11: with the switch on, the
  reflection draws at full strength.
- The Dock styles Docked and Floating are unaffected and still resolve geometry differently.

## Consequences

- Users on Peek glass, Lens beads or Wall strip get the Glass tray at the next start.
- The Wall strip's first row and its height size field go with it; the Dock's height follows from
  the icon size alone.
- Layouts that never touched the switches look as before (both on).
- Docs and specs written for the other designs stay as history, each marked as superseded.
