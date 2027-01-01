---
status: accepted (the developer, 2026-12-10)
date: 2026-12-10
---

# 0055. The Display can have a place of its own

Amends ADR 0037 §1.

## Context

ADR 0037 made the X11 Display a window like any other and retired the Display page kind: one
display window at most, opened beside the focused window. Under Wayland each app is its own Linux
window. The developer wants a dedicated spot for Linux apps' screen, put where they choose, without
taking today's behaviour from anyone who does not ask for it.

## Decision

1. A **Display place** may stand in the stack as a place of its own, with its own card in Overview,
   reached like Home and the Workspaces. The user adds it from Overview at the spot they choose; no
   install has one by default.
2. With X11 Display, the X11 display shows in the Display place instead of a display window.
   Without the place, the one display window stays as ADR 0037 has it.
3. With Wayland Display, the Display place holds the first Linux app opened, full size; later apps
   are ordinary Linux windows tiled by the Workspace's layout. When the place's app closes, the
   place takes the next app opened.
4. The Display place cannot be home: home is a Home page or Workspace 1.

## Consequences

- The glossary's "no Display page" and "avoid: Display place" give way to **Display place** as the
  name of this opt-in place; the display window keeps its meaning for X11 without one.
- `PageKind.DISPLAY` is not revived for the wall: the place is the tiling stack's.
- The open points (how it is added, where it may stand, how it leaves, the empty place, one at most)
  are listed in `project-docs/active/display-place-2026-12-10.md`.
