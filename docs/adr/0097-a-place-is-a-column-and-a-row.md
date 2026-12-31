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
2. **A step is a fixed share of the screen**, an eighth to the side and a tenth down, whatever else is open, and less
   where the picture has not that much left: two steps to the right or down reach its edge at the soonest, one to the left.
   Past the edge its last part stays: a place never changes its part because of another one.
3. **The picture goes with the slide**, the windows' too. Where a place gets another number with no slide (a window closed
   left of it, a tab of folded windows, a Home page less) the picture glides there on a page's spring.
4. **Folded, every pane is a window of its own** and counts as one, as the capsules do. A split counts as one window.
5. `WallpaperPan` is the one writer of where the wallpaper stands. A video, a shader and the Starfield look read the same
   column and row.

6. **Where the wallpaper moves, a photo opens larger, with Home on its middle**: one column left of the home view, two
   right of it, two rows below it and as much above (`WallCanvas.roomInto`). A photo of the screen's shape stands 1.4 times
   as large. So Home shows the middle of the picture, where its subject mostly is, and what is above it only makes that so.
7. **How far a photo moves is the user's, by the zoom in the framing step.** It opens as above; zoomed out until Home shows
   the whole photo, the steps shrink until it stands still; zoomed in, the steps stay as long as they are and more places
   have a part of their own. What is framed there is what Home shows, and the record says so (`WallCanvasRecord.roomChosen`).
   A framing without that mark (from before, or framed with Parallax off) is given the room of 6 when it moves, worked out
   from it each time (`HomeViewPolicy.shown`): what is stored stays the user's framing, and with Parallax off, or the phone
   on its side, the photo stands as it was framed. A Depth effects photo follows the same rules and has its layers' margins
   around it as well, also where the user chose the room, or its layers could not follow a tilt; so it stands up to 3%
   larger; its cut holds what both views need, so the switch needs no new cut.
   Videos and shaders keep their own framing.
8. **The widget behind a photo's subject is Home's and the Assistant's.** The photo goes down with the Workspaces, which
   would leave the widget cut off under the status bar; it fades out on the way to a Workspace, in
   the picture and in glass alike. This ends "it shows on every screen" (2026-12-19).

## Rejected

- **The reach shared between all open places**: more movement with few places open, and no place that keeps its part.
- **A step as wide as the screen**: a wall for three pages and four Workspaces would show a tenth of a photo at a time.
- **Writing the larger framing over the stored one**, as the re-fit of ADR 0047 did: it took the user's framing away, had to
  know in time what kind of wallpaper was being set, and could not be undone by switching Parallax off.
- **Home at the top of the picture**, so that four Workspaces have a part of their own in a photo of the screen's shape:
  Home then shows mostly sky.
- **Longer steps when zoomed in**: more movement, and fewer places with a part of their own.
- **A least zoom that always keeps the room**: Home could not show a photo whole while Parallax is on.
