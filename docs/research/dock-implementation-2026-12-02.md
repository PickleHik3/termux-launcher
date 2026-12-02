# How a dock is supposed to be implemented, and what Terl's deck should become (2026-12-02)

Question from the developer: "how is a dock supposed to be implemented optimally?"

## Sources and what was verified

The web was reachable this session. Launcher3 files were read from
`android.googlesource.com/platform/packages/apps/Launcher3` at `refs/heads/main` on 2026-12-02 (fetched
with `?format=TEXT`). Line numbers for Launcher3 are those of that snapshot and will drift; the method
names will not. Lawnchair was read from `raw.githubusercontent.com/LawnchairLauncher/lawnchair/HEAD`.
Android platform pages were read on developer.android.com (DragEvent, RenderNode, ExploreByTouchHelper,
AccessibilityNodeInfo.AccessibilityAction). Nova, Niagara and Smart Launcher are closed source and were
not consulted. Repo line numbers are from the checkout on `v2-redesign` (b64e0a33e). Handoffs are cited as
`lb-*.md` (in `~/.local/state/hdw/handoffs/`). Not re-verified this session: the old research note
`project-docs/reference/launcher/launcher-basics-research-2026-10-25.md` (its Launcher3 claims were
checked here only where cited below). Nothing here was run on a device.

Paths in Launcher3 citations are relative to `src/com/android/launcher3/` unless they start with
`quickstep/`.

---

## 1. How Launcher3 structures a dock

### 1.1 The container: the dock is a CellLayout

- `Hotseat extends CellLayout` (`Hotseat.java:54`). It is "the bottom row of the home screen" with a 1xN
  grid: `setGridSize(dp.numShownHotseatIcons, 1)`, or `(1, n)` when the hotseat is vertical
  (`Hotseat.java:171-176`). Orientation is the only thing that changes how a rank maps to a cell:
  `getCellXFromOrder(rank)` returns `rank` or 0, `getCellYFromOrder(rank)` returns 0 or
  `countY - (rank + 1)` (`Hotseat.java:129-137`).
- So the dock has no private hit-testing, no private reorder, no private icon view. It reuses
  `CellLayout` (the grid, occupancy, reorder solver) and `ShortcutAndWidgetContainer` (the children
  holder, with a per-cell translation provider that the hotseat uses for the bubble bar,
  `Hotseat.java:154-164`). Its own additions are chrome: QSB, insets, per-icon alpha and translation
  factories (`Hotseat.java:104-110`).
- Lawnchair keeps the same idea and extends it. Its `Hotseat` is a `FrameLayout` hosting a
  `HotseatPagedView` of `CellLayout` pages (`Hotseat.java:73, 114` in Lawnchair;
  `HotseatPagedView.kt` inflates `R.layout.hotseat_page` as a `CellLayout` per page and calls
  `page.setCellLayoutContainer(workspace)`). A multi-page dock is therefore several `CellLayout`s, still
  the workspace's drop layouts (`getPageLayouts()`, `isHotseatPage(View)`), not a new widget.

### 1.2 One drag pipeline

- `DragController` is the single owner of an in-flight drag. It holds `mDragObject`
  (`DragController.java:85`), the registered `mDropTargets` (`:88`), `mLastDropTarget` (`:91`) and the
  listeners (`:89`). `findDropTarget(x, y)` walks the targets back to front, skips any whose
  `isDropEnabled()` is false, tests `getHitRectRelativeToDragLayer`, maps the point into the target's
  coordinates, and falls back to `getDefaultDropTarget` (`:547-574`). `checkTouchMove` fires
  `onDragExit` / `onDragEnter` / `onDragOver` on a change of target (`:475-493`).
- `DropTarget` is the one contract: `isDropEnabled`, `acceptDrop`, `onDragEnter/Over/Exit`, `onDrop`,
  `prepareAccessibilityDrop`, `getHitRectRelativeToDragLayer` (`DropTarget.java:98-128`). `DragObject`
  carries the item (`dragInfo`), source, view and cancellation state (`:19-58`).
