# Terl tiling rework: keys tile like Hyprland, hands move like niri

Decided with the developer on 2026-12-02 (grilled one decision at a time). Amends ADR 0048 §2 and
the control bar's window pips (#486) and folded tabs (#487). Terms are the glossary's.

## Why

From the developer: a new terminal from leader+Return lands in a fixed order (two rows, then the
bottom row splits, then a full screen) that does not feel natural, and nothing opens a full-screen
terminal to the right (leader+Shift+Return opens one to the left). Every new terminal adds a
round button to the bar, which is not what users expect. The folded tabs look like bare surfaces
when everything around them is glass. Terl has no sideways swipe across terminals and no easy
switch for automatic tiling.

## Decisions

1. **New windows from the keys split where you are.** leader+Return splits the focused window
   along its longer side (Hyprland's dwindle). A bay holds three windows in portrait and four in
   landscape; once the focused bay is full, leader+Return opens a new full-screen bay to the right
   of it. leader+Shift+Return always opens a full-screen bay to the right of the bay in front. No
   chord opens one to the left (a drag still can).
2. **By hand it stays niri.** Dragging a window or a gap keeps ADR 0048 §3 (push, do not shrink;
   home) and the existing rules for windows outside the view.
3. **Auto tile, per Workspace.** On (the default) follows 1. Off: every new window opens as a
   full-screen bay to the right and the user arranges by hand. Reached from the Workspace
   capsule's hold menu (a switch row) and leader+T; remembered per Workspace.
4. **Number chords follow Hyprland.** leader+N goes to Workspace N (0 = 10); leader+Shift+N sends
   the focused window to Workspace N; leader+Alt+N focuses window N of the Workspace in front
   (what leader+N did).
5. **A sideways swipe on a terminal pages the row.** A horizontal swipe on a terminal window's body
   scrolls the row one bay and focuses what lands. Linux app windows keep their own swipes and use
   the border hold as today.
6. **The bar's left capsule is the Workspaces.** The current Workspace sits expanded on a lit
   glass plate: its number, then its window pips (at most four, then "+n"), the focused window's
   pip filled solid. The other Workspaces follow as plain numbers in the same capsule; a tap goes
   there. The capsule's corners are concentric with the bar (inner radius = bar radius minus the
   inset), so it sits in the bar instead of looking pasted on. No separate pip row.
7. **Folded tabs are glass pills next to the bar.** With the keyboard up the folded tabs float as
   glass pills next to the bar, above a row, beside a rail, and the bar keeps all its buttons
   (amended 2026-12-06: the rail kept Search). _Amended 2026-12-16: folding is a mode, keyboard
   up or down, and the capsules fill a row as wide as the Dock, the focused pane's lit
   (`dock-folders-workspace-view-2026-12-16.md`)._
8. **Drawer.** The ring around the drawer's bottom pill goes. The app picked by a search wears a
   soft glass plate behind its icon and label, with no outline (today: a capsule whose top edge is
   a thick, too-white border).

## Done before this

- A bell or notice from the shell the user is looking at leaves no lasting mark (v2-redesign
  b9d1ca864): attaching a remote herdr core no longer marks the window.
