# One edit mode (2026-12-04)

Status: design approved by the developer on 2026-12-04 (Lavish review, eight answers), building on
`feat/one-edit-mode`. The drawn design is `one-edit-mode-2026-12-04/design.html` beside this file
(open it in a browser; every board is drawn at 1 px = 1 dp). This spec is the text the build follows;
where the two differ, ask.

Applies under Terl (the tiling desktop). The non-Terl Appearance editor is left as it is.

## What the user gets

Edit mode, widget editing, the Dock editor and the wallpaper picker become one place. Hold empty
space and everything on the screen can be tapped, dragged and sized the same way, with one bar,
one Add sheet, one Undo and one Done.

## The rule: tap the thing

1. Everything on the screen is a **thing**: the wallpaper, the status bar, a widget, the Dock, a row
   of the Dock, a button in it, the keyboard, a page, the wallpaper clock.
2. **Tap** selects it and raises its card low on the screen. **Drag** moves it. Its **handles** size
   it. **Hold** a second thing to add it to the selection.
3. A tap goes to the **smallest** thing under the finger. The bar names the path
   (`Dock › Esc`); a tap on a parent's name selects the parent.
4. A tap on empty space clears the selection.
5. **Pinch in** shows the pages: the stack over its one wallpaper. Drag to reorder, + to add, tap to
   go in, hold for kind, name and delete.
6. **One bar**, always the same: Add, the selection, Undo, Revert, Done. Every change applies at
   once and goes into one history. Done leaves. Back leaves too, and with changes it first asks
   "Keep your changes?" (changed 2026-12-09, `dock-items-by-size-2026-12-09.md`).
7. When something cannot go where it is dropped, the reason shows at the drop point.

## Decided (developer, 2026-12-04)

| Question | Answer |
|---|---|
| Reaching things with no place on screen | The selection in the bar; a tap on it opens a list of everything (on this screen, then everywhere: Global look, Workspace, Home…), with search. Edit mode's six chips go. |
| The wallpaper picker | Lives in the Wallpaper card; the live screen is the preview; a new picture goes into Undo. |
| Which Dock layout is edited | The one of the page in front (Home, Terminal, Linux apps). The layout pills go. The Terminal↔Linux apps link and the keyboard switch are glyphs on the Dock's card. |
| Adding and reordering pages | Pinch in inside edit mode. Overview keeps going to a page or session. |
| Holding empty Home | Edit, Add widget, Wallpaper \| Float terminal, Settings (2026-12-11: Add widget opens the widget picker over Home; Float terminal opens a Float on the Home page). |
| Holding a widget on Home | Not a door (2026-12-12): the widget is edited in place, as a phone's home screen does: the same finger carries it, its handles size it, and the widget bar (Add widget, grid, gear, bin, Undo, Revert, Done) stays up until Done or a tap away. Edit mode's cards stay closed. |
| Where Workspaces sit | A setting: Below Home (default) or Beside Home. |
| The status bar at the top | The status row is one row that stands in the Dock or at the top, never both; its items are offered only to the bar that holds it. |
| Taps on the picture while Depth effects is selected | Choose the subject until the user steps out with the bar or Done. |
| Name | "Layered photo" is called **Depth effects** in the UI. |

Also from the same review: the Dock and its keys are edited exactly like widgets on Home (board
section "The Dock"); every feature the Dock editor has today carries over.

## Things and their cards

| Thing | Selected by | Card holds |
|---|---|---|
| Wallpaper | tap bare wallpaper | Photo / Video / Shader, recent thumbnails, + (Android picker), crop glyph (framing on the live screen), Dim, Drift, Depth effects switch, Theme, Colours from wallpaper |
| Depth effects | the switch's row once made | In front (every photo, from 2026-12-11), Clock behind the subject, Move with the phone, Also on the lock screen; reset arrow = back to the subject found |
| Wallpaper clock | tap the clock | Face, Size, Colour, Date under the time; height is a drag |
| Status bar | tap it | Stands: Top / In the Dock / Hidden; Opacity, Blur; its items (Add) |
| Widget | tap it | its own options (Card/Bare, shows…); replace and bin glyphs in the head |
| Dock | tap "Dock" in the bar, or its empty edge | Opacity, Blur (reset arrow), Cells across, Row height, Form (Docked/Floating), pages, link glyph, keyboard glyph, Copy as terl.conf |
| Dock row | its handle at the left edge | Shows (Always / Keyboard down / Typing), On every page; drag the handle to reorder |
| Dock item (key, text, combo, action, app, text field, block) | tap it | Tap, Swipe up, Label (Nerd Font glyphs allowed), Hold; replace and bin glyphs; a block gets its width and, for readings, which show |
| Several items | hold more | Group in pill / Ungroup; bin |
| Keyboard, Workspace, Home, Global look | the list, or tapping them | today's cards |
| Page (in the pinch view) | hold | kind, name, delete |

