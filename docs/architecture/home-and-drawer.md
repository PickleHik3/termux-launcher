# Home's icons, widgets and the app drawer

How what stands on Home, in the Dock and in the drawer works now, for someone changing that code. What the user sees is in
[the guide](../en/Home_Screen_And_Apps.md), why it is so in [the decisions](#decisions). Where Home's pages stand is in
[the Workspaces' page](wall-and-workspaces.md). Change this page in the commit that changes what it says.

## Before you change it

- **A move, a drop or a merge goes through `ItemWriter`**, as a command that names the item. `commit` also offers Undo, `commitQuiet` does not. What may go where is `ItemRules`, for every container.
- **Not every change goes that way yet.** The pinned apps' editor, `AppShelf.persistPins`, the first launch (`FlowPins`), adding and removing widgets, renaming a folder and edit mode's `restoreLayout`
  write the stores themselves. A hook in `ItemWriter` misses them.
- **There are still two stores behind it.** Home's records are in `LauncherWidgetRepository`, the pins in `LauncherConfigRepository`, each read as items through a backend
  (`HomeItemBackend`, `LegacyItemBackend`). The one store is planned and not built: `project-docs/active/one-item-model-2026-12-02.md`, from step 7.
- **The Dock stores a rank, not a page.** Pages are worked out for the shape in front, so turning the phone reorders nothing.
- **The drawer's folders are a world of their own.** A folder on Home or in the Dock never shows in the drawer.
- **A carry is one state machine**, `items/carry/Carry`, whichever surface the finger began on. The surface measures and draws.
- **Linux apps share one package name** in the catalogue (`X11Apps.PACKAGE`). Code that keys by package puts them all in one.
- **The user's hand wins over every sorter.** A category set by a drag beats `app-categories.conf`, and both beat the rules and a model.

## Parts

Packages are under `app/src/main/java/com/termux/app/launcher/`.

| Part | Owns |
|---|---|
| `items/` | What an item is, where it may go, and the one way to move it |
| `widget/WidgetPaneController`, `WidgetPaneView` | Home's pages: icons, folders and widgets on one grid |
| `widget/LauncherWidgetHostController` | Widgets of other apps: picking, binding, and what happens when one fails |
| `widget/builtin/` | The launcher's own widgets |
| `drawer/AppDrawerController` | The drawer. Its motion is one number, from the Dock to the whole drawer |
| `data/LauncherCategory…` | The drawer's categories: the list, the file, the rules, a model's suggestions and their review |
| `notifications/` | Dots and the held icon's notifications |

## The drawer's categories

An app goes where the user put it, then where the file says, then by the built-in rules. Only what the rules are not sure of goes to a model. What a model proposes is shown
first, and nothing moves until the user says so. A move the rules are sure is wrong stands first there, and unticked.

## What must stay fast

- **Get ready on the way down.** The drawer sorts and dresses its glass while the finger is still moving (`66ab5ed412`: 24 ms and two lost frames before).
- **An open and a close rebind nothing that did not change** (`08226a0928`, `2819b7e370`).
- **Keep the neighbour pages' widgets bound across a swipe** (`5f572368ab`).
- **No file checks as the drawer lands** (`c995d5839c`).

## Decisions

| For | Read |
|---|---|
| One item model | [0049](../adr/0049-one-item-model.md) |
| The launcher's own widgets | [0010](../adr/0010-home-widgets-one-clock-measured-ink-smaller-set.md) |
| Home's pages | [0015](../adr/0015-home-is-a-list-of-pages.md), [0020](../adr/0020-what-the-launcher-keeps-about-its-layout.md) |
| A home press | [0034](../adr/0034-a-home-press-clears-then-goes-home.md), [0056](../adr/0056-one-owner-for-a-home-press-motion.md) |
