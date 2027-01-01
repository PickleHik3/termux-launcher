---
status: accepted
date: 2026-12-02
---

# Home, the Dock and folders are one item model

An icon on Home, a pin in the Dock and an app in a folder are the same to the person who holds the phone. In code they were three things, and each move between them was a bridge written by hand, with gaps users met.

## Decision

1. **One item.** Whatever is placed (an app, a folder, a shortcut, a widget) has an id that stays and a place: a container and a position in it. Moving it changes its place and never its kind.
2. **The Dock keeps a rank, not a page.** Pages are worked out for the shape in front, so turning the phone reorders nothing.
3. **One store, one writer.** Changes are commands that name items by id, and each gives back its inverse, so Undo is built in.
4. **One contract for a place to drop on**: Home pages, the Dock, an open folder, Remove and Uninstall. One table says what each takes. A folder never goes into a folder.
5. **One carry**, whichever surface the finger began on.
6. **What TalkBack offers comes from the item and its place**, and ends through the same writer.
7. **The drawer's folders are apart.** One made on Home or in the Dock never shows in the drawer.

## What is not built yet

Point 3's one store, and 7's move of the data into it: Home and the Dock still have a store each, behind the one writer, and some paths write them directly ([how it works now](../architecture/home-and-drawer.md)). The plan is `project-docs/active/one-item-model-2026-12-02.md`.