- The workspace is the drop target for both the pages and the dock. The hotseat is not registered as a
  separate target. `Workspace.setDropLayoutForDragObject` picks the `CellLayout` under the finger:
  `shouldUseHotseatAsDropLayout(d)` is true when the point is inside the hotseat's children area and the
  item is not a widget, and the result is `mLauncher.getHotseat()`; otherwise a page
  (`Workspace.java:2568-2605`). Everything after that (nearest cell, reorder, folder feedback, drop)
  operates on "the target layout" and does not care which one it is. The only dock-specific branches are
  `isHotseatLayout(layout)` checks: no spring-loaded page switch over it (`:2475`), container id on drop
  (`:2038-2041`), no page snap (`:2115`).
- The same pipeline is reused by the taskbar. `TaskbarDragController extends DragController<...>` and,
  for dragging out to another app, calls `startDragAndDrop` with `View.DRAG_FLAG_GLOBAL` after its own
  in-window phase (`quickstep/.../taskbar/TaskbarDragController.java:97, 354-467`). Platform drag is the
  outer shell for leaving the window; the item model and drop semantics stay Launcher3's.

### 1.3 One item model, container ids

- Every placed thing is an `ItemInfo` with `id`, `container`, `screenId`, `cellX`, `cellY`, spans and
  `rank` (`model/data/ItemInfo.java:92-162`). The place is data: `CONTAINER_DESKTOP = -100`,
  `CONTAINER_HOTSEAT = -101`, `CONTAINER_HOTSEAT_PREDICTION = -103` and so on
  (`LauncherSettings.java:177-189`). `screenId` is ignored for the hotseat (`ItemInfo.java:122-127`).
  Folders are `container = folder id`, and the model checks that such a container exists
  (`ModelWriter.java:456-476`).
