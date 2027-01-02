---
status: accepted
date: 2026-12-10
---

# The Display can have a place of its own

## Decision

1. **A Display place may stand among the Workspaces**, without a number, reached like any other. The user adds it in Overview where they want it. No install has one by itself, and there is one at most.
2. **With X11 the Display shows there** in place of a pane of a Workspace. Without the place it opens as a pane beside the one in focus.
3. **With Wayland it holds the first Linux app opened**, full size. Later ones are ordinary panes, and an emptied place takes the next app.
4. **It holds one pane, full size**, which is not split or floated, and nothing can be dropped on it. Empty, it shows the installed apps.
5. **Removing it closes nothing**: its pane goes to the Workspace in front.
