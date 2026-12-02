# One item model for Home, the dock and folders (2026-12-02)

Decided by the developer in the dock grilling of 2026-12-02: a paged dock; v1's dock retires when
Terl becomes the default; folders move both ways between Home and the dock; and the full way, one
item model where every icon knows its container, as Launcher3's `ItemInfo` does. ADR 0049 records
the decision. The research behind it, with Launcher3 citations and this repo's `path:line`, is
`docs/research/dock-implementation-2026-12-02.md` (cited below as "research §n"). Line numbers in
this spec are from `v2-redesign` at 2dc34a7aa and drift; class and method names do not.

Terl only unless a section says otherwise. "Terl" is the tiling desktop (`terl.desktop` on); "v1" is
the launcher with it off.

## What the user gets

Nothing new to learn: icons, folders and widgets behave as they do today, with the gaps closed.

- A folder can be carried from Home onto the dock and back, by drag and by TalkBack.
- Multi-pick can pick dock icons and folders into the stack, and a stack dropped on the dock keeps
  its folders.
- Every move can be undone the same way: one Undo on the notice, for five seconds, that puts every
  moved thing back where it was, whichever surfaces it crossed.
- TalkBack offers the same actions for the same thing wherever it sits, and "Move to dock" puts the
  icon where the dock says, never at a guessed point.
- After the update, Home, the dock and every folder look exactly as they did before it.

---

## 1. The item model

### 1.1 The item

Every placed thing is one value type, `LauncherItem` (new, `launcher/items/`, pure):