Widget and Dock item gestures are one set: tap (ring, bar handles, size chip, card), hold and drag
(drop on a free place; on another key of equal width the two swap), handles (size in cells),
replace (the swap glyph opens Add as a replacement that keeps place, size and row), hold a second
(adds to the selection), bin in the card head.

## Looks (required, not optional)

Today every editor surface is a solid fill or the terminal colour, not glass: edit mode's cards
and chips (`EditModeController` ~3446, `surfaces/EditorSheetFill`), `WidgetEditBar` ~252, the widget
edit overlay's size chip, `WidgetPickerSheetView` ~85, `DockEditorLook` ~68, `DockEditorSheet` ~93,
the wallpaper picker page (`wallpaper_picker_page.xml` colorSurface), the framing and Layered screens
(terminal fill). Only Overview's ground is glass (`terlGlass(SHEETS)`).

The build must:

1. Give every edit surface its look from **one helper**:
   - bar, cards, Add sheet, selection list, pinch pages view, Wallpaper card: the **sheets' glass**
     through `terlGlass(TerlSurface.SHEETS, …)` (the path Overview uses), registered once each with
     the glass service (ADR 0029: no twins);
   - size chips, raised pills, refusal notes, hint pills: the **physical surface**
     (GLOSSARY "Physical surface");
   - selection ring, handles, group pill, outlines: accent or ink strokes.
2. Use Material roles only (`MaterialColors`), never literal colours, so light, dark, black,
   Material You and the launcher's scheme chrome (`LauncherSchemeTheme.isSchemeChromeActive()`) follow.
3. Draw the status row at the top with the Dock's glass kind (today the top bar is a stored frost
   WALLPAPER kind, the Dock's row is CONTROL_BAR).
4. Add a source-rule test that fails on a background set in `editmode/`, `controlbar/dock/editor/`
   or the widget edit classes that does not come from the helper.

## Parts and where they live

### Core (edit mode)
- **One touch owner** in the EDITOR window layer dispatches each touch to the thing under it.
  Today edit mode's overlay takes no touch (`EditModeController` ~900), widget editing owns touch in
  `WidgetEditOverlayView.onTouchEvent` ~426 and sits inside the pane raised with
  `WindowLayers.raiseWithin` (a bringToFront; it moves to the EDITOR layer), the Dock editor's
  `DockEditorOverlay` takes the whole stream (`TermuxActivity` ~3289). No arbiter exists.
- **Selection model**: a shared thing/selection with a parent path, hit test and hold-to-add.
  Seeds: `DockEditorGestures.Selection` ~25, the widget's single `appWidgetId` + `hitOutline` ~477.
- **One bar**: `WidgetEditBar` (already reused by `DockEditorView` ~107) gains the selection slot;
  edit mode's chips (`EditStripChips`, `EditStripLayout`) go.
- **One Undo journal**: edit mode (`EditSession` command steps ~618, outside-wins ~635, carried
  across rebuilds ~1046), widgets (`WidgetPaneController.EditSnapshot` ~2717, in memory), the Dock
  (`DockEditSession`, store-backed, `MAX_UNDO_STEPS` 50) keep their own models; one journal records
  which domain each step belongs to and hands Undo back to it. Revert asks each domain to revert.
  The journal is bounded (50 steps) and survives a rebuild through edit mode's carry string.
  The wallpaper picture and page moves join as domains.
- **One Add sheet**: the widget picker (`WidgetPickerSheetView`, tap + hold already), the Dock's
  sheet (`DockEditorSheet`, `DockPickerCatalogue`), Overview's add (`OverviewAddPolicy`: a Home page
  needs a hold today; in the sheet it is a tap like the rest). Opens on what fits the selection.
- **Doors** open edit mode on a thing (a thing id replaces the `Card` enum): Home hold menu
  (`HomeHoldMenu`: Edit, Add widget, Wallpaper | Float terminal, Settings), the Widgets page's
  pencil (`WidgetPaneController.editWidgets`), Settings › Arrange the Dock
  (`TermuxActivity.openDockEditor` ~16956), Overview's Edit (`StackOverview` ~438), search
  (`CommandPaletteTerlSet` ~255), `EditModeDoor`.

### Wallpaper and Depth effects
- The picker (`WallpaperLiveHost`, `WallpaperPickerPage`) is hosted in the Wallpaper card;
  `EditModeWallpaperPicker`'s separate pending model and its own Done go.
