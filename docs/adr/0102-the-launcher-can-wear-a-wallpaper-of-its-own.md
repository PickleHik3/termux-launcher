---
status: accepted
date: 2026-10-21
---

# The launcher can wear a wallpaper of its own

People who use the launcher as a terminal and keep another home app do not want a terminal theme to repaint their phone.

## Decision

1. **While the launcher is not the home app, the picker sets a picture for the launcher alone**, unless "Also set as phone wallpaper" is ticked. The picture is the same exact copy as any other, with the mark `wallpaper_app_only`. While the mark holds and the copy is there, the launcher draws that picture whatever Android shows. Setting one for the phone ends the
   mark, and a mark without its copy counts for nothing.
2. **The window then stops asking for the phone's wallpaper** (`FLAG_SHOW_WALLPAPER`, `WallpaperBackdropPolicy.showsSystemWallpaper`): another picture would flash for the frame or two before the launcher's own is drawn.
3. **The colours follow this picture**: the themes, the terminal's Wallpaper colours, the exported palettes, the keyboard. Its seed is taken once, as it is set, and stored with the copy's stamp, so an activity decodes nothing as it starts (`WallpaperColorSource`, `LauncherSchemeTheme`). Android sends no change for a picture it never got, so the
   launcher checks its colours wherever it reads the wallpaper again, by what was decided and not by what loaded, or a failed load would start it again and again.

## Rejected

- **A second file for this picture**: every reader of the exact copy would have two paths to choose between.
