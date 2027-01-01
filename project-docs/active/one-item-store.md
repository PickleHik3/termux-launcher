# One store for Home, the Dock and folders

What is left of the one item model ([ADR 0049](../../docs/adr/0049-one-item-model.md)). The items, their rules, the writer with Undo, the one drop target, the one carry and the TalkBack actions are built
(`app/launcher/items`). Home and the Dock still have a store each behind the writer (`HomeItemBackend`, `LegacyItemBackend`), and some code writes them directly. How it works now is in
[Home and the drawer](../../docs/architecture/home-and-drawer.md).

It waits until v2.0 is out. After the update Home, the Dock and every folder have to look exactly as before.

## Step 1: the store, and the move into it

**`LauncherItemStore`** becomes the only reader of one stored document and the only thing `ItemWriter` changes.

- One immutable `ItemSnapshot` in memory, read on the main thread. Surfaces draw the snapshot and read no stored key.
- One JSON object under the key `state` in a preferences file `launcher_items` (`ItemDocument`). The order of pages is not in it: that stays the wall's.
- A commit replaces the snapshot, writes the document and tells listeners once, with the containers that changed.
- The Dock keeps a rank and no page. Pages are worked out for the shape in front.

**The move** is `ItemMigration`. Its pure part (`plan`) is built and tested, and nothing calls it yet. `runOnce` goes into the start-up chain before anything reads Home or the Dock.

- It reads Home's records and the Dock's pins through the classes that read them today, so it starts from what the user sees.
- Nothing is lost: a field the model does not name goes to `extras`, and an entry that cannot be read is kept as text in `quarantine`. An app that is not installed stays an item.
- The document is written first and the marker `items_migration_version` last, so a start that was cut off plans again from the untouched old keys.
- It never throws. Where it fails, the old stores go on serving and it runs again at the next start.

**The way back**: for one stable release every commit also writes the old keys, so an older build finds Home and the Dock as they were left. What it last wrote is kept as a digest. If the old keys differ from it at a start, an older build or a restored
backup changed them, and the move is planned again from them.

**A settings backup** then carries Home's items too. A widget whose app is not there comes back as an empty place until it is.

**Tests**: fixtures from real stores (several pages, widgets, folders on both sides, a missing app, a work app, a renamed folder). Each comes back equal through the old parsers, planning twice gives the same document, a cut-off run gives the same as a clean one, one unreadable
store leaves the other moved, and a start-up test draws the same Home and Dock before and after. Then one look on a phone over a real setup.

## Step 2: drop the old keys

After one stable release with step 1, and only when the developer says so: stop writing the old keys, delete them once, and remove what the two repositories store.

## Settled

- The drawer's folders are a world of their own and are never mixed with Home's and the Dock's. A pinned folder becomes a Dock folder, and one shown only in the drawer stays there.
- A folder dropped on a pin or a folder is refused.
- The All apps icon is an item, one for each layout. It cannot be removed, go into a folder or be uninstalled.