- A picked picture **previews in-app** and is set on the phone **once, on Done**
  (`ManagedWallpaper.apply` ~84 is a blocking system set; `WallpaperSlots.applyPhotoNow` ~294).
  Undo swaps back in-app; the previous copy is kept on disk (`LiveWallpaperApplier.takeMemory`
  ~327). The blur cache re-bakes on Done (`WallpaperBlurCache.clearForWallpaperChange`).
- `WallpaperThumbs` (an unbounded HashMap ~50) gets a byte budget. Recents: photos only today
  (`RecentWallpapers`, max 5); video and shader thumbnails are stills (`VideoStill`, `SceneThumbView`).
- Framing: `WallpaperFramingView` (a plain View over the pure `wall/WallFraming`) is hosted in edit
  mode. Two-finger framing only while the crop glyph is on (pinch elsewhere is the pages view).
- Depth effects (`LayeredMaker`, `LayeredMakeJob`, `LayeredTapSession`, `WallpaperClockPolicy`):
  - keep the original of the current managed photo (disk only), so the switch works on any photo;
  - edit mode attaches a `LayeredMaker` listener (as `LayeredPhotoNotice` ~49 does): the download
    gate and the six steps show in the switch's row; failures there with Try again;
  - subject taps on the live screen: `WallpaperBackdropView` gets a touch owner and maps taps to
    photo pixels the way `LayeredPhotoPreviewView` ~105 does;
  - the clock is a thing: selection ring, height drag, its card;
  - no Apply: changes preview live, set on Done, one journal step each.
  - Tilt samples at ~50 Hz: only while it is on; the Layered picture store is 24 MB (measure on pong).

### Dock, status row, pages, Workspaces
- The Dock model already has every verb (`DockEdit`: add, remove, move with equal-width swap,
  resize, group ~303, ungroup ~345, replace in place `setButton` ~366, rows, shows, every page,
  cells, row height, link). The editor's view parts (overlay, gestures, cards) are re-hosted as the
  Dock thing in edit mode; the stage is already the live Dock (`ControlBar` ~1413,
  `DockEditorController.Host.stage()`). Edit mode's own Dock card (~2554-2720) and the editor's
  grid card become one card. Refusals become translatable strings shown at the drop point; on a
  full later page the first-page rule is named before "no room".
- The layout follows the page in front; `DockEditorStage.show(kind, typing, page)` today places a
  kind from the store.
- **Status row**: one item-driven row rendered in the Dock or at the top. `TopStatusBarView` already
  draws with the Dock's `MarkDrawer` and `ReadingDrawer`; it takes the row's items instead of its
  fixed set. `StatusPlacement` (Dock / Top / Hidden) is the one model; `DockPickerCatalogue` ~110
  offers status blocks only to the bar holding the row. The older edge model
  (`PlaceLayoutStore` ~1516, `StatusBarController` ~1153) is not read under Terl.
- **Pages view**: reuses `StackOverviewModel` / `StackOverview`. Home pages reorder today
  (`WallPages.move` ~540); Workspaces need a move in `TilingStack` and its persistence (the waiting
  Workspace stays last).
- **Beside Home** (new setting, Below default): one axis rule read by `TilingLivePolicy.offsetPx`
  ~35, `TilingDesktopView` placement ~893 and pan ~2274, `TilingDesktop.stepPlace` ~1194,
  `TilingInput` ~98, `Bays` ~1141 (past the last bay goes to the next Workspace), the pages view
  rows, and the wallpaper: a sideways stack pan beside `WallCanvas.stackPanPx` ~407, a framing flag
  in `WallFraming` ~176 so Beside keeps no reach below, `SceneController.stackDriftPx` ~497, and a
  predicate beside `wallpaperStacks()` (`TermuxActivity` ~5830).

## Build waves

1. Foundations, in parallel on disjoint seams: the look helper and its rule test; the Undo
   journal; the status row; Workspace reorder; the Beside axis; the wallpaper engine (preview and
   set on Done, thumbs budget, kept original).
2. Edit mode: one touch owner, selection, bar, list, doors; widget editing and the Dock as things;
   the one Add sheet; the Wallpaper and Depth effects cards; the pages view.
3. Docs (glossary, ADR for one edit mode, ADR 0051's door), contract tests, full suite, review, one
   emulator round, then merge into `v2-redesign` and compare with the design page.

## Not measured yet
- Depth effects memory on pong; glass under the edit cards on pong.
- Beside against the Workspaces capsule swipe, edge swipes and keyboard transitions.
- The leader+comma door named in the glossary has no binding in the code.