| Field | Meaning |
|---|---|
| `id` | Stable, unique across every container, never reused. Existing Home records keep their key (an app widget's `appWidgetId`; a negative id from `allocateBuiltinId` for built-in widgets, app icons and folders, `LauncherWidgetRepository.java:400-410`). Dock pins and drawer folders get a fresh negative id at migration (section 8); new items take the next free negative id the same way. |
| `kind` | `APP`, `FOLDER`, `SHORTCUT`, `WIDGET` (an app widget or a built-in one, today's `APP_WIDGET` and `BUILTIN`). Launcher entries on the dock (the Terminal entry, the Drawer tile, New terminal) are `APP` with their `AppRef` (`LauncherEntries`), as they are pins today. |
| `place` | Where it is: a container and a position in it (1.2). |
| `app` | `AppRef` for `APP` (package, activity, user; `stableId()` is its identity). |
| `shortcut` | The shortcut's identity and label for `SHORTCUT`, as the Home record holds it today. |
| `widget` | `appWidgetId`, provider or `builtinKind`, `sizeOptions`, `state` (active, provider missing, deleting) for `WIDGET`, as `LauncherWidgetRecord` holds them. |
| `title` | A folder's name (`folderName` on Home, `title` on a pin-store folder); a member's label (`FolderApp.label`). |
| `look` | Per-item values that exist today: a pin's `PinnedIconOverride`, a folder's `rows`, `cols`, `tintOverrideEnabled`, `tintColor`, carried as they are stored. |
| `drawerAnchor` | Folders only: where the folder stands in the app drawer (today's `PinnedFolderItem.drawerAnchor`), or not in the drawer. |
| `extras` | Any stored field this model does not name, kept verbatim, so nothing is lost and a later build can read it (8.2). |
| `version` | Increments on every write to this item; Undo uses it (3.3). |

A folder's members are items whose container is that folder. A folder item holds no member list of
its own; the members' ranks are the order.

### 1.2 Containers and places

A place is a sealed type with four cases:

| Container | Position | Notes |
|---|---|---|
| `HomePage(pageId)` | `cellX`, `cellY`, `spanX`, `spanY` | The wall's Home page id (`HomePageOwner.homePageIds()`); the page order stays the wall's (ADR 0015). Widgets live only here. |
| `Dock` | `rank` | The dock's one order, 0 first. Apps and folders only. |
| `Folder(folderId)` | `rank` | `folderId` is a `FOLDER` item's id. Apps only, as today (`FolderApp` and `PinnedFolderItem.apps` hold only apps). |
| `DrawerOnly` | none | A folder that stands only in the app drawer (today's "drawer-only folder entities" the pin store keeps beside the dock, `LauncherConfigRepository.savePinnedItems`). Its place in the drawer is its `drawerAnchor`. |

**The drawer's folders.** Today every folder in the pin store shows in the app drawer at its
`drawerAnchor` (`AppDrawerItemComposer`), whether the dock shows it or not; Home's folders do not.
The model keeps exactly that: a folder with a `drawerAnchor` shows in the drawer, wherever it is
placed. Migration gives every pin-store folder its anchor (null meaning automatic, as today) and
Home's folders none. Whether a folder carried from the dock to Home keeps its drawer entry is open
question 3; until answered, a move keeps the field as it is.

**The dock's pages are derived.** The developer chose a paged dock (keep paging). Today's pages are
"what fits the shape in front": the two-row deck (`AppDeckLayout.pageCount`), the one row and the
rail (`RunPages`, with the next-apps cell). The stored position is therefore the rank, and
`DockPlace(page, slot)` is computed from the rank for the shape in front by those same pure
classes, both ways (`rankOf(page, slot, shape)` and `placeOf(rank, shape)`). A drop target speaks
page and slot; the writer stores the rank. Example: nine pins, the deck fits six per page in
portrait and the rail four (three plus the next-apps cell). Rank 7 is page 1 slot 1 on the deck and
page 2 slot 1 on the rail; the order the user made is the same on both. Storing page and slot would
instead strand pins on pages the shape in front does not have. This is the one place the brief's
"dock slot on a dock page" is read as a derived address, not a stored one (open question 1).

**Home pages are named by id.** The repository already keys records by the wall's page ids
(`LauncherWidgetRepository.HomePageOwner`, `:75-90`); what states pages by index is the carry
(turn pages, `createdPage`, `currentPage`, `EditSnapshot`). The model and the carry name pages by
id only, which is what the left-edge page insert needs (`lb-home-folders.md`: "it needs a
page-id-based drag turn first"); inserting a page at the front is a `HomePageOwner` change (today
it only appends and reorders).

### 1.3 Rules the model checks

`ItemRules` (pure, one class) answers what may go where. Every rule that exists today in a surface
policy moves here; nothing new is invented.

- Widgets: Home pages only, whole span free.
- Folders: Home pages and the dock (both ways: the developer's decision), never inside a folder.
- Apps: anywhere. Shortcuts: Home pages only (`LiftDropPolicy.accepts` refuses `SHORTCUT` on the
  dock, and folders hold only apps today).
- A folder holds at least two members; one left dissolves it, the member taking the folder's place
  (today's `LauncherFolderMutator.normalize` and `HomeFolderPolicy` rule). Capacity stays what it
  is today per container (a dock folder holds up to 36, `PinnedFolderItem.MAX_APPS`; a Home folder
  what `HomeFolderPolicy` allows); a folder too large for the container it is carried to is refused
  with today's "the folder is full" notice.
- The same app may stand once at the dock's top level and once per folder on the dock (today's
  `DeckPins.merge` rule: a top-level pin of an app joining a folder leaves the top level). Home may
  hold an app that is also on the dock (both stores allow it today).
- Merge: app onto app makes a folder in the target's place, target first; onto a folder appends.
  One rule for Home and the dock (today `HomeFolderPolicy` and `DeckPins.merge`).
- Member order inside a folder: one rule (today `FolderDragOrder` and `HomeFolderPolicy.move`,
  split by type, research §3.2).
- Not verified here: that each pair above gives the same answer in every case. Step 2 runs both old
  rules over the same cases in `ItemRulesTest`; any case where they differ goes to the developer
  before one wins.

### 1.4 What stays

The pure layout policies keep working on positions; they never see the store: `DeckDropModel`,
`DockReorderPolicy`, `DockDropPolicy`, `AppDeckLayout`, `RunPages`, `HomeAppDropPolicy`,
`HomeMultiPick`, `HomeFolderPolicy.slotAt`, `DockFolderPopupGrid`. The drawing stays:
`DeckDrawer`'s RenderNodes and translations, `WidgetDragLayerView`, `IconCarry`'s picture.

---

## 2. The one store

`LauncherItemStore` (new, `launcher/items/`): the in-memory model, the only reader of the stored
document, and the only thing the writer changes.

- **In memory, read on the main thread.** One immutable snapshot (`ItemSnapshot`: items by id,
  the wall's page order as last read, children per container sorted by position). Surfaces read the snapshot and render
  it; nothing reads the stored keys.
- **Persisted as one document**: a JSON object under the key `state` in its own preferences file
  `launcher_items`, as Home's records live today in `launcher_widget_repository`/`state`
  (`LauncherWidgetRepository.java:71-72`). `{"schema": 1, "items": [...], "quarantine": [...],
  "migratedFrom": {...}}`. Page order is not in it: it stays the wall's (`wall_pages`). The item
  count is in the hundreds, so a whole-document write per commit is small; SQLite stays an option
  if that changes (ADR 0049, Considered).
- **Writes are serial and committed.** A commit replaces the snapshot on the main thread, writes the
  document with `commit()` as both stores do today (`LauncherWidgetRepository.java:189-191`,
  `TermuxAppSharedPreferences.java:1816-1821`), and notifies listeners once. Moving the write off
  the main thread is a later, measured change. Commands are applied in order on the main thread, so
  there is no read-modify-write race and no stale index (research §3.4, `lb-bar-drag.md` "stale
  source index").
- **Pages:** a command that creates or empties a Home page asks the wall's `HomePageOwner` in the
  same step, as the repository does today (grow before, trim after); the inverse grows the page
  back.
- **Backup:** today a settings backup carries the dock's pins (they are in the main store,
  `SettingsBackupFormat.java:80-95`) but not Home's records (their file is not a backup store).
  The item file keeps that parity during the mirror (the pins key still holds the dock, 8.4); adding
  `launcher_items` as a backup store is open question 4.
- **Listeners:** one `onItemsChanged(ItemSnapshot, Set<Container> touched)` callback, so the dock
  redraws only when a dock or dock-folder container changed and a Home page only when its page did.
- **Memory:** the snapshot holds ids, strings and ints, no pixels. Icons stay in `LauncherIconStore`.

## 3. The one writer and Undo

### 3.1 Commands

`ItemWriter` is the only path to `LauncherItemStore`. UI code says what it wants by id:

| Command | Does |
|---|---|
| `Add(item, place)` | A new item (from the drawer, a widget pick, a shortcut). Gets a fresh id. |
| `Move(id, place)` | Any move: within a page, across pages, Home to dock, dock to Home, into a folder's order, out of a folder. Pushes neighbours only where the container's rule does (dock: insert at rank; folder: insert at rank; Home: the cell must be free, the caller's layout policy found it). |
| `MoveAll(List<id, place>)` | A stack drop, an accessibility page move with re-layout, a reorder that settles several cells: one commit, one Undo. |
| `Merge(id, targetId)` | App onto app makes a folder at the target's place; onto a folder appends. |
| `Remove(id)` | Removes an item (a folder with its members). |
| `Rename(id, title)`, `Restyle(id, look)` | Folder name, per-item look. |
| `AddPage`, `RemovePage(pageId)` | Passed to the wall's `HomePageOwner` in the same step (the wall owns page order); empty trailing pages trim as today (`trimEmptyPages`). |

Each command is validated against `ItemRules` and the snapshot first; a refused command changes
nothing and returns why (`NO_ROOM`, `FOLDER_FULL`, `NOT_ALLOWED`, `GONE`), which the surface turns
into its existing notice.

### 3.2 Inverse commands

Applying a command returns a `Result { snapshot, touched, inverse }`. The inverse is itself a
command list that puts back every item the command changed, at its old place, with its old fields:

- `Move`'s inverse is `Move(id, oldPlace)` plus the moves of every neighbour it pushed.
- `Merge`'s inverse removes the made folder and puts both apps back (or takes the app out of the
  existing folder at its old rank).
- `Remove`'s inverse re-adds the item and its members under the same ids. A removed widget keeps
  its `appWidgetId` bound until the Undo window closes; only then is the id released
  (Launcher3's deferred delete, research §1.4). Today a removed widget does not come back on Undo
  (`lb-home-a11y.md`); this changes that, the one behaviour change the writer brings on its own.
- A dissolve (one member left) is part of the command that caused it, so its inverse brings the
  folder back (today the dissolve has no Undo, `lb-home-folders.md`).

### 3.3 Undo is built in

- `ItemWriter.commit(command, label)` applies, then hands the inverse to one `ItemUndo` holder,
  which raises the existing notice (`AppNotice.undoable`, `HomeItemUndo.HOLD_MS` = 5 s) with the
  label ("Moved to the dock", "Removed from Home"). No caller chooses whether there is an Undo;
  a caller may only pass a label.
- One step: a new commit replaces the held inverse (as today: one notice at a time).
- Undo applies only if every item the inverse touches still has the `version` the command left; if
  any changed since (another surface moved it), the Undo button does nothing and the notice says
  "Can't undo: it has moved since". This replaces the hand-checked `canPutBack` and
  `planMovedBack` cases with one check.
- Writes the user did not make (migration, `TerminalEntryPin.pinOnce`, shipped defaults) use
  `commitQuiet`, which raises no notice.
- Edit mode's own Undo (the edit bar) keeps its snapshot; it reads the snapshot from the store
  instead of a repository.

---

## 4. The one drop target

### 4.1 Payload

What is carried, sealed:

- `App(source)`: an app; `source` is an item id, or a drawer `AppRef` not yet placed.
- `Folder(id)`: a folder item, with its members.
- `Shortcut(id)`, `Widget(id)`: Home only.
- `Stack(List<Payload>)`: a multi-pick, in pick order.

### 4.2 Contract

`ItemTarget` (new, replaces `DockDrop` and Home's internal target switch):

```java
interface ItemTarget {
    boolean accepts(Payload p);                       // ItemRules for this container
    Hover hover(Payload p, float rawX, float rawY);   // where it would land; parts the row, arms a merge
    void leave();                                     // close the gap, stop edge turns
    Landing landing(Payload p, float rawX, float rawY);  // the place(s) a drop here would take
    Landing landingAt(Payload p, Place place);           // the same, from a place (accessibility)
    boolean drop(Payload p, Landing landing);         // ItemWriter.commit(...); false = refused, already said why
    Rect hitRectOnScreen();
}
```

`Hover` says what the target shows: a gap at a rank or cell, a merge armed on an item, an edge turn
pending, or refused. `Landing` is the command the drop would commit (a `Move`, `MoveAll` or
`Merge`), computed by the target's pure policy (`DeckDropModel` for the dock, `HomeAppDropPolicy`
and `HomeMultiPick.layout` for a page, `HomeFolderPolicy.slotAt` and `FolderDragOrder` for an open
folder). A drag ends in `drop(p, landing(p, x, y))`; a TalkBack move ends in
`drop(p, landingAt(p, place))`. There is no second way to place a thing.

### 4.3 Targets and what they take

| Target | App | Folder | Shortcut | Widget | Stack |
|---|---|---|---|---|---|
| Home page | yes | yes | yes | yes | yes |
| Dock (Terl deck) | yes | yes | no | no | apps and folders; widgets and shortcuts in it fly back |
| Open folder | yes | no | no | no | only if every item is an app |
| Remove | yes (placed) | yes | yes | yes | no (flies back, today's rule) |
| Uninstall | a placed app | no | no | no | no |
| v1 dock | yes | no (frozen, section 7) | no | no | apps only |

This table is `ItemRules` plus `LiftDropPolicy`, which becomes its view for the Remove and
Uninstall band. The dock's row of `LiftDropPolicy.accepts(…, DOCK)` gains `HOME_FOLDER` and a
`DOCK_FOLDER` item (step 1).

### 4.4 Hit testing

The carry asks targets back to front by window layer (`WindowLayer`): the Remove and Uninstall band,
an open folder popup, the dock, the Home page in front. The first whose `hitRectOnScreen` holds the
point and whose `accepts(payload)` is true is the target. None: the release flies back.

---

## 5. The one carry

### 5.1 Who owns it

One `Carry` (new, pure state machine, `launcher/items/carry/`) and one `CarryRunner` that applies
its outputs (the drag picture through `IconCarry` and `WidgetDragLayerView`, page turns, target
calls). Exactly one carry exists at a time; the runner lives with Home's controller, which owns the
drag layer, and the deck, Home's pane, the folder popups and the drawer feed it events through one
`CarryEvents` adapter each. A platform drag (the drawer, `AppDrawerDragController`) is bridged by
`PlatformDragBridge`, today's `DeckDragRelay` widened: it turns `ACTION_DRAG_LOCATION`/`DROP`/
`ENDED` into `CarryEvents`, and the one place that accepts `ACTION_DRAG_STARTED` is declared there.

### 5.2 States

```
IDLE --down on item--> PRESSED --long press--> HELD (menu open, finger down)
PRESSED --move past slop, edit mode--> LIFTED
HELD --move past lift distance--> LIFTED (menu closes)        HELD --up--> IDLE (menu stays)
LIFTED --first frame--> CARRYING(target, hover)
CARRYING --move--> CARRYING (target re-found, hover updated)
CARRYING --rest at side edge EDGE_HOLD_MS / second-finger swipe--> TURNING --> CARRYING
CARRYING --rest on a mergeable middle FOLDER_REST_MS--> MERGE_ARMED --move off--> CARRYING
CARRYING --second-finger tap on an item--> PICK (into stack) --> CARRYING
CARRYING --second-finger tap on a picked item's empty place--> UNPICK --> CARRYING
CARRYING --up over a target that takes it--> DROPPING --writer ok--> IDLE
CARRYING --up away from every target, carrying one dock pin--> DROPPING (unpinned, with Undo) --> IDLE
CARRYING --up nowhere / refused / cancel / rotation / restart--> FLYING_BACK --> IDLE
```

- The numbers stay where they are and have one owner each: lift distance `HomeIconLift.liftDistancePx`,
  tap vs swipe `DragPageSwipe.isTap`, edge rest `DockDropPolicy.EDGE_HOLD_MS`, merge rest
  `DockReorderPolicy.FOLDER_REST_MS` (= `HomeFolderPolicy.MERGE_HOVER_MS`). The carry reads them;
  it defines none.
- A second finger counts if it lands anywhere on the launcher's window, not only on the view the
  first finger started in (today it must land on the bar view, `lb-deck-polish.md`), because the
  runner receives the window's stream.
- After the carrying finger lifts, the rest of the stream does nothing (today's `mSwallowStream`).
- **Nothing is written before the drop.** Lifting a dock pin or a folder member hides its picture
  in place; a cancel shows it again (fly-back is pictures only, as `lb-multi-pick.md` decided).
  Today's one exception to fly-back stays: a single dock pin let go away from every target is
  unpinned, with Undo (`lb-bar-drag.md`, `lb-deck-polish.md`); a dock folder member let go there
  stays in its folder.
  The one exception today, Home's carry out of a folder (`carryOutOfFolder` writes on lift, then
  `flyBackIntoFolder` restores), becomes write-free too, and `FolderReturn`/`canPutBack` are deleted.
- Multi-pick: a tap on any item of any container under the carry (a Home cell, a dock pin, a dock
  folder) picks it; the emptied place is shown empty, by translation and alpha only, as `DeckDrawer`
  already does for a lifted pin. This is what today's split streams prevent (`lb-multi-pick.md`,
  "Dock picking NOT built").
- No layout per frame: the picture moves by translation in its window layer; the dock parts by
  `RenderNode` translations; Home cells by translations. Order changes on commit only (AGENTS.md;
  research §1.7).

### 5.3 Fly back

A release that lands nowhere animates each carried picture to its source place (from the snapshot,
or the dock's `placeOf(rank)` for the shape in front) over the existing return duration, then shows
the item again. Reduced motion jumps. `IconCarry` gains the fly-back animation it lacks today
(`lb-deck-polish.md`: "the picture just disappears").

---

## 6. Accessibility from the model

`ItemActions.forItem(item, snapshot, shape)` (pure, generalising `HomeMoveActions.actionsFor`)
returns the action list; Home's cells (`syncMoveActions`), the deck's `Access` nodes and the open
folder's cells only render it.

| Item is | Actions |
|---|---|
| On a Home page | Move to previous page, Move to next page (a new page from the last, today's rule), Move to dock (apps and folders), Remove, Uninstall (apps); plus Add to moving items during a carry |
| On the dock | Move left, Move right (across dock pages), Move to Home (apps and folders), Remove from dock, Uninstall (apps) |
| In a folder | Move earlier, Move later, Take out (next to the folder, in its container), Move to the dock (a member of a Home folder), Move to Home (a member of a dock folder), Remove from folder |
| A folder | Open, Rename, plus its container's moves |

Each action builds a `Landing` with `ItemTarget.landingAt(payload, place)` and calls `drop`: the dock
works out the slot (the end of the dock's order for "Move to dock"; Home's nearest free cell on the
page in front for "Move to Home", `HomeAppDropPolicy.nearestFreeCell`) and the writer gives Undo.
`dockDropPoint` and its guessed edge point are deleted. The deck's next-apps cell gets a node; during
a carry the deck exposes one virtual node per slot (Launcher3's drag accessibility, research §1.6).
Every gesture a carry offers has an action (the developer's "every gesture gets a screen-reader
action").

---

## 7. v1 until its dock retires

- v1 (`terl.desktop` off) keeps `SuggestionBarView`'s dock and its own touch, lift and reorder. It
  gets no new features (no folders dropped from Home, no multi-pick); a v1 user's dock behaves as
  today.
- From step 7 (the one store) v1's dock reads and writes through `PinnedItemsAdapter`, which shows
  the store's dock and dock-folder containers as the old `List<PinnedItem>` and turns a
  `savePinnedItems(list)` into writer commands by diffing against the snapshot by id
  (`LauncherConfigRepository.loadPinnedItems/savePinnedItems` keep their signatures and become this
  adapter). `PinnedAppsEditor`, `TerminalEntryPin` and v1's Home use the same adapters until they
  move to the writer directly.
- Folders pinned under Terl show on v1's dock (v1 draws `PinnedFolderItem` today).
- The v1 folder popup (`SuggestionBarView.showFolderPopup`) serves Terl's dock until step 8 gives
  Terl its own (`DockFolderDeck` already abstracts what it reaches).
- v1's dock code is deleted at the switch-over that makes Terl the default (#444, where
  `TerlUpgrade.runOnce` is called), on every edition (open question 2).

---

## 8. Migration from today's stores

### 8.1 What is read

| Store | Where | Format | Read through |
|---|---|---|---|
| Home's records | preferences file `launcher_widget_repository`, key `state` (`LauncherWidgetRepository.java:71-72`) | JSON, `SCHEMA_VERSION` 4 plus feature versions 5-8 written when that content exists; legacy 1-2 migrate on load (`:40-70`, `:1674-1685`) | `LauncherWidgetRepository`'s own load (records keyed by Home page id through `HomePageOwner`) |
| The dock's pins and every pin-store folder | main preferences, `app_launcher_pinned_items_v2` with `app_launcher_pinned_items_schema_version` (`TermuxPreferenceConstants.java:986, 993`) | JSON `{schemaVersion 5, items: [app or folderRef], folders: [...], appIconOverrides}` (`LauncherConfigRepository.java:520-530`); older pins in `app_launcher_default_buttons` migrate on load (`:372`) | `LauncherConfigRepository.loadSnapshot()` (normalises with `LauncherFolderMutator.normalize`) |
| Home page order | `wall_pages` | the wall's page list (ADR 0015) | not migrated: the model names its ids |

Reading through the old classes means their legacy paths and normalisation run exactly as today, so
the migration starts from what the user currently sees. The raw JSON of both stores is read as well,
for the field census (8.2, last row).

### 8.2 How it maps

| Today | Becomes |
|---|---|
| A Home record of kind `APP` on page P at cell rect (l, t, r, b) | `APP` item, id = the record's id, place `HomePage(P)` at (l, t) with span (r-l, b-t), `app` = its `AppRef` and `profileSerial` |
| `SHORTCUT` record | `SHORTCUT` item, `shortcut` from `sizeOptions` `shortcutId` and `label` (`LauncherWidgetRecord.java:53-56`) |
| `APP_WIDGET` or `BUILTIN` record | `WIDGET` item, id = the record's id, `widget` = `appWidgetId`, provider or `builtinKind`, `sizeOptions`, `state`; `lastRenderFailure` to `extras` |
| `FOLDER` record with `folderName` and `folderApps` | `FOLDER` item (id = the record's id, `title` = `folderName`, no `drawerAnchor`) at its cell; each `FolderApp` an `APP` item (fresh id) in `Folder(folder id)` at its index, `title` = its label |
| Records of pages the owner no longer lists (`orphans`, kept for an Undo) | not placed: an Undo window does not survive a restart; kept verbatim in the document's `extras` so nothing is dropped |
| Dock pin `PinnedAppItem` at index i of `items` | `APP` item, fresh id, place `Dock` rank i, `look` = its `iconOverride` |
| `folderRef` at index i | the folder from `folders`, placed `Dock` rank i |
| A pin-store folder (`PinnedFolderItem`: `id`, `title`, `rows`, `cols`, tint, `drawerAnchor`, `apps`, `PinnedFolderItem.java:19-32`) | `FOLDER` item, fresh id, `title`, `look` = rows, cols, tint, `drawerAnchor` as stored; its old string `id` in `extras.pinFolderId` (the mirror writes it back); members `APP` items in `Folder(id)` by index, with their overrides |
| A pin-store folder no dock entry references | the same, placed `DrawerOnly` |
| `appIconOverrides` (per app, not per pin) | kept as the document's `appIconOverrides`, unchanged, where the icon code reads it until a later change moves it |
| Any key either parser ignores (the census: every key in the raw JSON compared with what the parsed objects hold) | the item's or the document's `extras`, verbatim |

New ids for dock items are allocated below the lowest Home id, so no id collides. The folder
mapping (both directions) is `FolderTransfer` from step 1, so a folder moved by hand before the
migration and one migrated come out the same.

### 8.3 When and how it runs

- `ItemMigration.runOnce(context)`, following `WallReworkMigration`'s pattern (a version key read
  first, written last), in the start-up chain before anything reads Home or the dock
  (where `AppearanceReset.runAtStartUp` runs, and before `TerminalEntryPin.pinOnce` and
  `TerlUpgrade.runOnce`). It never throws; a failure is logged and it runs again next start, with
  the old stores still serving (the store falls back to the adapters' read-only view of the old
  keys, so the user never sees an empty Home).
- The pure part, `ItemMigration.plan(homeJson, pinsJson, …) -> ItemDocument`, does all the mapping
  and is unit-tested without Android.
- **Automatic:** no prompt, no notice.
- **Lossless:** every record and pin maps to an item; any field the model does not name goes to the
  item's `extras` verbatim; an entry that cannot be parsed is kept as a raw string in a
  `quarantine` list in the document (never shown, never dropped) and logged once. Unresolved apps
  (uninstalled, on another user) stay as items, as the stores keep them today.
- **Idempotent:** the document is written with `migratedFrom: {homeHash, pinsHash}` and then the
  marker key `items_migration_version = 1` in the main store; the marker is read first and written
  last. A start with the marker does nothing. A start without it
  (crash before the commit) plans again from the untouched old keys and gets the same document.
- **Old keys are not deleted** by the migration.

### 8.4 Rollback

- For one stable release after the store ships, every commit also writes the old keys (the mirror),
  serialised by the adapters of section 7, so a downgrade to the previous build finds Home, the
  dock and its folders as the user last left them. Fields the old format cannot hold (a page id, a
  folder that moved containers keeps its id only in the new store) are simply not mirrored; the old
  build reads what it understands. The mirror writes each old format at the schema version the old
  build already reads (Home's `SCHEMA_VERSION` 4 with its feature versions up to 8; pins
  `SCHEMA_VERSION` 5), because Home's reader goes read-only on a version it does not know
  (`LauncherWidgetRepository.java:1680-1683`).
- A downgrade and an upgrade again: the old build changed the old keys, but the marker is still
  set, so the new build would ignore those changes. The mirror therefore also stores the hashes of
  what it last wrote; at start, if the old keys' hashes differ from the mirror's, the user ran an
  older build in between, and the migration plans again from the old keys (the newer store is
  replaced; widget ids and folder contents come from the old keys, which the old build kept
  current). The same check covers a settings backup restored after the migration: the restore
  writes the old pins key, its hash differs, and the dock is planned again from it.
- The mirror and the old keys are removed in a later step (step 10), after one stable release, by
  the developer's call.

### 8.5 Tests

Pure (`ItemMigrationTest`, JVM):
- A fresh install (only `log_level`): no items but the shipped pins, as a new install gets today.
- Golden fixtures taken from real stored JSON (pong's, with the developer's permission, scrubbed of
  app names; plus hand-written ones): several Home pages including empty ones, widgets of several
  spans, shortcuts, Home folders, dock pins, dock folders, the Terminal entry and the Drawer tile,
  an uninstalled app, a work-profile app, the same app on Home and on the dock, a custom icon, a
  renamed folder.
- Lossless: `adapters.toOld(plan(old))` reads back equal (by the old classes' own parsers) to `old`
  for every fixture; every input field is in the output (field census).
- Idempotent: `plan(old)` twice gives equal documents; a run with the marker writes nothing.
- Interrupted: no marker, document half-written, gives the same result as a clean run.
- Corrupt: one store unreadable leaves the other migrated and the bad one in `quarantine`.
- Rollback: a mirrored write then the old build's parser gives the state after the write; old keys
  changed behind the marker trigger a re-plan.

Robolectric (`ItemMigrationStartUpTest`): the start-up chain on a store holding v1-era keys produces
the same rendered dock pins and Home page records (through the adapters) before and after.

Device: on pong, a staging build over the developer's real setup; Home pages, the dock and every
folder compared against screenshots taken before the install (owed line in `device-checks.md`).

---

## 9. Step plan

Each step leaves the app working and shippable, and keeps both docks working until step 9.
"Parallel" means a separate worker on a disjoint seam.

| # | Step | Seam (files) | Tests | Device checks | Runs with |
|---|---|---|---|---|---|
| 1 | **Folders onto the dock, both ways, keeping the folder's identity.** A Home folder carried over the dock parts the row and lands as a dock folder; a dock folder carried to Home lands as a Home folder (exists, `HomeAppDrop.asFolder`). One pure `FolderTransfer` converts both ways and keeps name, member order and labels, look and `drawerAnchor` (in the Home record's `sizeOptions` where Home has no field), so step 7's mapping is the same function. TalkBack: Move to dock on Home folders, Move to Home on dock folder tiles (needs `addFolder` at the nearest free cell). | `LiftDropPolicy` (`accepts(HOME_FOLDER, DOCK)`, a `DOCK_FOLDER` item), `dock/DockDrop` (`dropFolder`, default refuse; v1 refuses), `controlbar/ControlBarView` (`mDockDrop`), `DeckCarry`, `DeckPins.insert`, `launcher/widget/WidgetPaneController` (folder carry over the dock, `dockByAction`), `HomeMoveActions` (dockable folders), `LauncherWidgetRepository.addFolder`, new `launcher/items/FolderTransfer` | `LiftDropPolicyTest`, `DeckDropModelTest`, `DeckPinsTest`, `HomeMoveActionsTest`, new `FolderTransferTest` (Home to dock to Home is equal), `LauncherWidgetRepositoryFolderTest` | Terl, two-row deck: drag a Home folder onto the dock between two pins, onto a pin (refused: no folder in a folder), back to Home; TalkBack both ways; keyboard up (one row: no drops, today's rule); v1 dock unchanged | first; 2 alongside |
| 2 | **The model and the migration plan, dark.** `LauncherItem`, `Place`, `ItemRules`, `ItemSnapshot`, `ItemMigration.plan` and the old-format serialisers (the mirror's), all pure, nothing wired. | new `launcher/items/` only | `ItemRulesTest`, `ItemMigrationTest` (every case of 8.5 that needs no Android), fixtures under `app/src/test/resources/items/` | none | parallel with 1 |
| 3 | **One writer over today's two stores (the dock first).** `ItemWriter` with the commands and inverses of section 3 and the built-in Undo, backed for now by `LegacyItemBackend` (writes `LauncherWidgetRepository` and `LauncherConfigRepository`). `DeckCarry`'s nine `savePinnedItems` calls move onto it. Undo for Move to Home, a stack drop on the dock and a dissolve comes with it. | new `launcher/items/ItemWriter`, `ItemUndo`, `LegacyItemBackend`; `controlbar/DeckCarry`, `DeckHost.placeOnHome`; `TermuxActivity` wiring only | `ItemWriterTest` (every command's inverse restores the snapshot; Undo refused after a version change), `ControlBarDeckCarryTest`, a regression: an insert while a lift is live keeps the lifted pin by id | Terl: reorder, unpin and Undo, Move to Home and Undo (the pin comes back), a stack onto the dock and Undo | after 1 and 2 |
| 3b | **Home's writes onto the writer.** `WidgetPaneController`'s moves, merges, removes, stack drops and `HomeMoveActions` writes; `HomeItemUndo` snapshots become inverses; `FolderReturn` and `canPutBack` go once a carry out of a folder writes nothing before the drop. | `launcher/widget/WidgetPaneController`, `HomeItemUndo`, `HomeFolderPopup` callbacks | `HomeItemUndoTest`, `HomeMultiPickTest`, `HomeFolderPolicyTest`, `WidgetCrossPageDragTest`, `HomeRemoveUndoTest` (a removed widget comes back on Undo) | Terl and v1: move, merge, remove and Undo on Home; carry out of a folder and cancel | parallel with 3 once `ItemWriter`'s interface is merged |
| 4 | **One drop target.** `ItemTarget` with `Payload` (app, folder, stack) replaces `DockDrop`; Home pages, the deck, an open folder and the Remove/Uninstall band implement it; the v1 dock by adapter (apps only). A stack dropped on the dock keeps its folders. | new `launcher/items/ItemTarget`, `Payload`, `Landing`; `ControlBarView` (`mDockDrop`), `SuggestionBarView.dockDrop` (adapter), `WidgetPaneController` (the `DockDrop` call sites), `HomeDropTargets`, `DockFolderDeck` | `DeckDropModelTest`, `HomeMultiPickTest` (a stack with a folder onto the dock), new `ItemTargetContractTest` run against every target (the table of 4.3; `landing` then `drop` equals `landingAt` then `drop`) | Terl: drawer to dock, Home to dock, a stack with a folder to the dock, folder popup reorder; v1: Home to dock | after 3 and 3b |
| 5 | **One carry.** The pure `Carry` of section 5, `CarryRunner`, a `CarryEvents` adapter per surface, `PlatformDragBridge` from `DeckDragRelay`. Deletes the deck's own lift stream (`mPinHeld`, `carryPointers`, `mSwallowStream`) and Home's tap-during-drag path. Multi-pick picks dock pins and dock folders. `IconCarry` gains its fly-back. | new `launcher/items/carry/`; `ControlBarView.onTouchEvent`, `DeckCarry`, `WidgetPaneView`, `WidgetPaneController`, `DockFolderPopupDrag`, `HomeFolderPopup`, `controlbar/DeckDragRelay`, `IconCarry` | table-driven `CarryTest` (every transition of 5.2, a second finger anywhere, the swallow after lift), `DragPageSwipeTest`, `HomeIconLiftTest`, `ControlBarDeckCarryTest` | Terl on pong: lift on the deck, on Home and in both folder popups; second-finger page turn from the deck; multi-pick a dock pin into a Home carry; cancel flies back; reduced motion; keyboard up | after 4; parallel with 6 and 7 |
| 6 | **Accessibility from the model.** `ItemActions.forItem`; Home's `syncMoveActions`, the deck's `Access` and the folder popups render it; actions complete through `landingAt`; a node for the next-apps cell; per-slot virtual nodes during a carry. Deletes `dockDropPoint`. | new `launcher/items/ItemActions`; `HomeMoveActions` (folded in), `WidgetPaneController.syncMoveActions`, `ControlBarView.Access`, `DeckCarry.pinAction`, `TermuxActivity` (`dockDropPoint` removed) | `ItemActionsTest` (the table of section 6 per container), `HomeMoveAccessibilityTest`, a Robolectric deck node test | TalkBack on pong: every action on a Home icon, a Home folder, a dock pin, a dock folder, a folder member | after 4; parallel with 5 and 7 |
| 7 | **The one store, migrated.** `LauncherItemStore` with its document, `ItemMigration.runOnce` in the start-up chain, `ItemWriter` switched from `LegacyItemBackend` to the store, the mirror to the old keys, `PinnedItemsAdapter` and a Home adapter for v1, `PinnedAppsEditor` and `TerminalEntryPin` through the writer. | `launcher/items/LauncherItemStore`, `ItemMigration`, `ItemMirror`, `PinnedItemsAdapter`; `LauncherConfigRepository` and `LauncherWidgetRepository` become adapters; the start-up chain (one call) | `ItemMigrationTest`, `ItemMigrationStartUpTest`, `ItemMirrorTest` (the old parsers read the mirror equal), every store test above re-run against the store | pong: staging over the real setup, Home pages, the dock and every folder compared with screenshots from before; a downgrade to the previous build and back (emulator) | after 2 and 3b; parallel with 5 and 6 |
| 8 | **Terl's own dock folder popup.** Terl stops using `SuggestionBarView.showFolderPopup`; the popup reads the store. | `launcher/folder/` (`DockFolderPopupGrid`, `DockFolderDeck`), `controlbar/DeckHost`, `SuggestionBarView` (Terl's calls removed) | `DockFolderPopupDragTest`, `DockFolderPopupGridTest` | Terl: open, rename, reorder, drag out of a dock folder; keyboard up | after 5; parallel with 6 |
| 9 | **Retire v1's dock** with the switch-over that makes Terl the default (#444): delete `SuggestionBarView`'s dock lift, reorder, drop and folder popup, `dock/DockDrop`, the v1 adapters, `DeckPins`' index mapping. | `SuggestionBarView`, `dock/`, the `launcher/items/` adapters, `TermuxActivity`'s dock branches on `isTerlDesktopOn()` | the touched test set; `WindowSourceRulesTest` (host method caps) | the switch-over's own device round | with #444 |
| 10 | **Drop the mirror and the old keys** after one stable release carrying step 7, on the developer's call: stop mirroring, delete the old keys once, remove the two repositories' persistence. | `launcher/items/ItemMirror`, the two repositories, `TerlUpgradeFates` (the pins keys' fate) | `TerlUpgradeFatesTest`, `ItemMigrationTest` (a store with no old keys) | a start on pong | last |

Step 1 is shaped so the model keeps it: the folder keeps one identity across the move (title, member
order, labels, look and drawer anchor travel with it through `FolderTransfer`), and step 7's
migration calls the same `FolderTransfer`, so a folder moved in step 1 and one migrated in step 7
come out identical. Steps 1 to 6 change no stored format, so each ships alone; step 7 is the only
one with a data change and carries the rollback of 8.4.

Contract tests (`scripts/contract-tests.sh`) run before each step's handoff; `WindowSourceRulesTest`
watches the host method caps (`ControlBar.Host` is at 15, so new activity-facing needs go on
`DeckHost` or a new host).

## 10. Hit every surface

Every step says which of these it touched: the deck's two rows, the one row while typing, the
landscape rail (lift and drops work only on the two-row deck today), keyboard up and down, one and
several Home pages, TalkBack, reduced motion and Animation speed, the v1 dock (terl.desktop off),
editions (none of this touches identity, bootstrap or signing; the migration runs the same on all
three).

## 11. Open questions

1. **Dock pages stored or derived.** This spec stores a rank and derives the dock page and slot for
   the shape in front (1.2), because today's pages are "what fits" and differ between the deck, the
   one row and the rail. If the developer means explicit dock pages the user makes and fills
   (Lawnchair's paged hotseat), the place becomes `Dock(page, slot)`, and the one row and the rail
   need an answer for a page that does not fit them.
2. **v1's dock on the editions.** The decision is "retire it when Terl becomes the default". This
   spec retires it on every edition at #444; confirm no edition keeps v1, and so its dock, longer.
3. **A folder's drawer entry when it moves.** Pin-store folders (dock and drawer-only) show in the
   drawer; Home's do not. When a dock folder moves to Home, does it stay in the drawer, and does a
   Home folder moved onto the dock join it? Until answered, a move keeps `drawerAnchor` as it is
   (a Home folder moved to the dock stays out of the drawer).
4. **Backup.** A settings backup carries the dock but not Home today. Should the item file become a
   backup store, so Home comes back from a backup too, or keep today's parity?
5. **A folder dropped on a dock pin or folder.** No folder goes inside a folder, so this spec refuses
   the merge and parts the row instead, as Launcher3 does. Confirm.

## 12. Answers (the developer, 2026-12-02)

- **Editions:** v1's dock is retired on every edition at once, when Terl becomes the default (#444).
- **Drawer folders are a separate world.** The app drawer and Home/dock never share folders. The drawer keeps
  its own folders. A folder made on Home or the dock is one folder that moves back and forth between Home and
  the dock, and never appears in the drawer. So the `DrawerOnly` place in this spec is the drawer's own folder
  set, not a container a Home/dock folder can move into, and `AppDrawerItemComposer` must stop listing the pin
  store's Home/dock folders. Migration: a pin-store folder that is on the dock becomes a dock folder; one shown
  only in the drawer stays a drawer folder. Every folder ends up in exactly one of the two sets, and none is lost.
- **Backup:** a settings backup carries Home's items (pages, icons, folders, widget placements) as well as the
  dock. A widget whose app isn't installed restores as an empty spot until the app is.
- **Decided by the orchestrator, from the norms (veto welcome):** the dock stores a rank, and page and slot
  are worked out from the shape in front (open question 1). A folder dropped onto a dock pin or folder is
  refused, because folders don't nest, as in Launcher3 (open question 5).
- **The All apps icon is an item** (the developer, 2026-12-02, reviewing the bar design): the drawer's icon moves like
  an app icon. It can be dragged anywhere along the dock and onto a Home page and back. It is a new item kind
  (`ALL_APPS`), one per layout, and it can't be removed (dropping it outside any place flies it back), go into a
  folder or be uninstalled. By default it sits in the dock where the drawer button is today.
- **Dock layout** (same review): the dock's icons spread across the full width of the row, as the old Peek dock does
  (even gaps, a soft reflection under each), rather than a centred cluster. Search stays fixed at the row's end. With
  the keyboard up the top row folds away and the app row doesn't change.
