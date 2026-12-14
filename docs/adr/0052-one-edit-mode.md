---
status: accepted
date: 2026-12-05
amends: 0051 (the one door to the Dock editor), 0044 (the name and the place a Layered photo is made)
amended-by: 0053 (the miniature, the strip of surfaces, the Dock arranged on a board); 2026-12-09 (rule 8: each status item stands in one place)
---

# One edit mode

Spec: `project-docs/active/one-edit-mode-2026-12-04.md` (design approved by the developer on
2026-12-04), with its drawn design beside it. Builds on ADR 0031, ADR 0041 and ADR 0051. Applies
under Terl; the non-Terl Appearance editor is left as it is.

Four places changed things on the screen, each with its own touch handling, its own bar, its own
Undo and its own picker: edit mode (the surfaces' cards), widget editing on Home, the Dock editor
(a full screen of its own, ADR 0051 §7) and the wallpaper picker. A user holding empty space could
not know which of them they would get, and a change made in one could not be undone from another.

## Decision

Spec sections "The rule: tap the thing" and "Decided (developer, 2026-12-04)".

1. **One edit mode where you tap the thing.** Everything on the screen is a **thing**: the
   wallpaper, the status bar, a widget, the Dock, a row of it, a button in it, the keyboard, a page,
   the wallpaper clock. A tap selects the smallest thing under the finger and raises its **card**
   low on the screen; a drag moves it; its handles size it; a hold on a second thing adds it to the
   selection. A tap on empty space clears the selection. One touch owner in the editor layer
   dispatches each touch to the thing under it.
2. **A thing gets a card.** Widgets, the Dock, a Dock row and a Dock button are edited the same
   way: tap, drag, handles, replace, bin. The Dock is edited the way widgets are, so ADR 0051's one
   door to a full-screen Dock editor is now edit mode on the Dock (amended there). The Dock layout
   edited is the one of the page in front; the layout pills go.
3. **One bar and one journal.** The bar is always Add, the selection, Undo, Revert, Done. Every
   change applies at once and goes into one journal of 50 steps that remembers which domain each
   step belongs to and hands Undo back to it. Revert asks each domain to revert. Edit mode's six
   chips go; the selection in the bar names the path (`Dock › Esc`) and opens a searchable list of
   everything that has no place on screen.
4. **The wallpaper is set on Done.** The picker lives in the Wallpaper card and the live screen is
   the preview. A picked picture shows in the launcher at once, goes into Undo, and is set on the
   phone once, on Done. Back leaves without setting it. This ends "no Done-only commit" for the
   wallpaper picture; every other change still applies at once. "Layered photo" is called **Depth
   effects** in the UI, switched on in the Wallpaper card on any managed photo.
5. **One Add sheet** serves the widget picker, the Dock's picker and the pages' add. It opens on
   what fits the selection, and a replace keeps the place, size and row.
6. **Pinch in shows the pages**: the stack over its one wallpaper, where a page is dragged to
   reorder, added, entered, or held for kind, name and delete.
7. **Doors** open edit mode on a thing: holding empty Home (Edit, Add widget, Wallpaper | Float terminal,
   Settings), a widget long press, Settings › Dock layout, Overview's Edit and search.
8. **Where things sit are settings:** the status row stands in the Dock or at the top, never both;
   Workspaces are Below Home (the default) or Beside it.

## Considered

- **Separate editors, kept** (the Dock editor, widget editing and the picker each with its own
  bar). Each is simple alone, but the user picks the tool before the thing, and Undo cannot cross
  between them.
- **The full-screen Dock editor, kept.** The developer's answer was that the Dock and its keys are
  edited exactly like widgets on Home, so a second screen with its own gestures goes.
- **The wallpaper picker as a page over edit mode.** The developer's answer was that it lives in
  the Wallpaper card with the live screen as the preview, and a new picture goes into Undo.
- **Setting the wallpaper at once, as a pick is made.** `ManagedWallpaper.apply` is a blocking
  system set, so each try would cost one; a picture previews in the launcher and is set once.
- **Edit mode's six chips for things with no place on screen.** Replaced by the selection and its
  list, the developer's answer.

## Consequences

- **No bare surfaces.** Every edit surface takes its look from one helper
  (`surfaces/EditSurfaceLook`): glass from the sheets' kind for the bar, cards, Add sheet, list,
  pages view and Wallpaper card, registered once each with the glass service (ADR 0029); the
  physical surface for chips, pills and notes; accent or ink strokes for rings and handles. A
  source-rule test fails on a background set outside it (spec, "Looks").
- **The status row is one row**, in the Dock or at the top, drawn at the top with the Dock's
  glass kind; its items are offered only to the bar that holds it. `StatusPlacement` is its one
  model.
- **Workspaces are Below Home or Beside it**: one axis rule read by tiling, the pages view and the
  wallpaper. Workspaces can be reordered; the waiting one stays last.
- The Dock gets refusals as translated strings shown at the drop point, and a block's width and
  readings live on its card.
- Edit mode's overlays, `EditModeWallpaperPicker` and the Dock editor's own screen and touch
  policy are removed; new activity-facing behaviour goes through a `ThingProvider` and a
  `ThingCard`, not `TermuxActivity`.
- A Workspace removed from the pages view is not an Undo step, and a Home page holding an app
  widget cannot be put back by Undo (the widget id goes back to Android on removal).
- Open, to measure on pong: Depth effects memory, glass under the cards, and Beside against the
  Workspaces capsule swipe, edge swipes and keyboard transitions.

## Amended 2026-12-08: the editor's surfaces are solid

Spec: `project-docs/active/dock-editor-polish-2026-12-08.md`. Edit mode's bar, cards, list and the
Dock's picking sheet wear the solid edit sheet, not the sheets' glass: their controls have to read
over any wallpaper and any Look being tried, and the miniature is where the Look shows.
`EditSurfaceLook` stays the one helper. A card's rows are set apart by even spacing, with no line
between them, and the sheet's fill runs under the system navigation bar. In the miniature the Dock
stands as it does outside the editor (the rows that hold something); every row and the page line
belong to the board.

## Amended 2026-12-09: each status item stands in one place

Rule 8's first half is replaced. Status is no longer one row that stands in the Dock or at the
top: each status item (Place chip, Window marks, CPU, Memory, GPU, Battery, Weather,
Notifications, Text size, Clock, Now playing) is an item of Home's Dock layout and stands once,
in a cell of the Dock or of the top row. The top row is a row of that layout which holds status
items only and shows at the top of the screen while it holds anything. The status bar's card, its
strip entry, its Position, Calm | Expressive, Glyphs | Values and readings switches are gone; one
choice, Status look (Classic or Minimal), stands in the Layout tab's Grid row (amended
2026-12-12: the choice is gone, the status items draw Classic only). `StatusPlacement`
is read once more, to bring a saved layout forward: Top moves the row's items to the top row,
Hidden leaves them on the table. Workspaces Below or Beside Home is unchanged
(`project-docs/active/dock-editor-polish-2026-12-08.md`, "Status").
