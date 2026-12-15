---
status: proposed
date: 2026-12-02
amends: 0015 §5 (a carry's drops are one pipeline over one item model; the detail moves to the spec)
---

# Home, the dock and folders are one item model

Spec: `project-docs/active/one-item-model-2026-12-02.md`. Research:
`docs/research/dock-implementation-2026-12-02.md`. Decided by the developer in the dock grilling of
2026-12-02 ("go the full way").

An app icon on a Home page, a pin on the dock and an app inside a folder are the same thing to the
person holding the phone: something they can pick up and put somewhere else. In the code they are
three things. Home keeps `LauncherWidgetRecord`s in `LauncherWidgetRepository`; the dock keeps
`PinnedItem`s in `LauncherConfigRepository`; folders live inside either, in two shapes. Four touch
streams carry them (Home's pane, the drawer's platform drag, the deck's own touch, v1's dock), three
writers write them, and each surface has its own TalkBack actions. Every move between surfaces is a
hand-written bridge (`HomeAppDrop.asFolder`, `addFolderAt`, `DeckPins` index mapping), and the gaps
users meet come from those bridges: a Home folder cannot be put on the dock, multi-pick cannot pick
a dock icon, Move to Home's Undo half undoes, a dock drop of a stack has no Undo, TalkBack's
"Move to dock" guesses a drop point.

Launcher3 has none of these gaps because a hotseat icon is an `ItemInfo` like any other, with a
container id; one drag controller, one drop-target contract and one model writer serve every
container (research §1).

## Decision

1. **One item.** Every placed thing (app, folder, shortcut, widget) is one `LauncherItem` with a
   stable id and a place. A place is a container and a position in it: a Home page (by page id) and
   a cell with a span; the dock and a rank in its one order; a folder (by the folder's item id) and
   a rank. Moving a thing anywhere is a change of its place, never a conversion between types.
2. **The dock's pages are derived, not stored.** The dock keeps paging (the developer's choice), by
   what fits the shape in front (`AppDeckLayout`, `RunPages`). The stored position is the rank;
   "dock page and slot" is computed from the rank for the current shape, so rotating to the rail or
   folding to one row never reorders anything.
3. **One store, one writer.** All items live in one store. Nothing but its writer changes it, by
   commands that name items by id (add, move, remove, merge into a folder, take out of a folder,
   move a stack). Every command returns its inverse, so Undo is built into the writer: no call site
   decides whether a move can be undone.
4. **One drop-target contract.** Home pages, the dock, an open folder and the Remove and Uninstall
   targets are drop targets of one shape, taking a payload that is an app, a folder or a stack.
   Which payloads a target takes is one policy table.
5. **One carry.** One touch state machine runs every carry (lift, carry across pages and
   containers, multi-pick, drop, cancel with fly-back), whichever surface the finger started on.
   Surfaces feed it events; a platform drag (the drawer) is bridged into it.
6. **Accessibility from the model.** The TalkBack actions on an item are derived from the item and
   its place, and complete through the same target and writer as a drag, at a place computed by the
   target, not a guessed point.
7. **The data moves once, automatically.** On the first start of a build that carries the store,
   today's Home records, dock pins and folders are read into it without loss; the old stores are
   left in place and kept up to date for one stable release so a downgrade finds its data.
8. **v1's dock is served by adapter and retired with v1.** Until Terl becomes the default, v1's dock
   reads and writes the one store through an adapter in the old shape and gets no new features. It
   is deleted when Terl becomes the default (the switch-over, #444), on every edition.

## Considered

- **Stop at a keyed dock store** (research §4.3 steps 1-6, without step 7). Fixes the dock's writers
  and Undo, but every Home-to-dock move stays a conversion, and folders keep two shapes and two
  order rules (`HomeFolderPolicy`, `FolderDragOrder`). Rejected by the developer: the bridges are
  the cost.
- **Store dock page and slot.** Matches "dock pages" literally, but a pin's page then depends on the
  shape the phone was in when it was placed: rotating or opening the keyboard would show pins on
  other pages or leave gaps. A rank with derived pages keeps the order the user made everywhere.
- **SQLite as Launcher3 does.** Transactions and partial writes, but a second persistence technology
  beside the preferences store every other setting uses, and the item count here is in the
  hundreds. Kept as an option if the store outgrows one document.
- **Migrate and delete the old keys at once.** Simplest, but a downgrade (pre-release testers move
  between drops) would open an empty Home and dock.

## Consequences

- Moving anything anywhere is the same operation, so features that today need a bridge (folders on
  the dock, multi-pick of dock icons, Move to Home for a folder tile, Undo for every move) come from
  the model.
- `PinnedItem`, `LauncherWidgetRecord`'s placement fields, `DeckPins`' index mapping and
  `DockDrop` become adapters during the migration and are deleted at its end; the pure layout
  policies (`DeckDropModel`, `DockReorderPolicy`, `DockDropPolicy`, `HomeMultiPick`, `RunPages`,
  `AppDeckLayout`) stay.
- Home pages get stable ids, which the left-edge page insert needs.
- For one stable release every write goes to the new store and, mirrored, to the old ones.
- Anything that later reads or writes items (launcherctl, the Assistant, a backup; none does today)
  goes through the writer, not the stored keys.
