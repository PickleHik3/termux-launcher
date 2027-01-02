---
status: accepted
date: 2026-11-27
---

# Every shell and every Linux app is a pane in one stack of places

Terminals and Linux apps stood in different groupings and obeyed different rules, and a gesture meant something else at each level. The developer wants one Linux desktop built round terminals, in the
shape of Hyprland and niri, on a phone held in one hand.

## Decision

1. **A pane is one shell or one Linux app**, the same kind of tile either way. The X11 Display is a pane too.
2. **Panes belong to numbered Workspaces**, one under another, with Home at the top and an empty Workspace always waiting at the end. Sideways moves among a Workspace's windows, up and down between places.
3. **Any pane can float** above its Workspace or a Home page. Pin shows it on every Workspace.
4. **The Assistant is no pane**: it is a page beside Home ([0043](0043-the-assistant-is-a-page-beside-home.md)).

## Consequences

- Every kind wears the same glass, corners and mark of focus.
- Only the Workspace in front and its neighbours hold views and surfaces. The other shells run on without one.
