---
status: accepted
date: 2026-12-31
amends: 0047 decision 2 (the pages share the reach between them), 0044 (a Workspace pans only down)
---

# A place is a column and a row, and the wallpaper shows where it is

The developer wants the wallpaper to be one wall behind the launcher: what stands in the picture tells the user which
place they are in. It could not. The picture's reach was spread over whatever was open, so opening a window or a Workspace
moved every other place's part, a Workspace reached from Home page 2 stood elsewhere than from page 1, and the windows of a
Workspace all showed the same.

## Decision

1. **Every place has a column and a row.** Home page 1 and the first window of every Workspace are column 0, page 2 and the
   second window column 1; the Assistant is column -1. Home is row 0 and the Workspaces go down from it. With Workspaces
   beside Home, Workspace 1 goes on where Home's row ends, and the others hang below it. `WallMap` holds this, nothing else
   works it out.
2. **A step is a fixed share of the screen**, an eighth to the side and a tenth down, whatever else is open. Past the
   picture's edge its last part stays: a place never changes its part because of another one.
3. **The picture goes with the slide**, the windows' too. Where a place gets another number with no slide (a window closed
   left of it, a tab of folded windows, a Home page less) the picture glides there on a page's spring.
4. **Folded, every pane is a window of its own** and counts as one, as the capsules do. A split counts as one window.
5. `WallpaperPan` is the one writer of where the wallpaper stands. A video, a shader and the Starfield look read the same
   column and row.

6. **Where the wallpaper moves, a photo is shown large enough for the first steps**: one column left of the home view, two right of
   it and four rows below it, whatever the user framed (`WallCanvas.roomInto`). A photo of the screen's shape stands 1.4
   times as large. A framing with that room is left as it is, one zoomed in at the photo's edge moves and keeps its size.
   What is stored stays the user's framing: the larger view is worked out from it (`HomeViewPolicy.shown`), so with Parallax
   off, or the phone on its side, the photo stands as it was framed. The framing step holds the same room, so what is framed is what Home shows.
   A Depth effects photo follows the same rule and has its layers' margins around that room, so it stands about 3% larger still.
   Its cut holds what both views need, so the switch needs no new cut. Videos and shaders keep their own framing.

## Rejected

- **The reach shared between all open places**: more movement with few places open, and no place that keeps its part.
- **A step as wide as the screen**: a wall for three pages and four Workspaces would show a tenth of a photo at a time.
- **Writing the larger framing over the stored one**, as the re-fit of ADR 0047 did: it took the user's framing away, had to
  know in time what kind of wallpaper was being set, and could not be undone by switching Parallax off.