- Moving between pages, the dock and a folder is therefore the same operation: change
  `container`/`screenId`/`cellX`/`cellY`. `Workspace.onDrop` computes `container` from "is the target
  layout the hotseat" (`Workspace.java:2038-2041`), and `ModelWriter.addOrMoveItemInDatabase(item,
  container, screenId, cellX, cellY)` adds or moves (`ModelWriter.java:109-118`).
- Item kinds that may enter a folder are decided by the model, not by the dock:
  `Folder.willAccept(Object)` = app, deep shortcut or app pair (`folder/Folder.java:177-188`).
  `createUserFolderIfNecessary` and `addToExistingFolderIfNecessary` run on whatever layout is the
  target, including the hotseat (`Workspace.java:1928-1985`, called from `onDrop` at `:2058`).

### 1.4 Reorder, folder creation, overflow

- Reorder is a pure-ish solver in `CellLayout`. `performReorder(..., MODE_SHOW_REORDER_HINT |
  MODE_DRAG_OVER | MODE_ON_DROP | MODE_ON_DROP_EXTERNAL)` computes an `ItemConfiguration` (a map of
  view to new cell) against `GridOccupancy`, and `animateItemsToSolution` plays it
  (`CellLayout.java:190-193, 1385-1405, 1628-1684`). A hint is only a temp state (`mTmpOccupied`,
  `revertTempState`, `commitTempPlacement`: `:1440, 1518`); the drop commits it.
- Timing constants live on the workspace: `REORDER_TIMEOUT = 650` ms (`Workspace.java:249`); reorder
  starts only inside `getReorderRadius`, and folder creation only inside the smaller
  `getFolderCreationRadius`, "halfway between reorder radius and icon" (`CellLayout.java:925-950`).
  So the geometry decides "reorder or merge", and a drag mode state machine (`DRAG_MODE_NONE`,
  `CREATE_FOLDER`, `ADD_TO_FOLDER`, `REORDER`, `Workspace.java:276-280`) keeps them exclusive
  (`manageFolderFeedback`, `manageReorderOnDragOver`: `:2675, 2523-2555`).
- Overflow: the hotseat is a fixed 1xN grid sized by `numShownHotseatIcons` (`Hotseat.java:171-176`); a
  drop that finds no cell is refused by `CellLayout`'s occupancy (not re-read in detail here). The stock
  hotseat has no pages. Lawnchair adds pages. Prediction fills the
  remaining gaps (below). This repo's deck paging by "what fits" (`RunPages`) is a departure that
  Lawnchair resembles, not Launcher3.
- Persistence: UI code never writes the database. It calls `ModelWriter` (`moveItemInDatabase`,
  `moveItemsInDatabase`, `addItemToDatabase`, `deleteItemsFromDatabase`, ...) which runs the SQL on
  `MODEL_EXECUTOR`, then updates `BgDataModel` under `synchronized (mBgDataModel)` and verifies the model
  (`ModelWriter.java:109-300, 446-500`). One write path for every container.
- Undo is part of that writer: `prepareToUndoDelete()` queues delete tasks, `commitDelete()` runs them,
  `abortDelete()` drops them (`ModelWriter.java:346-380`). The delete is deferred, not reversed.

### 1.5 Prediction shares the dock

`HotseatPredictionController implements DragController.DragListener, DragSource`
(`quickstep/.../hybridhotseat/HotseatPredictionController.java:80-82`). Predicted icons are items in
`CONTAINER_HOTSEAT_PREDICTION` filling gaps of the same `Hotseat`; pinning a prediction is
`addItemToDatabase(..., CONTAINER_HOTSEAT, ...)` plus a scale blip (`:320-336`). It reacts to drags
through the drag listener, not by its own touch handling. This is the model for "extra content in the
dock": another container id in the same layout.

### 1.6 Accessibility moves are generic

- `LauncherAccessibilityDelegate` builds the action list from the item, not the surface:
  `getSupportedActions(host, item, out)` adds `MOVE` (`:114, 90`), `performAction` maps `MOVE` to
  `beginAccessibleDrag` (`:170, 186, 317`). That starts a real drag with `isAccessibleDrag` options.
- While it runs, `AccessibleDragListenerAdapter` turns each `CellLayout` into a virtual-view tree
  (`WorkspaceAccessibilityHelper extends DragAndDropAccessibilityDelegate extends ExploreByTouchHelper`:
  `WorkspaceAccessibilityHelper.java:35`, `DragAndDropAccessibilityDelegate.java:41, 64-119`). The
  workspace enables it for the hotseat too: `setEnableForLayout(mLauncher.getHotseat(), enable)`
  (`Workspace.java:1660-1668`), and hotseat is part of `getWorkspaceAndHotseatCellLayouts()`
  (`:3272`).
- The drop ends in `DragController.completeAccessibleDrag(location)`: `checkTouchMove`, then
  `dropTarget.prepareAccessibilityDrop()`, then the same `drop(...)` (`DragController.java:500-508`).
  So a TalkBack move, a drag and a keyboard move all arrive in the same `onDrop`. There is no second
  implementation of "place this on the dock".
- Platform support for the same idea: `AccessibilityNodeInfo.ACTION_DRAG_START` / `ACTION_DRAG_DROP`
  (API 32) make a platform drag operable from a11y services: targets are views that accepted
  `ACTION_DRAG_STARTED` and have an `OnDragListener`, dropped at the centre of the view's window bounds
  (developer.android.com, `AccessibilityNodeInfo.AccessibilityAction`).

### 1.7 How animation stays cheap

- No layout per frame. `DragView` is added once to `DragLayer` and moved by `setTranslationX/Y`
  (`dragndrop/DragView.java:486`), with `ValueAnimator`s for scale and shift (`:99-100, 174-199`).
- Reorder preview is a translation, not a layout change. `animateChildToPosition` animates an
  `INDEX_REORDER_PREVIEW_OFFSET` translation on the child's `MultiTranslateDelegate`
  (`CellLayout.java:1063-1145`, duration `REORDER_ANIMATION_DURATION = 150`, `:199`); the cell the item
  really occupies changes only on commit, and `mReorderAnimators` (`:151`) keeps one animator per
  child so a new target cancels the old one.
- The hotseat's own motion (state transitions, bubble bar) goes through alpha and translation
  property factories, not relayout (`Hotseat.java:104-110`).
- Platform practice agrees: `RenderNode` "only needs its display list re-recorded when its content
  alone should be changed" and can be moved with transform properties "without re-recording"
  (developer.android.com, `android.graphics.RenderNode`).

### 1.8 Where Lawnchair differs in the dock

- Paged dock (`HotseatPagedView`), a dock mode setting (`HotseatMode.kt`: Lawnchair / Google search /
  disabled), dock cell sizing (`DockCellSize.kt`). All of it sits on top of `CellLayout`, so drag,
  folders and the model are unchanged. Lawnchair did not fork the drop pipeline to get a bigger dock.

---

## 2. The principles that make it optimal

1. **One drag pipeline.** One controller, one `DropTarget` contract, one `DragObject`. Surfaces differ
   by which layout is "under the finger", not by who drives the drag. (`DragController.findDropTarget`,
   `Workspace.setDropLayoutForDragObject`.)
2. **One item model.** A dock pin, a Home icon and a folder member are the same type with a container
   id. Moving between them is a field change. (`ItemInfo`, `LauncherSettings.Favorites.CONTAINER_*`.)
3. **Layout policies are pure and shared.** Occupancy plus a solver compute "where does everything
   go"; the view only animates the answer. The same solver serves every container. (`GridOccupancy`,
   `performReorder`, `ItemConfiguration`.)
4. **A single write path.** UI says "move item X to container C, cell N"; one writer persists, updates
   the in-memory model on one executor, and notifies. (`ModelWriter`.)
5. **Undo belongs to the writer.** Destructive writes are queued until the undo window closes.
   (`prepareToUndoDelete`, `commitDelete`, `abortDelete`.)
6. **Accessibility from the model.** Actions come from the item (`getSupportedActions`) and finish
   through the same drop; the spatial alternative is a virtual-view tree over the same layouts.
7. **No per-frame layout.** Drags and reorder previews are translations on persistent views or nodes;
   layout happens on commit, not on pointer move.
8. **Extra things are containers, not code paths.** Predictions, folders and pages are container ids
   and layout instances, so each new thing inherits drag, a11y and persistence for free.

---

## 3. This repo's Terl deck against those principles

The deck is `controlbar/ControlBarView` (3726 lines) with `ControlBar` (1939), `DeckCarry`, `DeckPins`,
`DeckDropModel`, `DeckDrawer`, `DeckDragRelay`, `DeckFolderTile`, `RunPages`. The v1 dock is
`SuggestionBarView` (about 11,000 lines; `dockDrop` at `:8839`, reorder state at `:8511`). Home is
`launcher/widget/WidgetPaneController` with `HomeMultiPick`, `WidgetDragLayerView`.

### 3.1 One drag pipeline: departs (three streams)

- Home's own carry is a touch stream inside `WidgetPaneView` / `WidgetPaneController`
  (`WidgetPaneController.java:268, 1320, 2566`, `WidgetPaneView.java:756-865`). The drawer's drag is a
  platform drag (`AppDrawerDragController.java:129, 263`). The deck's lift is a third stream inside
  `ControlBarView.onTouchEvent` (`:2119`, `mPinHeld` at `:2243, 2363, 2561`, lift distance at `:2977`
  using `HomeIconLift`). The v1 dock has a fourth, `beginDockLift` (`SuggestionBarView.java:6553`) and
  its own platform drag (`:8328-8356`).
- The glue is `DockDrop`, a hover/leave/drop interface (`dock/DockDrop.java:12`). Home calls it from at
  least eight places in `WidgetPaneController` (`:1573, 1640, 1665, 2566, 2578, 2885, 3403, 3955, 3978`).
  Two implementations exist: `ControlBarView.mDockDrop` (`ControlBarView.java:2722-2740`) and
  `SuggestionBarView.dockDrop` (`:8839`), picked in `TermuxActivity` by `isTerlDesktopOn()`
  (`TermuxActivity.java:34012-34014`; dock-as-target `isOverDock` at `:33844`).
- The drawer needed `DeckDragRelay` because the platform delivers a drag's points only to views that
  accepted `ACTION_DRAG_STARTED` (`DeckDragRelay.java:1-43`; `lb-fix-dock.md`; the platform behaviour is
  in the `DragEvent` reference). `ControlBarView` installs it at `:702`.
- Launcher3's equivalent has none of these seams: one controller delivers every point to one
  `DropTarget` list.

### 3.2 One item model: departs (two models, two stores)

- Home items are `LauncherWidgetRecord` (`launcher/widget/LauncherWidgetRecord.java:43`) in
  `LauncherWidgetRepository`. Dock pins are `PinnedItem` (`PinnedAppItem`, `PinnedFolderItem`;
  `launcher/model/`) in `LauncherConfigRepository`. A move between them is a translation:
  `HomeAppDrop.asFolder` and `LauncherWidgetRepository.addFolderAt` were added just to carry a folder
  Home to dock (`lb-dock-folders.md`). There is no container id.
- `DeckPins` bridges the deck's shown list to the store's list (`DeckPins.java:62, 79, 90`), because
  the deck "does not show" folders or unresolved apps in some states. That is an index-mapping layer
  that Launcher3 does not need, since its layout is the data.
- Folder rules are written twice: `HomeFolderPolicy` is typed to `FolderApp` and
  `FolderDragOrder` was written for the dock side because they could not share (`lb-deck-polish.md`,
  "Folder order rule").

### 3.3 Pure layout policies: follows, with duplicated owners

- Good: `DeckDropModel` (`controlbar/DeckDropModel.java:29`) wraps `DockReorderPolicy` and
  `DockDropPolicy` (pure, tested); `DeckPins` is pure and tested; `RunPages`, `AppDeckLayout`,
  `DockFolderPopupGrid`, `HomeMultiPick`, `HomeMoveActions` are pure. This matches AGENTS.md and
  principle 3.
- Departure: the same policies are instantiated by both docks (`SuggestionBarView.java:8511`,
  `DeckDropModel.java:29`), and merge arithmetic differs by item type
  (`DockDropPolicy.Outcome`, `HomeFolderPolicy.MERGE_HOVER_MS` reused as `FOLDER_REST_MS`,
  `DockReorderPolicy.java:26`). The policy is shared by constant, not by a type.

### 3.4 A single write path: departs

- `DeckCarry` writes the pin list directly: `store.loadPinnedItems()` then a `DeckPins` mutation then
  `store.savePinnedItems(stored)` (`DeckCarry.java:311-314, 367-374, 384-393, 442-448`), and then calls
  `refreshPinnedApps` synchronously (`lb-bar-drag.md`). `SuggestionBarView` and the pin editor write the
  same store. Home writes `LauncherWidgetRepository` through its own controller. Three writers, no
  shared command object.
- A whole-list `savePinnedItems` is a read-modify-write of everything. `lb-bar-drag.md` records the
  consequence: "A pin refresh during a lift (another writer) can leave a stale source index." Launcher3
  avoids this by addressing items by id and the model checking `checkItemInfoLocked`
  (`ModelWriter.java:120-148`).

### 3.5 Undo: partly follows, per call site

- Deck undo exists: `AppNotice.undoable(..., HomeItemUndo.HOLD_MS, ...)` for unpin and member removal
  (`DeckCarry.java:397-404`), `HomeItemUndo.MoveSnapshot` for stacks. But it is wired per operation in
  each controller: "Placing on Home is a move, with no Undo" (`lb-bar-drag.md`), "Dock drop of a stack
  has no Undo" (`lb-multi-pick.md`), Move to Home's Undo "does not pin it again"
  (`lb-deck-polish.md`). Launcher3 puts the deferral in the writer, so no caller can forget.

### 3.6 Accessibility from the model: departs (per surface)

- Home: `HomeMoveActions` (pure) plus `syncMoveActions()` in `WidgetPaneController`
  (`:1470-1525`, rebuilt only on `render()`, `:4261`).
- Deck: `PIN_ACTION_BASE` custom actions inside `ControlBarView.Access`, an `ExploreByTouchHelper`
  (`ControlBarView.java:3313, 3529, 3662-3691`), handled by `DeckCarry.pinAction` (`:284`). It offers
  Move left, Move right, Move to Home, Remove, and none for folder tiles.
- v1 dock: its own handling in `SuggestionBarView`.
- The three do different things for the same item. Dock to Home has "Move to Home" on a pin but not a
  folder tile (`lb-deck-polish.md`); Home to dock passes a guessed point,
  `dockDropPoint`, which "Could merge into the last icon or be refused"
  (`lb-home-a11y.md`; `WidgetPaneController.java:1570-1583`; `TermuxActivity.java:33863`). The chevron
  cell has no node, and the deck gets no per-slot virtual view while a carry runs
  (`lb-bar-drag.md`, "Not done"). Launcher3 has one `getSupportedActions` and one virtual-view tree
  per layout.

### 3.7 No per-frame layout: follows

- `DeckDrawer` draws icons as `RenderNode`s and moves them by `setTranslationX/alpha` during a carry
  with no re-record (`DeckDrawer.java:109, 162, 184-232`; `lb-bar-drag.md`), with a fallback below Q.
  That is the same technique Launcher3 uses and the platform documents. The drag picture lives in a
  window layer, not the bar. This is the deck's strongest point.
- Caveat to keep in mind: `ControlBarView` still calls `invalidate()` from some 60 sites (grep count, approximate) and
  `requestLayout()` at `:851`; each should compare before asking, per AGENTS.md. Not audited here.

### 3.8 Structural debts and what each costs the user

| Debt | Evidence | What the user sees |
|---|---|---|
| A separate touch stream for the deck | `ControlBarView.onTouchEvent` `:2119`; `WidgetPaneController.tapDuringDrag` `:1320` only in the pane's stream | Multi-pick cannot pick dock pins: a tap on the bar during a Home carry is outside the pane's stream (`lb-multi-pick.md`, "Dock picking NOT built"). A stack drop on the dock pins apps in order (`HomeMultiPick.dockInsertOrder`) but folders fly back |
| `DockDrop` takes only apps | `DockDrop.dropApp(AppRef, ...)` `dock/DockDrop.java:31`; `LiftDropPolicy.accepts(DOCK)` is `HOME_APP \| DOCK_APP \| DRAWER_APP` (`LiftDropPolicy.java:82`) | A Home folder cannot be dropped on the dock; TalkBack "dock" is apps only (`lb-home-a11y.md`). Folders can come out of the dock (`HomeAppDrop.asFolder`) but not go back, an asymmetric pair |
| Two models and two stores | `LauncherWidgetRecord` vs `PinnedItem`; `LauncherWidgetRepository` vs `LauncherConfigRepository` | Every cross-surface feature is a bridge written by hand: folder carry, Move to Home with an Undo that only half-undoes, stale-index risk on concurrent writers |
| v1 and Terl docks in parallel | `SuggestionBarView` (about 11k lines) and `ControlBarView` both implement `DockDrop`, lift, reorder, folder popup; `TermuxActivity:34012` branches | Every dock fix is made twice or only on one side; the v1 dock is "gone while Terl is on" (GLOSSARY.md:138) yet stays the code owner of the folder popup (`showDockFolderFor`, `lb-dock-folders.md`) |
| A11y per surface | Three action sets (3.6) | Different TalkBack menus for the same pin depending on which dock drew it; Home-to-dock a11y relies on a guessed point |
| Platform drag relay | `DeckDragRelay` `:1-43`; `AppDrawerDragController` | A drawer drag over the bar stopped at its edge until relay existed; any new source (another window's drag) needs its own relay |
| `ControlBar.Host` at the 15-method cap, so `DeckHost` | `WindowSourceRulesTest`; `lb-bar-drag.md` | Not user-visible; a sign the activity-facing seam is full |

---

## 4. Recommended target design for this repo

Goal: the deck keeps its looks, its RenderNode drawing and its pure models; underneath it stops being a
second pipeline. Respecting AGENTS.md: extend seams not `TermuxActivity`; pure tested policies; one
owner per two-phase number; no per-frame layout; Z by window layer.

### 4.1 The seams

1. **`DockItems` (the one item model for the dock).** Pure value types: `DockEntry` = app | folder
   (with members), addressed by a stable key (`DeckPins.key` already is one: app `stableId`, or
   `folder:`+id, `DeckPins.java:41`). This is the boundary type; `PinnedItem` stays the stored form
   behind it.
2. **`DockPinStore` (the one write path).** An interface with intent methods:
   `insert(entry, at)`, `move(key, to)`, `remove(key)`, `merge(app, into)`, `takeOut(folder, member, at)`,
   each returning a result that includes the inverse command. Backed by `LauncherConfigRepository`; keys
   not indexes cross the interface (kills the stale-index class). The undo notice (`AppNotice.undoable`,
   `HomeItemUndo.HOLD_MS`) is raised by the store's caller from the returned inverse, so no call site
   decides whether there is an Undo. `DeckPins` becomes the store's pure implementation helper.
3. **`DockTarget` (the one drop target).** Replace `DockDrop` with a wider contract, modelled on
   Launcher3's `DropTarget` but narrow: `hover(DragPayload, x, y)`, `leave()`, `accepts(DragPayload)`,
   `drop(DragPayload, x, y)`. `DragPayload` is a sealed set: `App(AppRef)`, `Folder(FolderRef)`,
   `Stack(List<Payload>)`. `LiftDropPolicy.accepts(DOCK)` becomes the policy that `accepts` calls, and
   gains `HOME_FOLDER` (the one-line change that lets folders onto the dock, once the target can take
   them). v1 and Terl each implement it for their view; callers see one type.
4. **`CarrySource` (one touch stream).** Today three classes interpret a finger. The target is a small
   pure state machine, `Carry`, that consumes (down, move, up, second finger, tap) and emits hover/drop
   calls to the current `DockTarget` or Home target, with the lift distance and tap-during-carry rules
   in one place (`HomeIconLift`, `DragPageSwipe.isTap`, `DeckCarry.carryPointers` are the pieces).
   `WidgetPaneController` owns the single instance while a carry runs. Surfaces feed it raw events through
   a `CarryEvents` adapter; the deck's `onTouchEvent` forwards to it when a carry is live. This is what
   lets multi-pick treat a tap on a dock pin as "add this pin to the stack" (`pickIntoStack`).
5. **`MoveActions` (one a11y list).** Generalise `HomeMoveActions.actionsFor` into
   `ItemActions.forEntry(entry, place, neighbours)` returning an action list; the deck's `Access` and
   Home's `syncMoveActions` both just render it. The completing step calls the same `DockTarget.drop`
   with the slot's own centre (computed from `AppDeckLayout`, not a guessed edge point), which replaces
   `dockDropPoint`. For a screen-reader move on the deck, add virtual-view slots per pin during a carry
   in `Access` (Launcher3's `getVisibleVirtualViews`/`onPerformActionForVirtualView`, `DragAndDropAccessibilityDelegate.java:82-119`).
6. **`PlatformDragBridge` (one relay).** Make `DeckDragRelay`'s job a general bridge: a platform drag
   (`HomeAppDrop` local state, later another window's) becomes `Carry` events. It is already 43 lines;
   it should construct a `CarryEvents` instead of knowing `HomeAppDrop.Follower`. Declare
   `ACTION_DRAG_STARTED` acceptance in one place.

Everything above is a seam, not new activity code: `TermuxActivity` hands the existing `DeckHost`/Home host
a `DockTarget` and a `DockPinStore` (it already returns `DockDrop` from `dockDrop()` at `:34012`).

### 4.2 What to keep

- `DeckDropModel`, `DockReorderPolicy`, `DockDropPolicy`, `DeckPins` (pure, tested, already shared by v1 and
  Terl; `DeckPins` already keys by stable id). Keep their tests as the contract for the new seams.
- `IconCarry` (`launcher/widget/IconCarry.java:26`) and `HomeDropTargets`: this is already the
  DragController analogue for the lifted picture, targets and Remove/Uninstall. Make it the one carry
  runner; do not write another.
- `DeckDrawer`'s RenderNode drawing and `setCarry` translations; `RunPages`, `AppDeckLayout`,
  `DeckFolderTile`, `DockFolderPopupGrid`, `FolderDragOrder`, `HomeMultiPick`, `HomeMoveActions`.
- The v1 folder popup for now (`SuggestionBarView.showFolderPopup`), behind a `DockFolders` interface,
  until Terl owns a popup. Moving it is separate from this plan.

### 4.3 What to unify first, and the migration order

Each step compiles, keeps both docks working, and can ship alone. Order by user cost per risk.

1. **Folders onto the dock (smallest user-visible win).** Add `HOME_FOLDER` to
   `LiftDropPolicy.accepts(DOCK)`, add `DockDrop.dropFolder(FolderRef, x, y)` (default false), implement
   it on the deck through the existing `DeckPins.insert` with a `PinnedFolderItem` and on v1 by refusing.
   Home's folder carry then stops flying back over the dock, and TalkBack "dock" can include folders.
   Tests: `LiftDropPolicyTest`, `DeckDropModelTest`, `DeckPinsTest` additions; no new classes.
2. **Introduce `DockPinStore` around `LauncherConfigRepository` and move `DeckCarry` onto it.** Same
   behaviour, keyed not indexed, with inverse commands. Then route `SuggestionBarView`'s dock writes and
   the pin editor through it. A shared regression test: concurrent insert while a lift is live keeps the
   source by key. Undo for "Move to Home", stack drop and member remove then comes from one place.
3. **Replace `DockDrop` by `DockTarget` with a payload type** (app, folder, stack). Adapt the two
   implementations; `WidgetPaneController`'s eight call sites change from `AppRef` to payload in one
   mechanical pass. A stack's `dockInsertOrder` becomes `DockTarget.drop(Stack)`.
4. **One touch state machine `Carry`.** Extract from `ControlBarView.onTouchEvent`/`mPinHeld`/
   `carryPointers`/`mSwallowStream` and `WidgetPaneController`'s tap-during-carry. The pure part (lift
   distance, tap vs drag, second finger, stream swallow) gets a table-driven test; views forward events.
   Then add "tap a dock pin during a Home carry adds it to the stack" (the `lb-multi-pick` gap).
5. **One `ItemActions` list for a11y.** Generalise `HomeMoveActions`; the deck's `Access` and Home render
   it; the dock drop point comes from `AppDeckLayout`. Add the chevron node and per-slot nodes during a
   carry. Remove `dockDropPoint`.
6. **Retire v1's dock code path under Terl for real.** With 1-5 done, the v1 dock only implements
   `DockTarget` and a folder popup; delete its lift, reorder state and drop code (`SuggestionBarView`'s
   `beginDockLift`, `reorder`, `dockDrop`) once v1 itself is no longer shipped to users who need it. Until
   then it is the second implementation of the interface, not a second pipeline. Decide per edition
   (AGENTS.md "Editions") whether v1's dock still ships.
7. **(Only if wanted) one item model.** Lift Home items and dock pins to a `container` field in one
   repository. This is the Launcher3 shape and the real cure for the bridges, but it is a data migration
   touching `LauncherWidgetRepository`, the pin store, backup/restore and the shipped-defaults pins
   (`adoptShippedSurfaceDefaults`). Do it last and behind the store interface from step 2 so callers do
   not notice.

### 4.4 Rules that keep it honest

- Policies stay pure and tested; views apply the answer. Any number both a predicting and a settling
  phase use (gap, drop slot, page turn) comes from `DeckDropModel`, with a parity test, as AGENTS.md says
  ("One owner per two-phase number").
- A carry never requests layout: pictures live in the Home window layer (`WidgetDragLayerView`,
  `WindowLayers`), deck icons move by `RenderNode.setTranslationX`. Anything that must change the row's
  real order does so on commit.
- Every step says which surfaces it hit (AGENTS.md "Hit every surface"): docked/floating, keyboard
  up/down, one and two-row deck, rail, inherited/detached looks, TalkBack, editions.

### 4.5 Open questions for the developer

- Should the stock Launcher3 limit apply (fixed slot count, no paging), or keep `RunPages` as now? The
  paged deck is closer to Lawnchair's `HotseatPagedView` than to Launcher3's hotseat; the pipeline
  recommendation does not depend on the answer.
- Is the v1 dock still wanted on any edition once Terl is the default? That decides step 6.
- Should dock-to-Home of a folder be allowed? Launcher3's `Folder.willAccept` allows folders in the
  hotseat (they are `ITEM_TYPE_FOLDER` items in `CONTAINER_HOTSEAT`); the repo's `LiftDropPolicy` does not
  today.

### 4.6 Bottom line

Launcher3's dock is optimal because it is not a separate thing: a `CellLayout` picked by hit test inside
one drag controller, items that carry their container, one writer, and accessibility that is a view onto
the same drop. Terl's deck is strong where it is local (pure models, RenderNode motion, the second
finger, undo) and weak where it is a peer of Home instead of a layout of it. The cheapest path is not a
rewrite: widen the drop contract (folders), put one keyed store with inverse commands behind every writer,
then fold the touch handling and the TalkBack actions into the pieces Home already owns.
